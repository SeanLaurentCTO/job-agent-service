package com.jobagent.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.parsing.TextJobReply.Item;
import com.jobagent.parsing.model.ExtractionResult;
import com.jobagent.parsing.model.ExtractionResult.JobRow;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 粘贴文字的岗位核对测试，AI 的回复由测试给出。
 *
 * @author Sean
 * @date 2026/12/28
 */
class TextJobExtractorTest {

    private static final String TWO_JOBS = """
            Acme Demo Labs is hiring in Brisbane.
            All applicants must be Australian citizens.

            Data Analyst
            - Bachelor's degree in Statistics

            Software Engineer
            - Master's degree
            """;

    @Test
    void numbersSentencesOfTheOriginalText() {
        assertThat(new TextJobExtractor("Data Analyst. Must hold a degree, e.g. Law.\r\n\r\n本科；硕士优先。").toMessage())
                .isEqualTo("[1] Data Analyst.\n[2] Must hold a degree, e.g. Law.\n[3] 本科；\n[4] 硕士优先。\n");
    }

    @Test
    void appliesSharedRequirementsToEveryJob() {
        List<JobRow> jobs = extract(TWO_JOBS, List.of(2), job("Data Analyst", 4), job("Software Engineer", 6)).jobs();
        assertThat(jobs).hasSize(2).allSatisfy(job -> {
            assertThat(job.unrecognized()).isEmpty();
            assertThat(requirements(job)).contains("Australian citizens");
            assertThat(job.sheetName()).isNull();
        });
        assertThat(requirements(jobs.get(0))).contains("Statistics").doesNotContain("Master");
        assertThat(jobs.get(0).fields()).containsEntry("employer", "Acme Demo Labs")
                .containsEntry("locations", "Brisbane");
    }

    @Test
    void unassignedRequirementMakesJobsIncomplete() {
        assertThat(uncertain(TWO_JOBS, List.of(), job("Data Analyst", 4), job("Software Engineer", 6)))
                .containsExactly(true, true);
        assertThat(uncertain(TWO_JOBS, List.of(2), job("Data Analyst", 4), job("Software Engineer")))
                .containsExactly(true, true);
    }

    @Test
    void suspiciousAssignmentMakesJobsIncomplete() {
        // 共用要求只给了一个岗位
        assertThat(uncertain(TWO_JOBS, List.of(), job("Data Analyst", 2, 4), job("Software Engineer", 6)))
                .containsExactly(false, true);
        // 两个岗位的要求对调
        assertThat(uncertain(TWO_JOBS, List.of(2), job("Data Analyst", 6), job("Software Engineer", 4)))
                .containsExactly(true, true);
        // 一个岗位的要求被当成共用要求
        assertThat(uncertain(TWO_JOBS, List.of(2, 4), job("Data Analyst"), job("Software Engineer", 6)))
                .containsExactly(false, true);
    }

    @Test
    void trailingApplicantRequirementMayBeShared() {
        String text = "Data Analyst\nBachelor's degree\n\nNurse\nBachelor's degree\n\nApplicants must be citizens.";
        assertThat(uncertain(text, List.of(), job("Data Analyst", 2), job("Nurse", 4, 5))).containsExactly(true, false);
        assertThat(uncertain(text, List.of(5), job("Data Analyst", 2), job("Nurse", 4))).containsExactly(false, false);
    }

    @Test
    void sentenceNamingSeveralJobsIsUncertain() {
        String text = "The Data Analyst needs a Bachelor's degree, the Nurse needs a Master's degree.";
        assertThat(uncertain(text, List.of(), job("Data Analyst", 1), job("Nurse", 1))).containsExactly(true, true);
    }

    @Test
    void singleJobKeepsEveryRequirement() {
        String text = "Nurse\nMust be a citizen.\nNice to have:\nMaster's degree";
        JobRow job = extract(text, List.of(), job("Nurse")).jobs().getFirst();
        assertThat(job.unrecognized()).isEmpty();
        assertThat(requirements(job)).isEqualTo("Must be a citizen.\nNice to have:\nMaster's degree");
    }

    @Test
    void discardsInventedContent() {
        ExtractionResult result = extract(TWO_JOBS, List.of(2, 99, -1),
                new Item("Data Analyst", "Invented Corp", "Paris", Arrays.asList(4, null, 1000)),
                new Item("Chief Wizard", "Acme Demo Labs", null, List.of(6)));
        assertThat(result.jobs()).hasSize(1);
        assertThat(result.jobs().getFirst().fields()).containsOnlyKeys("title", "otherRequirements")
                .containsEntry("title", "Data Analyst");
        // 被丢弃的岗位的要求没有归属
        assertThat(result.jobs().getFirst().unrecognized()).isNotEmpty();
        assertThat(result.reviewReasons()).hasSize(1);
        assertThat(extract(TWO_JOBS, List.of(), new Item("Chief Wizard", null, null, null)).jobs()).isEmpty();
        assertThat(extract(TWO_JOBS, List.of(), new Item("Data Anal", null, null, null)).jobs()).isEmpty();
        assertThat(new TextJobExtractor(TWO_JOBS).extract(new TextJobReply(null, null)).jobs()).isEmpty();
    }

    @Test
    void handlesSpecialCharacters() {
        String text = "C++ & C# Dev 🚀 <b>(R&D)</b>"
                + "\u2028Location: São Paulo\tBrazil\n\"Bachelor’s\" degree \\d+ $1 required";
        JobRow job = extract(text, List.of(), new Item("C++ & C# Dev 🚀 <b>(R&D)</b>", null, "São Paulo Brazil",
                List.of(3))).jobs().getFirst();
        assertThat(job.fields()).containsEntry("title", "C++ & C# Dev 🚀 <b>(R&D)</b>")
                .containsEntry("locations", "São Paulo Brazil")
                .containsEntry("otherRequirements", "\"Bachelor’s\" degree \\d+ $1 required");
    }

    @Test
    void keepsNamesAsPasted() {
        String text = "【急聘】数据分析师（２０２７届）\n示例星图科技有限公司（虚构）　招聘\n地点：Cafe\u0301 “Ｂ”\r\n  Tower，Children´s ㈱例\n"
                + "本科及以上学历。";
        // AI 可能返回半角写法，也可能照抄原文
        for (Item item : List.of(
                new Item("数据分析师(2027届)", "示例星图科技有限公司(虚构)", "Café \"b\" tower", List.of(5)),
                new Item("数据分析师（２０２７届）", "示例星图科技有限公司（虚构）", "Café “Ｂ” Tower", List.of(5)))) {
            JobRow job = extract(text, List.of(), item).jobs().getFirst();
            assertThat(job.fields()).containsEntry("title", "数据分析师（２０２７届）")
                    .containsEntry("employer", "示例星图科技有限公司（虚构）")
                    .containsEntry("locations", "Cafe\u0301 “Ｂ” Tower");
        }
        assertThat(extract(text, List.of(), new Item("Children´s ㈱例", "示例星图(北京)", null, List.of()))
                .jobs().getFirst().fields()).containsEntry("title", "Children´s ㈱例").doesNotContainKey("employer");
        // 只匹配到“㈱”展开后的一部分，原文没有对应的写法
        assertThat(extract(text, List.of(), new Item("株)例", null, null, List.of())).jobs().getFirst().fields())
                .containsEntry("title", "株)例");
    }

    @Test
    void fullWidthTitlesStillSeparateJobs() {
        String text = "数据分析师（南京）\n本科及以上学历\n\n数据分析师（上海）\n硕士及以上学历";
        assertThat(uncertain(text, List.of(), job("数据分析师(南京)", 2), job("数据分析师(上海)", 4)))
                .containsExactly(false, false);
        assertThat(uncertain(text, List.of(), job("数据分析师(南京)", 4), job("数据分析师(上海)", 2)))
                .containsExactly(true, true);
    }

    private static List<Boolean> uncertain(String text, List<Integer> shared, Item... jobs) {
        return extract(text, shared, jobs).jobs().stream().map(job -> !job.unrecognized().isEmpty()).toList();
    }

    private static ExtractionResult extract(String text, List<Integer> shared, Item... jobs) {
        return new TextJobExtractor(text).extract(new TextJobReply(List.of(jobs), shared));
    }

    private static Item job(String title, Integer... requirements) {
        return new Item(title, "Acme Demo Labs", "Brisbane", List.of(requirements));
    }

    private static String requirements(JobRow job) {
        return job.fields().get("otherRequirements");
    }
}
