package com.jobagent.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.parsing.model.Condition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 条件核对测试，文字取自真实岗位表的写法。
 *
 * @author Sean
 * @date 2026/12/25
 */
class ConditionCheckerTest {

    private static final String SOURCE = """
            1.大学本科及以上学历，法学、社会学等相关专业优先。
            2.具有3年及以上工作经验；中共党员，有央企经历者优先；
            3.年龄45周岁及以下，特别优秀者可放宽条件；
            4.持有注册会计师
            证书""";

    @ParameterizedTest
    @CsvSource({
        "education,BACHELOR,大学本科及以上学历,true", "education,MASTER,大学本科及以上学历,false",
        "education,本科,大学本科及以上学历,false",
        "maxAge,35,年龄35周岁及以下,true", "maxAge,35,年龄不超过35,true", "maxAge,40,年龄35-40周岁,true",
        "maxAge,5,年龄35周岁及以下,false", "maxAge,3,具有3年经验,false",
        "experience,3,具有3年及以上工作经验,true", "experience,3,具有三年以上工作经验,true",
        "experience,2,两年以上工作经验,true", "experience,5,５（含）年以上,true", "experience,3,3-5年工作经验,true",
        "experience,3,十三年以上,false", "experience,3,13年以上,false", "experience,35,年龄35周岁,false",
        "graduateYears,2026,2026届应届毕业生,true", "graduateYears,2026,26届毕业生,true",
        "graduateYears,2025,2026届应届毕业生,false",
        "majors,法学,法学、社会学等相关专业,true", "majors,金融学,法学、社会学等相关专业,false",
        "salary,10,10万元,false"})
    void acceptsOnlyValuesFoundInEvidence(String type, String value, String evidence, boolean expected) {
        assertThat(ConditionChecker.valueMatches(type, value, evidence)).isEqualTo(expected);
    }

    @Test
    void rejectsEvidenceThatIsNotInSource() {
        assertThat(check(Condition.MAX_AGE, "35", "年龄35周岁及以下")).isNull();
        // 下限不能当成上限，原文片段没有带上“年满”时也一样
        assertThat(ConditionChecker.check(Condition.MAX_AGE, "18", true, "18周岁", "年满18周岁")).isNull();
        assertThat(ConditionChecker.check(Condition.MAX_AGE, "18", true, "年龄18-35", "年龄18-35岁")).isNull();
        assertThat(ConditionChecker.check(Condition.MAX_AGE, "35", true, "18-35岁", "年龄18-35岁")).isNotNull();
        assertThat(ConditionChecker.check(Condition.MAX_AGE, "18", true, "older than 18",
                "Must be older than 18 years of age")).isNull();
        assertThat(check(Condition.MAJORS, "法学", "")).isNull();
        assertThat(check(Condition.MAJORS, "法学", null)).isNull();
    }

    @Test
    void acceptsEvidenceAcrossLinesAndWithTrailingPunctuation() {
        assertThat(check(Condition.CERTIFICATE, "注册会计师证书", "持有注册会计师证书")).isNotNull();
        assertThat(check(Condition.EXPERIENCE, "3", "具有3年及以上工作经验；")).isNotNull();
    }

    @Test
    void preferredConditionsAreNeverRequired() {
        // AI 都标为必须，由代码按所在分句更正
        assertThat(check(Condition.MAJORS, "法学", "法学、社会学等相关专业").required()).isFalse();
        assertThat(check(Condition.EDUCATION, "BACHELOR", "大学本科及以上学历").required()).isTrue();
        assertThat(check(Condition.POLITICAL_STATUS, "中共党员", "中共党员").required()).isTrue();
    }

    @Test
    void marksRelaxableConditions() {
        assertThat(check(Condition.MAX_AGE, "45", "年龄45周岁及以下").relaxable()).isTrue();
        assertThat(check(Condition.EXPERIENCE, "3", "3年及以上工作经验").relaxable()).isFalse();

        // 单独成句，没有写明对象时适用于全部条件
        String general = "1、5年以上工作经历；\n2、年龄45周岁及以下；\n3、特别优秀者，可适当放宽条件。";
        assertThat(ConditionChecker.check(Condition.MAX_AGE, "45", true, "45周岁及以下", general).relaxable()).isTrue();
        assertThat(ConditionChecker.check(Condition.EXPERIENCE, "5", true, "5年以上", general).relaxable()).isTrue();

        // 写明对象时只适用于该类条件
        String ageOnly = "1、5年以上工作经历；\n2、45周岁及以下。特别优秀者年龄可适当放宽。";
        assertThat(ConditionChecker.check(Condition.MAX_AGE, "45", true, "45周岁及以下", ageOnly).relaxable()).isTrue();
        assertThat(ConditionChecker.check(Condition.EXPERIENCE, "5", true, "5年以上", ageOnly).relaxable()).isFalse();
    }

    private Condition check(String type, String value, String evidence) {
        return ConditionChecker.check(type, value, true, evidence, SOURCE);
    }
}
