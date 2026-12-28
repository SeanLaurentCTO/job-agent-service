package com.jobagent.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.parsing.model.Condition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 英文条件核对测试。
 *
 * @author Sean
 * @date 2026/12/28
 */
class EnglishConditionTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
        "education|ASSOCIATE|Associate degree in Business|true",
        "education|ASSOCIATE|Associate Director|false",
        "education|BACHELOR|Bachelor’s degree or above|true",
        "education|BACHELOR|BSc in Physics|true",
        "education|BACHELOR|B.S. in Physics|true",
        "education|BACHELOR|BA in History|true",
        "education|BACHELOR|BA experience|false",
        "education|MASTER|Master's degree|true",
        "education|MASTER|Masters degree|true",
        "education|MASTER|Master of Engineering|true",
        "education|MASTER|MSc or MBA|true",
        "education|MASTER|master the skills|false",
        "education|MASTER|Scrum Master|false",
        "education|MASTER|Certified Scrum Master level|false",
        "education|MASTER|mastery of Java|false",
        "education|MASTER|MS Office|false",
        "education|MASTER|Bachelor's degree|false",
        "education|DOCTOR|PhD in Chemistry|true",
        "education|DOCTOR|Ph.D. required|true",
        "education|DOCTOR|doctor's certificate|false",
        "experience|3|3+ years of experience|true",
        "experience|3|at least three years' experience|true",
        "experience|3|3-5 yrs experience|true",
        "experience|5|3-5 yrs experience|false",
        "experience|3|13 years of experience|false",
        "experience|18|must be 18 years old|false",
        "maxAge|35|Applicants must be under 35 years old|true",
        "maxAge|35|aged 18 to 35|true",
        "maxAge|18|aged 18 to 35|false",
        "maxAge|35|35 years or younger|true",
        "maxAge|18|at least 18 years old|false",
        "graduateYears|2027|graduating in 2027|true",
        "graduateYears|2026|Class of 2025-2027|true",
        "graduateYears|2027|founded in 2027|false",
        "majors|Computer Science|degree in computer science or IT|true",
        "majors|Art|degree in Martial Arts|false",
        "majors|C|degree in Computing|false",
        "certificate|CPA|CPA certification|true",
        "certificate|CPA|CPAs|false"})
    void matchesWholeWordsOnly(String type, String value, String evidence, boolean expected) {
        assertThat(ConditionChecker.valueMatches(type, value, evidence)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
        "Master's degree|Master's degree preferred.",
        "Master's degree|Master's degree is highly desirable.",
        "Master's degree|A Master's degree would be a plus.",
        "Master's degree|Master's degree (preferred)",
        "Master's degree|Bachelor's degree required, Master's degree preferred.",
        "Master's degree|Preferred: Master's degree",
        "Master's degree|A Master's degree is not required."})
    void preferredIsNeverRequired(String evidence, String source) {
        assertThat(check("MASTER", true, evidence, source)).isNotNull()
                .satisfies(condition -> assertThat(condition.required()).isFalse());
    }

    @Test
    void requirementNextToPreferenceStaysRequired() {
        assertThat(check("BACHELOR", true, "Bachelor's degree",
                "Bachelor's degree required, Master's degree preferred"))
                .satisfies(condition -> assertThat(condition.required()).isTrue());
        assertThat(check("BACHELOR", true, "Bachelor's degree", "Bachelor's degree (Master's preferred)").required())
                .isTrue();
    }

    @Test
    void headingDecidesWhetherItemsArePreferred() {
        String source = "Requirements:\n- Bachelor's degree\nNice to have:\n- Master's degree";
        assertThat(check("MASTER", false, "Master's degree", source).required()).isFalse();
        assertThat(check("BACHELOR", true, "Bachelor's degree", source).required()).isTrue();
        // AI 的判断与原文冲突时不采用，由调用方标为不完整
        assertThat(check("MASTER", true, "Master's degree", source)).isNull();
        assertThat(check("BACHELOR", false, "Bachelor's degree", source)).isNull();
    }

    @Test
    void marksRelaxableAndEquivalent() {
        assertThat(check("BACHELOR", true, "Bachelor's degree", "Bachelor's degree or equivalent experience")
                .relaxable()).isTrue();
        assertThat(check("BACHELOR", true, "Bachelor's degree", "Bachelor's degree, may be waived for veterans")
                .relaxable()).isTrue();
        assertThat(check("BACHELOR", true, "Bachelor's degree", "Bachelor's degree required").relaxable()).isFalse();
    }

    @Test
    void evidenceMustBeInSource() {
        assertThat(check("BACHELOR", true, "Bachelor's degree", "We value curiosity")).isNull();
        // 大小写、弯引号和换行不影响
        assertThat(check("BACHELOR", true, "bachelor's degree", "A Bachelor’s\ndegree is required")).isNotNull();
    }

    private static Condition check(String value, boolean required, String evidence, String source) {
        return ConditionChecker.check(Condition.EDUCATION, value, required, evidence, source);
    }
}
