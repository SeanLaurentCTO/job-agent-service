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

    /** 每次调用处理的文字条数 */
    private static final int BATCH_SIZE = 8;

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
        List<String> failed = distinct.stream().filter(text -> !results.get(text).problems().isEmpty()).toList();
        askAll(failed, results, usage).forEach((text, retried) -> {
            // 重试后问题没有减少，就保留第一次的结果
            if (retried.problems().size() < results.get(text).problems().size()) {
                results.put(text, retried);
            }
        });

        List<JobRequirements> split = texts.entrySet().stream().map(entry -> {
            Checked checked = results.getOrDefault(entry.getValue(), Checked.EMPTY);
            return new JobRequirements(entry.getKey(), checked.conditions(), checked.problems());
        }).toList();
        return new RequirementOutcome(split, usage.prompt().get(), usage.completion().get());
    }

    private Map<String, Checked> askAll(List<String> texts, Map<String, Checked> previous, Usage usage) {
        Map<String, Checked> results = new LinkedHashMap<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(CONCURRENCY)) {
            List<CompletableFuture<Map<String, Checked>>> futures = new ArrayList<>();
            for (int i = 0; i < texts.size(); i += BATCH_SIZE) {
                List<String> batch = texts.subList(i, Math.min(i + BATCH_SIZE, texts.size()));
                futures.add(CompletableFuture.supplyAsync(() -> ask(batch, previous, usage), executor));
            }
            futures.forEach(future -> results.putAll(future.join()));
        } catch (CompletionException e) {
            throw e.getCause() instanceof RuntimeException cause ? cause : e;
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
