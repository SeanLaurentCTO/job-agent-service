package com.jobagent.parsing.service.impl;

import com.jobagent.parsing.TextJobExtractor;
import com.jobagent.parsing.TextJobReply;
import com.jobagent.parsing.model.ParseOutcome;
import com.jobagent.parsing.service.TextParseService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/**
 * 调用模型从粘贴的文字中找出岗位。返回格式错误时重试一次。
 *
 * @author Sean
 * @date 2026/12/28
 */
@Service
public class TextParseServiceImpl implements TextParseService {

    private static final Logger LOGGER = LoggerFactory.getLogger(TextParseServiceImpl.class);
    private static final int MAX_ATTEMPTS = 2;

    private final ChatClient chatClient;
    private final String systemPrompt;
    private final BeanOutputConverter<TextJobReply> converter = new BeanOutputConverter<>(TextJobReply.class);

    public TextParseServiceImpl(ChatClient.Builder builder,
            @Value("classpath:prompts/extract-text-jobs.md") Resource prompt) throws IOException {
        this.chatClient = builder.build();
        this.systemPrompt = prompt.getContentAsString(StandardCharsets.UTF_8);
    }

    @Override
    public ParseOutcome parse(String text) {
        TextJobExtractor extractor = new TextJobExtractor(text);
        String message = "<posting>\n" + extractor.toMessage() + "</posting>\n\n" + converter.getFormat();
        int promptTokens = 0;
        int completionTokens = 0;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            ChatResponse response = chatClient.prompt()
                    .messages(new SystemMessage(systemPrompt), new UserMessage(message)).call().chatResponse();
            promptTokens += response.getMetadata().getUsage().getPromptTokens();
            completionTokens += response.getMetadata().getUsage().getCompletionTokens();
            TextJobReply reply = convert(response);
            if (reply != null) {
                return new ParseOutcome(extractor.extract(reply), attempt, false, response.getMetadata().getModel(),
                        promptTokens, completionTokens);
            }
        }
        throw new NonTransientAiException("模型连续返回错误的格式");
    }

    /** 格式错误时返回 null。 */
    private TextJobReply convert(ChatResponse response) {
        try {
            return converter.convert(response.getResult().getOutput().getText());
        } catch (RuntimeException e) {
            // 异常信息可能包含粘贴的内容，只记录类型
            LOGGER.warn("岗位提取的返回格式错误：{}", e.getClass().getSimpleName());
            return null;
        }
    }
}
