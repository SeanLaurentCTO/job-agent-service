package com.jobagent.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.parsing.SampleExtractionTest.Expected;
import com.jobagent.parsing.SampleExtractionTest.ExpectedSheet;
import com.jobagent.parsing.SampleExtractionTest.SampleRow;
import com.jobagent.parsing.model.ExtractionResult.JobRow;
import com.jobagent.parsing.model.ParseOutcome;
import com.jobagent.parsing.service.ParseService;
import com.jobagent.parsing.service.impl.ParseServiceImpl;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.json.JsonMapper;

/**
 * 用真实通义千问解析样本并与标注比对，输出准确率和用量，不要求全对。
 * 会产生费用，默认不运行；用 -Dqwen.samples 指定样本编号，如 A-01,D-03，或用 all 运行全部。
 *
 * @author Sean
 * @date 2026/12/25
 */
@EnabledIfSystemProperty(named = "qwen.samples", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = "spring.autoconfigure.exclude="
        + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration")
class QwenSampleTest {

    /** 同时解析的文件数，避免触发模型限流 */
    private static final int CONCURRENCY = 4;

    @Autowired
    ParseService service;

    @Test
    void comparesWithAnnotations() throws Exception {
        String samples = System.getProperty("qwen.samples");
        File expectedDir = new File(SampleExtractionTest.SAMPLES, "expected");
        File[] files = expectedDir.listFiles((dir, name) -> name.endsWith(".json")
                && ("all".equals(samples) || Stream.of(samples.split(",")).anyMatch(name::startsWith)));
        assertThat(files).as("匹配的样本").isNotEmpty();

        List<Callable<String>> tasks = Stream.of(files).sorted().<Callable<String>>map(f -> () -> evaluate(f)).toList();
        try (ExecutorService executor = Executors.newFixedThreadPool(CONCURRENCY)) {
            for (var future : executor.invokeAll(tasks)) {
                System.out.println(future.get());
            }
        }
    }

    private String evaluate(File file) {
        Expected expected = JsonMapper.shared().readValue(file, Expected.class);
        long start = System.nanoTime();
        ParseOutcome outcome;
        try {
            outcome = service.parse(SampleExtractionTest.workbook(expected));
        } catch (Exception e) {
            return "[Qwen] " + expected.file() + " 异常 " + e;
        }

        Map<String, JobRow> jobs = new HashMap<>();
        outcome.result().jobs().forEach(job -> jobs.put(job.sheetName() + "#" + job.rowNo(), job));
        Set<String> expectedRows = new LinkedHashSet<>();
        Map<String, Integer> wrongFields = new TreeMap<>();
        Map<String, String> examples = new TreeMap<>();
        int fieldCount = 0;
        for (ExpectedSheet sheet : expected.sheets()) {
            if (sheet.hidden() || sheet.jobRows() == null) {
                continue;
            }
            sheet.jobRows().forEach(row -> expectedRows.add(sheet.name() + "#" + row));
            for (SampleRow sample : sheet.sampleRows()) {
                JobRow job = jobs.get(sheet.name() + "#" + sample.row());
                Map<String, String> actual = job == null ? Map.of() : job.fields();
                Map<String, String> wanted = SampleExtractionTest.strip(sample.fields());
                Set<String> names = new LinkedHashSet<>(wanted.keySet());
                names.addAll(actual.keySet());
                fieldCount += names.size();
                names.stream().filter(name -> !Objects.equals(wanted.get(name), actual.get(name)))
                        .forEach(name -> {
                            wrongFields.merge(name, 1, Integer::sum);
                            examples.putIfAbsent(name, "第 " + sample.row() + " 行 标注=" + brief(wanted.get(name))
                                    + " 实际=" + brief(actual.get(name)));
                        });
            }
        }
        List<String> missing = new ArrayList<>(expectedRows);
        missing.removeAll(jobs.keySet());
        List<String> extra = new ArrayList<>(jobs.keySet());
        extra.removeAll(expectedRows);
        return ("[Qwen] %s %s 提交 %d 次 | 岗位 %d/%d 漏 %d 多 %d | 字段共 %d 不一致 %s"
                + " | token %s+%s | %d 秒%n    问题：%s %s%n    差异示例：%s")
                .formatted(expected.file(), outcome.result().status(), outcome.attempts(),
                        expectedRows.size() - missing.size(), expectedRows.size(), missing.size(), extra.size(),
                        fieldCount, wrongFields, outcome.promptTokens(), outcome.completionTokens(),
                        (System.nanoTime() - start) / 1_000_000_000, outcome.result().errors(),
                        outcome.result().reviewReasons(), examples);
    }

    private String brief(String text) {
        return text == null ? "无" : "“" + text.substring(0, Math.min(40, text.length())).replace('\n', ' ')
                + "”(" + text.length() + " 字)";
    }

    @Configuration
    @EnableAutoConfiguration
    @Import(ParseServiceImpl.class)
    static class Config {
    }
}
