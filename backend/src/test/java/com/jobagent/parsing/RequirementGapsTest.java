package com.jobagent.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.parsing.model.Condition;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 现有条件无法准确表达的写法，以及漏拆的检查。
 *
 * @author Sean
 * @date 2026/12/28
 */
class RequirementGapsTest {

    @ParameterizedTest
    @ValueSource(strings = {
        "本科：会计学；硕士：法学", "本科专业：会计学\n研究生专业：法学", "会计学本科或法学硕士",
        "Bachelor's: Accounting; Master's: Law", "Bachelor's degree in Accounting or Master's degree in Law"})
    void majorsThatDependOnEducation(String text) {
        List<Condition> majors = text.contains("会计") ? majors("会计学", "法学") : majors("Accounting", "Law");
        assertThat(RequirementGaps.review(text, majors).problems()).contains("专业要求随学历不同");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "本科及以上学历，会计学、法学专业", "本科学历需3年经验；硕士学历需1年经验；会计学、法学专业",
        "法律（非法学）专业", "专业参照《本科专业目录》和《研究生专业目录》"})
    void sameMajorsForEveryone(String text) {
        assertThat(RequirementGaps.review(text, majors("会计学", "法学")).problems()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"不招收法学专业", "法学专业除外", "除法学专业外均可报名", "非法学专业", "专业不限，法学除外"})
    void excludedMajors(String text) {
        RequirementGaps.Reviewed reviewed = RequirementGaps.review(text, majors("法学"));
        assertThat(reviewed.conditions()).isEmpty();
        assertThat(reviewed.problems()).containsExactly("排除了某些专业");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Any major except Law", "All degrees excluding Law", "We do not accept Law graduates",
        "Law majors are not eligible", "Open to non-Law majors", "Law graduates need not apply"})
    void excludedEnglishMajors(String text) {
        RequirementGaps.Reviewed reviewed = RequirementGaps.review(text, majors("Law"));
        assertThat(reviewed.conditions()).isEmpty();
        assertThat(reviewed.problems()).containsExactly("排除了某些专业");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2025年及以后毕业", "2025届及以后毕业生", "2025年以前毕业", "毕业两年内",
        "2025年9月至2026年8月毕业", "Graduated in 2025 or later", "Must graduate after 2025", "Graduating by 2025",
        "Graduated within the last two years", "Graduating between June 2025 and May 2026", "2025+ graduates"})
    void openGraduationYears(String text) {
        RequirementGaps.Reviewed reviewed = RequirementGaps.review(text, years("2025"));
        assertThat(reviewed.conditions()).isEmpty();
        assertThat(reviewed.problems()).containsExactly("毕业年份是范围，不能逐年列出");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2025至2027届毕业生", "2025-2027年毕业", "25届-27届毕业生",
        "Graduating between 2025 and 2027", "Class of 2025 to 2027", "2025–2027 graduates"})
    void listsEveryYearOfFiniteRange(String text) {
        RequirementGaps.Reviewed reviewed = RequirementGaps.review(text, years("2025", "2027"));
        assertThat(reviewed.problems()).isEmpty();
        assertThat(reviewed.conditions()).extracting(Condition::value)
                .containsExactlyInAnyOrder("2025", "2026", "2027");
        assertThat(RequirementGaps.review(text, List.of()).problems()).isNotEmpty();
    }

    @Test
    void keepsExactYears() {
        for (String text : List.of("2027届毕业生", "2027届（2026年9月至2027年8月毕业）", "Graduating in 2027",
                "2027届毕业生，2025年12月以后出生")) {
            RequirementGaps.Reviewed reviewed = RequirementGaps.review(text, years("2027"));
            assertThat(reviewed.problems()).as(text).isEmpty();
            assertThat(reviewed.conditions()).as(text).hasSize(1);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"硕士及以上学历", "Master's degree required", "3年以上工作经验", "3+ years of experience",
        "年龄35周岁以下", "计算机等相关专业", "Degree in Law", "2027届毕业生", "Class of 2027"})
    void reportsMissedRequirements(String text) {
        assertThat(RequirementGaps.missing(text, List.of())).isNotEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"硕士优先", "Master's degree preferred", "专业不限", "专业：专业不限", "Certified Scrum Master",
        "Master the skills you need", "Mastery of Java", "Degree in any discipline", "Good communication skills"})
    void ignoresPreferencesAndUnrelatedText(String text) {
        assertThat(RequirementGaps.missing(text, List.of())).isEmpty();
    }

    @Test
    void reportsMissedHigherEducation() {
        List<Condition> bachelor = List.of(new Condition(Condition.EDUCATION, "BACHELOR", true, false, "x"));
        assertThat(RequirementGaps.missing("Bachelor's degree.\nPhD required.", bachelor)).hasSize(1);
        assertThat(RequirementGaps.missing("Bachelor's or Master's degree", bachelor)).isEmpty();
    }

    private static List<Condition> majors(String... values) {
        return conditions(Condition.MAJORS, values);
    }

    private static List<Condition> years(String... values) {
        return conditions(Condition.GRADUATE_YEARS, values);
    }

    private static List<Condition> conditions(String type, String... values) {
        return Arrays.stream(values).map(value -> new Condition(type, value, true, false, value)).toList();
    }
}
