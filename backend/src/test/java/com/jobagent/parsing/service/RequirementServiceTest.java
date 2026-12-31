package com.jobagent.parsing.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.parsing.model.Condition;
import com.jobagent.parsing.model.ExtractionResult.JobRow;
import com.jobagent.parsing.model.RequirementOutcome;
import com.jobagent.parsing.service.impl.RequirementServiceImpl;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
        assertThat(outcome.jobs()).extracting(job -> job.conditions().size()).containsExactly(1, 1, 1);
        // 学历列已识别，不经过 AI，也要带原文返回
        assertThat(outcome.jobs().get(2).conditions())
                .containsExactly(new Condition(Condition.EDUCATION, "BACHELOR", true, false, "本科"));
        assertThat(outcome.jobs().get(2).sourceText()).contains("本科");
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
    void keepsPreferredEducationNextToTheMinimum() {
        String reply = """
                {"items": [{"id": 1, "conditions": [
                  {"type": "education", "value": "BACHELOR", "required": true, "evidence": "本科以上学历"},
                  {"type": "education", "value": "MASTER", "required": false, "evidence": "硕士学历优先"}]}]}""";
        RequirementOutcome outcome = split(request -> reply, job(2, "本科以上学历，英语流利，硕士学历优先", null));

        assertThat(requests).hasSize(1);
        assertThat(outcome.jobs().get(0).conditions()).containsExactly(
                new Condition(Condition.EDUCATION, "BACHELOR", true, false, "本科以上学历"),
                new Condition(Condition.EDUCATION, "MASTER", false, false, "硕士学历优先"));
        assertThat(outcome.jobs().get(0).problems()).isEmpty();
    }

    @Test
    void ambiguousPreferenceIsReportedAndNotRetried() {
        String text = "本科及以上学历、有经验者优先";
        String reply = """
                {"items": [{"id": 1, "conditions": [
                  {"type": "education", "value": "BACHELOR", "required": %s, "evidence": "本科及以上学历"}%s]}]}""";
        for (String required : List.of("true", "false")) {
            requests.clear();
            RequirementOutcome outcome = split(request -> reply.formatted(required, ""), job(2, text, null));
            assertThat(requests).hasSize(1);
            assertThat(outcome.jobs().get(0).conditions()).isEmpty();
            assertThat(outcome.jobs().get(0).problems()).anyMatch(problem -> problem.contains("必须还是优先"));
        }

        // 因其他问题重试时，模型不再返回这一条，也不能当成完整
        String wrong = ", {\"type\": \"maxAge\", \"value\": \"30\", \"required\": true, \"evidence\": \"无\"}";
        RequirementOutcome retried = split(request -> request.contains("上次的问题")
                ? "{\"items\": [{\"id\": 1, \"conditions\": []}]}" : reply.formatted("true", wrong),
                job(2, text, null));
        assertThat(retried.jobs().get(0).problems()).anyMatch(problem -> problem.contains("必须还是优先"));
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
        assertThat(countBatches(2)).isEqualTo(2);
        // 少量文字分给 4 个并发调用，每批 2 条
        assertThat(countBatches(5)).isEqualTo(3);
        // 每批最多 8 条
        assertThat(countBatches(40)).isEqualTo(5);
    }

    @Test
    void failedBatchDoesNotAffectOthers() {
        JobRow[] jobs = IntStream.rangeClosed(1, 9).mapToObj(i -> job(i, "要求" + i, null)).toArray(JobRow[]::new);
        RequirementOutcome outcome = split(request -> {
            if (request.contains("要求1\n")) {
                throw new IllegalStateException("模型不可用");
            }
            return "{\"items\": [{\"id\": 1, \"conditions\": []}, {\"id\": 2, \"conditions\": []}, "
                    + "{\"id\": 3, \"conditions\": []}]}";
        }, jobs);

        // 每批 3 条：第一批失败且不重试，其余正常
        assertThat(requests).hasSize(3);
        assertThat(outcome.jobs()).hasSize(9);
        assertThat(outcome.jobs().subList(0, 3)).allSatisfy(job -> assertThat(job.problems()).isNotEmpty());
        assertThat(outcome.jobs().subList(3, 9)).allSatisfy(job -> assertThat(job.problems()).isEmpty());
    }

    private long countBatches(int texts) {
        requests.clear();
        split(request -> GOOD, IntStream.rangeClosed(1, texts).mapToObj(i -> job(i, "要求" + i, null))
                .toArray(JobRow[]::new));
        return requests.stream().filter(request -> !request.contains("上次的问题")).count();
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
        return new JobRow("岗位", rowNo, fields, null, minEducation, null, Map.of(), List.of(), List.of(),
                Set.of());
    }
}
