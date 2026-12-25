package com.jobagent.parsing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jobagent.parsing.model.Condition;
import com.jobagent.parsing.model.ExtractionResult.JobRow;
import com.jobagent.parsing.model.RequirementOutcome;
import com.jobagent.parsing.service.impl.RequirementServiceImpl;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.core.io.ClassPathResource;

/**
 * 条件拆分流程测试，用模拟模型，不联网、不产生费用。
 *
 * @author Sean
 * @date 2026/12/25
 */
class RequirementServiceTest {

    private static final String GOOD = """
            {"items": [{"id": 1, "conditions": [
              {"type": "maxAge", "value": "35", "required": true, "evidence": "35周岁以下"}]}]}""";

    /** 发给模型的用户消息；分批并发调用，需要线程安全 */
    private final List<String> requests = new CopyOnWriteArrayList<>();

    @Test
    void asksOncePerDistinctTextAndSkipsEmptyOnes() {
        RequirementOutcome outcome = split(request -> GOOD,
                job(2, "35周岁以下", null), job(3, "35周岁以下", null), job(4, null, "BACHELOR"));

        assertThat(requests).hasSize(1);
        assertThat(requests.get(0)).contains("35周岁以下").doesNotContain("id=\"2\"");
        assertThat(outcome.jobs()).extracting(job -> job.job().rowNo()).containsExactly(2, 3, 4);
        assertThat(outcome.jobs()).extracting(job -> job.conditions().size()).containsExactly(1, 1, 0);
        assertThat(outcome.jobs()).allSatisfy(job -> assertThat(job.problems()).isEmpty());
        assertThat(outcome.promptTokens()).isEqualTo(10);
    }

    @Test
    void retriesFailedTextOnceWithTheProblem() {
        RequirementOutcome outcome = split(
                request -> request.contains("上次的问题") ? GOOD : GOOD.replace("\"35\"", "\"30\""),
                job(2, "35周岁以下", null));

        assertThat(requests).hasSize(2);
        assertThat(requests.get(1)).contains("值与原文不一致");
        assertThat(outcome.jobs().get(0).conditions()).extracting(Condition::value).containsExactly("35");
        assertThat(outcome.jobs().get(0).problems()).isEmpty();
        assertThat(outcome.promptTokens()).isEqualTo(20);
    }

    @Test
    void ignoresExperienceWithoutYears() {
        String reply = """
                {"items": [{"id": 1, "conditions": [
                  {"type": "experience", "value": "0", "required": false, "evidence": "有相关经验者优先"}]}]}""";
        RequirementOutcome outcome = split(request -> reply, job(2, "有相关经验者优先", null));

        assertThat(requests).hasSize(1);
        assertThat(outcome.jobs().get(0).conditions()).isEmpty();
        assertThat(outcome.jobs().get(0).problems()).isEmpty();
    }

    @Test
    void reportsProblemsInsteadOfInventingConditions() {
        for (String reply : List.of("不是 JSON", "{\"items\": []}", "{\"items\": null}",
                GOOD.replace("35周岁以下", "年龄35周岁以下且身体健康"))) {
            requests.clear();
            RequirementOutcome outcome = split(request -> reply, job(2, "35周岁以下", null));

            assertThat(requests).hasSize(2);
            assertThat(outcome.jobs().get(0).conditions()).isEmpty();
            assertThat(outcome.jobs().get(0).problems()).isNotEmpty();
        }
    }

    @Test
    void splitsIntoBatches() {
        JobRow[] jobs = IntStream.rangeClosed(1, 20).mapToObj(i -> job(i, "要求" + i, null)).toArray(JobRow[]::new);
        split(request -> GOOD, jobs);

        assertThat(requests.stream().filter(request -> !request.contains("上次的问题"))).hasSize(3);
    }

    @Test
    void propagatesModelFailures() {
        assertThatThrownBy(() -> split(request -> {
            throw new IllegalStateException("模型不可用");
        }, job(2, "35周岁以下", null))).isInstanceOf(IllegalStateException.class).hasMessage("模型不可用");
    }

    private RequirementOutcome split(Function<String, String> reply, JobRow... jobs) {
        ChatModel model = prompt -> {
            String request = prompt.getInstructions().getLast().getText();
            requests.add(request);
            return new ChatResponse(List.of(new Generation(new AssistantMessage(reply.apply(request)))),
                    ChatResponseMetadata.builder().usage(new DefaultUsage(10, 5)).build());
        };
        try {
            return new RequirementServiceImpl(ChatClient.builder(model),
                    new ClassPathResource("prompts/split-requirements.md")).split(List.of(jobs));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private JobRow job(int rowNo, String requirements, String minEducation) {
        Map<String, String> fields = requirements == null ? Map.of("education", "本科")
                : Map.of("otherRequirements", requirements);
        return new JobRow("岗位", rowNo, fields, null, minEducation, null, Map.of(), List.of(), List.of());
    }
}
