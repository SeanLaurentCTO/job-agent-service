package com.jobagent.analysis.service.impl;

import com.jobagent.analysis.AnalysisException;
import com.jobagent.analysis.AnalysisStore;
import com.jobagent.analysis.model.Analysis;
import com.jobagent.analysis.model.AnalysisResult;
import com.jobagent.analysis.model.AnalysisStage;
import com.jobagent.analysis.model.AnalysisStatus;
import com.jobagent.analysis.model.AnalysisVO;
import com.jobagent.analysis.model.ConditionType;
import com.jobagent.analysis.model.ConditionVO;
import com.jobagent.analysis.model.ErrorCode;
import com.jobagent.analysis.model.JobVO;
import com.jobagent.analysis.model.SourceType;
import com.jobagent.analysis.service.AnalysisService;
import com.jobagent.parsing.ExcelReader;
import com.jobagent.parsing.model.Condition;
import com.jobagent.parsing.model.ExtractionResult;
import com.jobagent.parsing.model.ExtractionResult.JobRow;
import com.jobagent.parsing.model.ExtractionResult.ReviewReason;
import com.jobagent.parsing.model.JobRequirements;
import com.jobagent.parsing.model.ParseOutcome;
import com.jobagent.parsing.model.ParsePlan;
import com.jobagent.parsing.model.RequirementOutcome;
import com.jobagent.parsing.service.ParseService;
import com.jobagent.parsing.service.RequirementService;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.multipart.MultipartFile;

/**
 * 在后台依次提取岗位、拆分条件。上传的文件只在分析期间保留。
 *
 * @author Sean
 * @date 2026/12/28
 */
@Service
public class AnalysisServiceImpl implements AnalysisService {

    /** 同时进行的分析数，避免触发模型限流和占用过多内存 */
    static final int MAX_RUNNING = 3;

    /** 最多返回多少条提示，避免问题很多的表格刷屏 */
    private static final int MAX_NOTICES = 20;

    private static final Logger LOGGER = LoggerFactory.getLogger(AnalysisServiceImpl.class);
    private static final List<String> EXTENSIONS = List.of(".xls", ".xlsx");
    private static final String TIMEOUT = "Timeout";

    private final ParseService parseService;
    private final RequirementService requirementService;
    private final AnalysisStore store = new AnalysisStore(Clock.systemUTC());
    private final Semaphore slots = new Semaphore(MAX_RUNNING);
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public AnalysisServiceImpl(ParseService parseService, RequirementService requirementService) {
        this.parseService = parseService;
        this.requirementService = requirementService;
    }

    @Override
    public String submitExcel(MultipartFile file) {
        if (file.isEmpty()) {
            throw new AnalysisException(ErrorCode.FILE_EMPTY);
        }
        String name = Objects.requireNonNullElse(file.getOriginalFilename(), "");
        String extension = EXTENSIONS.stream().filter(name.toLowerCase(Locale.ROOT)::endsWith).findFirst()
                .orElseThrow(() -> new AnalysisException(ErrorCode.FILE_TYPE_UNSUPPORTED));
        if (!slots.tryAcquire()) {
            throw new AnalysisException(ErrorCode.TOO_MANY_ANALYSES);
        }

        Path temp = null;
        boolean started = false;
        try {
            temp = Files.createTempFile("job-analysis-", extension);
            file.transferTo(temp);
            requireReadable(temp);
            String id = store.create(name);
            Path saved = temp;
            executor.execute(() -> run(id, saved));
            started = true;
            return id;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            if (!started) {
                release(temp);
            }
        }
    }

    @Override
    public AnalysisVO getAnalysis(String id) {
        Analysis analysis = store.get(id);
        if (analysis == null) {
            throw new AnalysisException(ErrorCode.ANALYSIS_NOT_FOUND);
        }
        AnalysisResult result = analysis.result();
        long elapsed = store.elapsedSeconds(analysis);
        if (result == null) {
            return new AnalysisVO(id, SourceType.EXCEL, analysis.sourceName(), AnalysisStatus.RUNNING,
                    analysis.stage(), elapsed, null, List.of(), List.of());
        }
        boolean failed = result.error() != null;
        return new AnalysisVO(id, SourceType.EXCEL, analysis.sourceName(),
                failed ? AnalysisStatus.FAILED : AnalysisStatus.COMPLETED, null, elapsed,
                failed ? result.error().toVO() : null, result.notices(), result.jobs());
    }

    /** 停止时中断未完成的分析，并等它们删除临时文件。 */
    @PreDestroy
    void shutdown() throws InterruptedException {
        executor.shutdownNow();
        if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
            LOGGER.warn("仍有分析没有结束，临时文件可能没有删除");
        }
    }

    private void requireReadable(Path file) {
        try (ExcelReader reader = new ExcelReader(file.toFile())) {
            reader.listSheets();
        } catch (IOException | RuntimeException e) {
            // 损坏的文件会让 POI 抛出多种运行时异常
            LOGGER.warn("上传的文件无法读取：{}", e.toString());
            throw new AnalysisException(ErrorCode.FILE_UNREADABLE);
        }
    }

    private void run(String id, Path file) {
        AnalysisResult result;
        try {
            result = analyze(id, file);
        } catch (Throwable e) {
            // 包括内存不足：无论如何都要结束，否则前端会一直等待
            LOGGER.error("分析失败，id={}", id, e);
            result = failed(toErrorCode(e), List.of());
        } finally {
            release(file);
        }
        store.finish(id, result);
    }

    private AnalysisResult analyze(String id, Path file) throws IOException {
        long start = System.nanoTime();
        ParseOutcome parsed = parseService.parse(file.toFile());
        long parsedAt = System.nanoTime();
        ExtractionResult extracted = parsed.result();
        LOGGER.info("岗位提取结束，id={}，状态 {}，岗位 {}，提交 {} 次，token {}+{}，{} 毫秒", id, extracted.status(),
                extracted.jobs().size(), parsed.attempts(), parsed.promptTokens(), parsed.completionTokens(),
                (parsedAt - start) / 1_000_000);
        List<String> notices = new ArrayList<>(limit(extracted.reviewReasons().stream()
                .map(ReviewReason::notice).toList()));
        if (extracted.jobs().isEmpty()) {
            return failed(ErrorCode.NO_JOBS_FOUND, notices);
        }

        store.updateStage(id, AnalysisStage.READING_REQUIREMENTS);
        RequirementOutcome split = requirementService.split(extracted.jobs());
        LOGGER.info("条件拆分结束，id={}，token {}+{}，{} 毫秒", id, split.promptTokens(), split.completionTokens(),
                (System.nanoTime() - parsedAt) / 1_000_000);

        List<JobVO> jobs = new ArrayList<>();
        for (JobRequirements job : split.jobs()) {
            jobs.add(toVO(String.valueOf(jobs.size() + 1), job, extracted.globalConditions(), parsed.interrupted()));
        }
        if (parsed.interrupted()) {
            notices.add("The AI service stopped partway through, so some jobs or requirements may be missing.");
        }
        long incomplete = split.jobs().stream().filter(job -> !job.problems().isEmpty()).count();
        if (incomplete > 0) {
            notices.add("Some requirements could not be read for " + incomplete + " of " + jobs.size()
                    + " jobs. Please check the original text.");
        }
        return new AnalysisResult(null, List.copyOf(notices), List.copyOf(jobs));
    }

    private static JobVO toVO(String id, JobRequirements requirements, List<Condition> globalConditions,
            boolean interrupted) {
        List<Condition> conditions = new ArrayList<>(requirements.conditions());
        // 岗位自己已写明的相同条件不重复添加
        globalConditions.stream().filter(global -> requirements.conditions().stream().noneMatch(own ->
                own.type().equals(global.type()) && own.value().equals(global.value())
                        && own.required() == global.required())).forEach(conditions::add);

        JobRow job = requirements.job();
        String sourceText = requirements.sourceText();
        return new JobVO(id, job.fields().get(ParsePlan.FIELD_TITLE), job.fields().get(ParsePlan.FIELD_EMPLOYER),
                job.fields().get(ParsePlan.FIELD_LOCATIONS), job.sheetName(), job.rowNo(),
                sourceText.isEmpty() ? null : sourceText, !interrupted && requirements.problems().isEmpty(),
                conditions.stream().map(c -> new ConditionVO(ConditionType.of(c.type()), c.value(), c.required(),
                        c.relaxable(), c.evidence())).toList());
    }

    private static List<String> limit(List<String> notices) {
        if (notices.size() <= MAX_NOTICES) {
            return notices;
        }
        List<String> limited = new ArrayList<>(notices.subList(0, MAX_NOTICES));
        limited.add("There are " + (notices.size() - MAX_NOTICES) + " more issues in this file.");
        return limited;
    }

    private static AnalysisResult failed(ErrorCode code, List<String> notices) {
        return new AnalysisResult(code, List.copyOf(notices), List.of());
    }

    private static ErrorCode toErrorCode(Throwable e) {
        ErrorCode code = ErrorCode.INTERNAL_ERROR;
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            // 超时异常来自 JDK、Netty 等不同的库，没有共同的父类
            if (cause.getClass().getSimpleName().contains(TIMEOUT)) {
                return ErrorCode.MODEL_TIMEOUT;
            }
            if (cause instanceof RestClientException || cause instanceof TransientAiException
                    || cause instanceof NonTransientAiException) {
                code = ErrorCode.MODEL_UNAVAILABLE;
            }
        }
        return code;
    }

    private void release(Path file) {
        slots.release();
        try {
            if (file != null) {
                Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            LOGGER.warn("临时文件删除失败：{}", file, e);
        }
    }
}
