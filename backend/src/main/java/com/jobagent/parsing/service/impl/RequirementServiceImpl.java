package com.jobagent.parsing.service.impl;

import com.jobagent.parsing.RequirementReply;
import com.jobagent.parsing.RequirementTexts;
import com.jobagent.parsing.RequirementTexts.Checked;
import com.jobagent.parsing.model.ExtractionResult.JobRow;
import com.jobagent.parsing.model.JobRequirements;
import com.jobagent.parsing.model.RequirementOutcome;
import com.jobagent.parsing.service.RequirementService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/**
 * 分批调用模型拆分任职要求。相同的文字只处理一次；未通过核对的重试一次。
 *
 * @author Sean
 * @date 2026/12/25
 */
@Service
public class RequirementServiceImpl implements RequirementService {

    private static final Logger LOGGER = LoggerFactory.getLogger(RequirementServiceImpl.class);

    /** 每次调用最多处理的文字条数 */
    private static final int MAX_BATCH_SIZE = 8;

    /** 同时进行的调用数，避免触发模型限流 */
    private static final int CONCURRENCY = 4;

    private final ChatClient chatClient;
    private final String systemPrompt;
    private final BeanOutputConverter<RequirementReply> converter = new BeanOutputConverter<>(RequirementReply.class);

    public RequirementServiceImpl(ChatClient.Builder builder,
            @Value("classpath:prompts/split-requirements.md") Resource prompt) throws IOException {
        this.chatClient = builder.build();
        this.systemPrompt = prompt.getContentAsString(StandardCharsets.UTF_8);
    }

    @Override
    public RequirementOutcome split(List<JobRow> jobs) {
        Map<JobRow, String> texts = new LinkedHashMap<>();
        jobs.forEach(job -> texts.put(job, RequirementTexts.of(job)));
        List<String> distinct = texts.values().stream().filter(text -> !text.isEmpty()).distinct().toList();

        Usage usage = new Usage(new AtomicInteger(), new AtomicInteger());
        Map<String, Checked> results = askAll(distinct, Map.of(), usage);
        // 调用失败的批次不在结果中，也不再重试：模型客户端已经重试过
        List<String> failed = distinct.stream()
                .filter(text -> results.containsKey(text) && !results.get(text).problems().isEmpty()).toList();
        askAll(failed, results, usage).forEach((text, retried) -> {
            // 重试后问题没有减少，就保留第一次的结果
            if (retried.problems().size() < results.get(text).problems().size()) {
                // 重试时模型可能不再返回不明确的条件，不能因此当成完整
                List<String> ambiguous = Stream.concat(results.get(text).ambiguous().stream(),
                        retried.ambiguous().stream()).distinct().toList();
                results.put(text, new Checked(retried.conditions(), retried.problems(), ambiguous));
            }
        });

        List<JobRequirements> split = texts.entrySet().stream().map(entry -> {
            Checked checked = entry.getValue().isEmpty() ? Checked.EMPTY
                    : results.getOrDefault(entry.getValue(), Checked.CALL_FAILED);
            return RequirementTexts.toRequirements(entry.getKey(), checked);
        }).toList();
        return new RequirementOutcome(split, usage.prompt().get(), usage.completion().get());
    }

    /** 并发处理全部文字；调用失败的批次不出现在返回值中。 */
    private Map<String, Checked> askAll(List<String> texts, Map<String, Checked> previous, Usage usage) {
        Map<String, Checked> results = new LinkedHashMap<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(CONCURRENCY)) {
            List<CompletableFuture<Map<String, Checked>>> futures = new ArrayList<>();
            // 文字较少时也分给全部并发调用，否则小文件要等一次很长的回复
            int batchSize = Math.clamp(Math.ceilDiv(texts.size(), CONCURRENCY), 1, MAX_BATCH_SIZE);
            for (int i = 0; i < texts.size(); i += batchSize) {
                List<String> batch = texts.subList(i, Math.min(i + batchSize, texts.size()));
                futures.add(CompletableFuture.supplyAsync(() -> ask(batch, previous, usage), executor));
            }
            for (CompletableFuture<Map<String, Checked>> future : futures) {
                try {
                    results.putAll(future.join());
                } catch (CompletionException e) {
                    LOGGER.warn("一批任职要求拆分失败，其余批次不受影响", e);
                }
            }
        }
        return results;
    }

    private Map<String, Checked> ask(List<String> batch, Map<String, Checked> previous, Usage usage) {
        ChatResponse response = chatClient.prompt()
                .messages(new SystemMessage(systemPrompt),
                        new UserMessage(RequirementTexts.toMessage(batch, previous) + converter.getFormat()))
                .call().chatResponse();
        usage.prompt().addAndGet(response.getMetadata().getUsage().getPromptTokens());
        usage.completion().addAndGet(response.getMetadata().getUsage().getCompletionTokens());

        RequirementReply reply = null;
        try {
            reply = converter.convert(response.getResult().getOutput().getText());
        } catch (RuntimeException e) {
            LOGGER.warn("条件拆分的返回格式错误", e);
        }
        return RequirementTexts.check(batch, reply);
    }

    /** 累计的 token 用量。 */
    private record Usage(AtomicInteger prompt, AtomicInteger completion) {
    }
}
