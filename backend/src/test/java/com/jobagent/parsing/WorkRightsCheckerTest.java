package com.jobagent.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.parsing.model.Condition;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 工作权利核对测试。
 *
 * @author Sean
 * @date 2026/12/28
 */
class WorkRightsCheckerTest {

    private static final List<String> VALUES =
            List.of(Condition.CITIZEN, Condition.CITIZEN_OR_PR, Condition.NO_SPONSORSHIP);

    /** 只有正确的值能通过，另外两个都不能通过。 */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "须为澳大利亚公民                                                 | CITIZEN",
        "仅限中国公民                                                     | CITIZEN",
        "Must be an Australian citizen                                    | CITIZEN",
        "Applicants must be U.S. citizens                                 | CITIZEN",
        "Australian citizenship is required                               | CITIZEN",
        "须为澳大利亚公民或永久居民                                       | CITIZEN_OR_PR",
        "仅限公民、PR 申请                                                | CITIZEN_OR_PR",
        "must be an Australian citizen or permanent resident              | CITIZEN_OR_PR",
        "Australian Citizenship or Permanent Residency required           | CITIZEN_OR_PR",
        "不提供签证担保                                                   | NO_SPONSORSHIP",
        "公司无法提供工作签证担保                                         | NO_SPONSORSHIP",
        "须有合法工作权利                                                 | NO_SPONSORSHIP",
        "no visa sponsorship                                              | NO_SPONSORSHIP",
        "We are unable to offer visa sponsorship                          | NO_SPONSORSHIP",
        "Visa sponsorship is not available                                | NO_SPONSORSHIP",
        "full working rights                                              | NO_SPONSORSHIP",
        "Applicants must have full working rights in Australia            | NO_SPONSORSHIP",
        "Must be authorized to work in the US without sponsorship         | NO_SPONSORSHIP",
        "Work rights: must have the right to work in Australia            | NO_SPONSORSHIP"})
    void acceptsOnlyTheValueStatedInText(String text, String expected) {
        for (String value : VALUES) {
            Condition condition = check(value, true, text, "1. 本科及以上；\n2. " + text + "；\n3. 能适应出差");
            if (value.equals(expected)) {
                assertThat(condition).isEqualTo(new Condition(Condition.WORK_RIGHTS, value, true, false, text));
                assertThat(WorkRightsChecker.uncovered(text, List.of(condition))).isEmpty();
            } else {
                assertThat(condition).as(value).isNull();
            }
        }
        assertThat(WorkRightsChecker.uncovered(text, List.of())).hasSize(1);
    }

    /** 提到了工作权利，但归不进三类：任何值都不能通过，并且必须报告。 */
    @ParameterizedTest
    @ValueSource(strings = {
        "具有中华人民共和国国籍", "外籍人士须持有效签证", "可提供签证担保", "不限公民身份", "非澳大利亚公民亦可申请",
        "Visa sponsorship is available", "Citizenship is not required", "Must be a permanent resident",
        "Open to all applicants regardless of citizenship or visa status",
        "Must be a citizen, permanent resident or hold a valid work visa",
        "Australian citizen or permanent resident with full working rights",
        "Must have permanent working rights", "Must hold a subclass 485 visa", "Student visa holders welcome",
        "Must be able to obtain a baseline security clearance", "Must be a US national",
        "Citizens only unless otherwise approved", "Must be PR", "Working rights:\n- full"})
    void reportsUnclassifiedMentions(String text) {
        for (String value : VALUES) {
            assertThat(check(value, true, text, text)).as(value).isNull();
            assertThat(check(value, false, text, text)).as(value).isNull();
        }
        assertThat(WorkRightsChecker.uncovered(text, List.of())).isNotEmpty();
    }

    @Test
    void looksAtTheWholeSentence() {
        // 片段漏掉了“或永久居民”
        assertThat(check(Condition.CITIZEN, true, "must be an Australian citizen",
                "You must be an Australian citizen or permanent resident.")).isNull();
        assertThat(check(Condition.CITIZEN, true, "须为澳大利亚公民", "须为澳大利亚公民或永久居民")).isNull();
        // 片段得不出完整的值
        assertThat(check(Condition.CITIZEN_OR_PR, true, "Australian citizen",
                "must be an Australian citizen or permanent resident")).isNull();
        // 原文中没有
        assertThat(check(Condition.CITIZEN, true, "must be a citizen", "Java")).isNull();
        // 换行后的例外说明要单独报告
        Condition citizen = check(Condition.CITIZEN, true, "须为公民", "须为公民\n永久居民亦可");
        assertThat(citizen).isNotNull();
        assertThat(WorkRightsChecker.uncovered("须为公民\n永久居民亦可", List.of(citizen))).containsExactly("永久居民亦可");
    }

    @Test
    void preferenceMustBeCertain() {
        String preferred = "澳大利亚公民优先";
        assertThat(check(Condition.CITIZEN, false, preferred, preferred).required()).isFalse();
        assertThat(check(Condition.CITIZEN, true, preferred, preferred)).isNull();
        // AI 把必须误标为优先时不采用，否则会漏掉硬条件
        String required = "Must be an Australian citizen, Java experience preferred";
        assertThat(check(Condition.CITIZEN, false, "Must be an Australian citizen", required)).isNull();
        assertThat(check(Condition.CITIZEN, true, "Must be an Australian citizen", required).required()).isTrue();
        // 优先条件不能代替同一段文字中的必须条件
        Condition soft = check(Condition.CITIZEN, false, preferred, preferred);
        assertThat(WorkRightsChecker.uncovered("须为澳大利亚公民", List.of(soft))).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"熟悉融资担保业务", "具有工作经验，工作权限管理", "身体健康，户籍不限", "Five years of work experience",
        "熟练使用PR、PS", "customs clearance", "leading national company"})
    void ignoresUnrelatedText(String text) {
        assertThat(WorkRightsChecker.mentions(text)).isFalse();
    }

    private static Condition check(String value, boolean required, String evidence, String source) {
        return ConditionChecker.check(Condition.WORK_RIGHTS, value, required, evidence, source);
    }

    @Test
    void acceptsEvidenceAcrossSentencesOnlyWhenTheyAgree() {
        String agree = "Applicants must have full working rights in Australia. Visa sponsorship is not available.";
        assertThat(ConditionChecker.check(Condition.WORK_RIGHTS, "NO_SPONSORSHIP", true, agree,
                "Req\n- " + agree + "\nOther"))
                .isNotNull();
        String differ = "Must be an Australian citizen. Visa sponsorship is not available.";
        assertThat(WorkRightsChecker.check("NO_SPONSORSHIP", true, differ, differ)).isNull();
        assertThat(WorkRightsChecker.check("CITIZEN", true, differ, differ)).isNull();
        // 两句都在原文中，但并不相邻
        assertThat(WorkRightsChecker.check("NO_SPONSORSHIP", true, agree, agree.replace(". ", ". Join us. "))).isNull();
    }
}
