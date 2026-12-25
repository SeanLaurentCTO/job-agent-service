package com.jobagent.parsing.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.parsing.model.ExtractionResult.Status;
import com.jobagent.parsing.model.ParseOutcome;
import com.jobagent.parsing.service.impl.ParseServiceImpl;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.AssistantMessage.ToolCall;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.chat.client.autoconfigure.ChatClientAutoConfiguration;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.autoconfigure.ToolCallingAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * 解析流程测试。用按脚本回复的模型代替通义千问，不联网、不产生费用；工具调用上限取自 application.yaml。
 *
 * @author Sean
 * @date 2026/12/25
 */
class ParseServiceTest {

    private static final String GOOD_PLAN = """
            {"plan": {"sheets": [{"name": "岗位", "role": "jobs", "headerRows": [1], "dataStartRow": 2,
              "columns": {"A": "title", "B": "headcount"}, "skipRows": [{"row": 4, "reason": "合计"}]}]}}""";
    private static final String BAD_PLAN = GOOD_PLAN.replace("\"dataStartRow\": 2", "\"dataStartRow\": 3");
    private static final String REVIEW_PLAN = GOOD_PLAN.replace("{\"row\": 4, \"reason\": \"合计\"}", "");

    @TempDir
    Path dir;

    @Test
    void feedsErrorsBackUntilPlanPasses() {
        ScriptedModel model = new ScriptedModel(
                call("list_sheets", "{}"),
                call("preview_rows", "{\"sheetName\": \"岗位\", \"startRow\": 1, \"endRow\": 10}"),
                call("submit_plan", BAD_PLAN),
                call("get_report", "{}"),
                call("submit_plan", GOOD_PLAN));

        ParseOutcome outcome = parse(model);

        assertThat(outcome.result().status()).isEqualTo(Status.PASSED);
        assertThat(outcome.result().jobs()).hasSize(2);
        assertThat(outcome.attempts()).isEqualTo(2);
        assertThat(model.toolResponses.get(0)).contains("岗位").contains("rowCount");
        assertThat(model.toolResponses.get(1)).contains("会计").contains("200 字以上").contains("（共 ");
        assertThat(model.toolResponses.get(2)).contains("REJECTED").contains("dataStartRow 必须是");
        assertThat(model.toolResponses.get(3)).contains("REJECTED");
        // 6 次模型调用的用量累计
        assertThat(outcome.promptTokens()).isEqualTo(60);
        assertThat(outcome.completionTokens()).isEqualTo(30);
    }

    @Test
    void stopsAcceptingPlansAfterThreeAttempts() {
        ScriptedModel model = new ScriptedModel(call("submit_plan", BAD_PLAN), call("submit_plan", BAD_PLAN),
                call("submit_plan", BAD_PLAN), call("submit_plan", GOOD_PLAN));

        ParseOutcome outcome = parse(model);

        assertThat(outcome.result().status()).isEqualTo(Status.REJECTED);
        assertThat(outcome.attempts()).isEqualTo(3);
        assertThat(model.toolResponses.get(3)).contains("提交次数已用完");
    }

    @Test
    void keepsReviewableResultWhenLaterPlanIsRejected() {
        ParseOutcome outcome = parse(new ScriptedModel(call("submit_plan", REVIEW_PLAN),
                call("submit_plan", BAD_PLAN)));

        assertThat(outcome.result().status()).isEqualTo(Status.NEEDS_REVIEW);
        assertThat(outcome.result().jobs()).hasSize(3);
    }

    @Test
    void survivesMalformedPlanAndMissingSubmission() {
        ScriptedModel model = new ScriptedModel(call("submit_plan", "{\"plan\": {\"sheets\": \"错误\"}}"),
                call("submit_plan", "{\"plan\": {\"sheets\": [null]}}"));

        ParseOutcome outcome = parse(model);

        assertThat(outcome.result().status()).isEqualTo(Status.REJECTED);
        assertThat(outcome.result().errors()).containsExactly("AI 没有提交有效的解析方案");
    }

    @Test
    void keepsResultWhenToolCallLimitIsExceeded() {
        List<AssistantMessage> script = new ArrayList<>(List.of(call("submit_plan", REVIEW_PLAN)));
        script.addAll(Collections.nCopies(50, call("list_sheets", "{}")));
        ScriptedModel model = new ScriptedModel(script.toArray(AssistantMessage[]::new));

        ParseOutcome outcome = parse(model);

        assertThat(outcome.result().status()).isEqualTo(Status.NEEDS_REVIEW);
        assertThat(model.calls).isLessThan(20);
    }

    private ParseOutcome parse(ScriptedModel model) {
        List<ParseOutcome> outcomes = new ArrayList<>();
        run(model, service -> {
            try {
                outcomes.add(service.parse(sample()));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
        return outcomes.get(0);
    }

    private void run(ChatModel model, Consumer<ParseService> test) {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withConfiguration(AutoConfigurations.of(ToolCallingAutoConfiguration.class,
                        ChatClientAutoConfiguration.class))
                .withBean(ChatModel.class, () -> model)
                .withUserConfiguration(ParseServiceImpl.class)
                .run(context -> test.accept(context.getBean(ParseService.class)));
    }

    private File sample() throws IOException {
        File file = dir.resolve("jobs.xlsx").toFile();
        try (Workbook workbook = WorkbookFactory.create(true); var out = new FileOutputStream(file)) {
            Sheet sheet = workbook.createSheet("岗位");
            String[][] rows = {{"岗位名称", "人数", "要求"}, {"会计", "2", "200 字以上" + "长".repeat(300)},
                    {"出纳", "1", ""}, {"合计", "3", ""}};
            for (int i = 0; i < rows.length; i++) {
                Row row = sheet.createRow(i);
                for (int j = 0; j < rows[i].length; j++) {
                    row.createCell(j).setCellValue(rows[i][j]);
                }
            }
            workbook.write(out);
        }
        return file;
    }

    private static AssistantMessage call(String tool, String arguments) {
        return AssistantMessage.builder().content("")
                .toolCalls(List.of(new ToolCall("id-" + tool, "function", tool, arguments))).build();
    }

    /** 依次返回预设的工具调用，用完后结束对话；每次调用记 10 个输入、5 个输出 token。 */
    private static class ScriptedModel implements ChatModel {

        private final List<AssistantMessage> script;
        private final List<String> toolResponses = new ArrayList<>();
        private int calls;

        ScriptedModel(AssistantMessage... script) {
            this.script = List.of(script);
        }

        @Override
        public ChatOptions getOptions() {
            return ToolCallingChatOptions.builder().build();
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            if (prompt.getInstructions().getLast() instanceof ToolResponseMessage message) {
                message.getResponses().forEach(response -> toolResponses.add(response.responseData()));
            }
            AssistantMessage reply = calls < script.size() ? script.get(calls) : new AssistantMessage("完成");
            calls++;
            return new ChatResponse(List.of(new Generation(reply)), ChatResponseMetadata.builder()
                    .model("scripted").usage(new DefaultUsage(10, 5)).build());
        }
    }
}
