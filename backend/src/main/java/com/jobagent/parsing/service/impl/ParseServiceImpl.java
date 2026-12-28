package com.jobagent.parsing.service.impl;

import com.jobagent.parsing.ExcelReader;
import com.jobagent.parsing.SheetTools;
import com.jobagent.parsing.model.ExtractionResult;
import com.jobagent.parsing.model.ExtractionResult.Status;
import com.jobagent.parsing.model.ParseOutcome;
import com.jobagent.parsing.service.ParseService;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.model.tool.ToolCallLimitExceededException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/**
 * 通过 Spring AI 调用模型完成解析。
 *
 * @author Sean
 * @date 2026/12/25
 */
@Service
public class ParseServiceImpl implements ParseService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ParseServiceImpl.class);

    private final ChatClient chatClient;
    private final String systemPrompt;

    public ParseServiceImpl(ChatClient.Builder builder,
            @Value("classpath:prompts/parse-plan.md") Resource prompt) throws IOException {
        this.chatClient = builder.build();
        this.systemPrompt = prompt.getContentAsString(StandardCharsets.UTF_8);
    }

    @Override
    public ParseOutcome parse(File file) throws IOException {
        try (ExcelReader reader = new ExcelReader(file)) {
            SheetTools tools = new SheetTools(reader);
            ChatResponseMetadata metadata = null;
            boolean interrupted = false;
            try {
                // 直接传消息对象，避免提示词被当作模板处理
                metadata = chatClient.prompt()
                        .messages(new SystemMessage(systemPrompt), new UserMessage("请分析这份表格并提交解析方案。"))
                        .tools(tools)
                        .call().chatResponse().getMetadata();
            } catch (ToolCallLimitExceededException e) {
                // 已有的提取结果仍然可用
                LOGGER.warn("工具调用超过上限，file={}", file.getName(), e);
            } catch (RuntimeException e) {
                if (tools.result() == null || tools.result().jobs().isEmpty()) {
                    throw e;
                }
                // 方案通过后只差收尾回复，结果不受影响
                interrupted = tools.result().status() != Status.PASSED;
                LOGGER.warn("模型中途出错，保留已提取的岗位，file={}", file.getName(), e);
            }
            return toOutcome(tools, interrupted, metadata);
        }
    }

    private ParseOutcome toOutcome(SheetTools tools, boolean interrupted, ChatResponseMetadata metadata) {
        ExtractionResult result = tools.result();
        if (result == null) {
            result = new ExtractionResult(Status.REJECTED, List.of("AI 没有提交有效的解析方案"),
                    List.of(), List.of(), List.of(), List.of());
        }
        if (metadata == null) {
            return new ParseOutcome(result, tools.attempts(), interrupted, null, null, null);
        }
        return new ParseOutcome(result, tools.attempts(), interrupted, metadata.getModel(),
                metadata.getUsage().getPromptTokens(), metadata.getUsage().getCompletionTokens());
    }
}
