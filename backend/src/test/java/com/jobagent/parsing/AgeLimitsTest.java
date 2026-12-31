package com.jobagent.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.parsing.model.ExtractionResult.JobRow;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 年龄下限识别测试。
 *
 * @author Sean
 * @date 2026/12/31
 */
class AgeLimitsTest {

    @ParameterizedTest
    @ValueSource(strings = {
        // 和上限写在一起
        "18-35岁", "18－35周岁", "18～35 周岁", "18—35岁", "18 至 35 周岁", "18岁到35岁", "18周岁（含）-35周岁（含）",
        "年龄：18-35", "年龄要求在18至35之间", "18周岁以上35周岁以下", "年龄18以上、35以下", "十八至三十五周岁",
        "１８-３５岁", "要求年龄在18-35周岁的公民", "年龄18-35岁，党员优先",
        "aged 18 to 35", "Aged between 18 and 35", "between 18 and 35 years old", "between the ages of 18 and 35",
        "18-35 years old", "18 to 35 years of age", "Age: 18–35", "ages 18-35", "18-35 year olds",
        // 单独写
        "年满18周岁，年龄不超过35周岁", "年满 18 周岁 有经验者优先，年龄不超过35周岁", "年满十八周岁", "须满18岁", "18周岁以上",
        "18周岁（含）以上", "18岁及以上", "年龄不低于18周岁", "不得小于18岁", "年龄不能低于18", "至少18岁", "年龄≥18岁", "年龄>=18",
        "最低年龄18岁", "最低年龄为18周岁", "年龄下限：18", "超过18周岁", "未满18周岁勿投", "未满18周岁者，请勿报名",
        "at least 18 years old", "At least 18 years of age", "Must be over 18", "must be over 18 to apply",
        "Must be 18 or older", "18 years or older", "18 years and over", "18 years of age or older", "aged 18 and over",
        "Must be 18+", "18+ years old", "over the age of 18", "minimum age is 18", "Minimum age: 18",
        "Must be older than 18 years of age", "must not be under 18", "mustn't be younger than 18", "No one under 18",
        "Applicants under 18 will not be considered", "at least eighteen (18) years old",
        "Must be at least 18 years old and not currently enrolled", "at least 18 years old, under 35 years old"})
    void readsMinimum(String text) {
        assertThat(AgeLimits.minimums(text)).containsExactly(18);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "35周岁以下", "年龄35周岁及以下", "年龄不超过35周岁", "年龄不得超过35岁", "不大于35岁", "未满35周岁", "年龄不满35周岁", "年龄：35",
        "35岁以上勿投", "35周岁以上不予考虑", "年龄35周岁以下（1991年1月1日以后出生）", "under 35 years old", "35 years or younger",
        "must not be over 35", "must not be older than 35", "Applicants over 35 years old will not be considered",
        "no older than 35", "cannot be 35 or older",
        "mustn't be over 35 years old", "age limit 35", "up to 35 years old",
        // 年份、年限和其他数字
        "2025-2027届", "2025年以上", "3年以上工作经验", "10-15年经验", "18个月以上", "满18个月", "招聘18-35人", "年龄不限，10年以上经验",
        "at least 18 years of experience", "10+ years of experience", "10-15 years of experience", "at least 18 months",
        "15 years and above of experience", "must be over 80%", "IELTS 65 or above", "over 20 employees",
        "must be at least 20 hours per week",
        // 其他人的年龄、优先条件、只对部分人的要求
        "负责3-6岁幼儿教学", "服务60岁以上老人", "18-35岁优先", "18-35 years old preferred",
        "其中年龄在40-45周岁的，工作年限需满8年", "年龄35-40周岁的，工作年限需满5年", "本科及以上学历"})
    void ignoresOtherNumbers(String text) {
        assertThat(AgeLimits.minimums(text)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"达到法定工作年龄，35周岁以下", "符合最低年龄要求", "最低就业年龄见附件", "Must meet the minimum age requirement",
        "Must be of legal working age"})
    void reportsUnreadableMinimum(String text) {
        assertThat(AgeLimits.minimums(text)).containsExactly(AgeLimits.UNKNOWN);
    }

    @Test
    void collectsEveryTextOfTheJob() {
        JobRow job = new JobRow("岗位", 2, Map.of("title", "会计"), null, null, null, Map.of("F", "须年满20周岁"),
                List.of(), List.of(), Set.of(18));
        assertThat(AgeLimits.minimums(job, "年龄：22-35\n")).containsExactly(18, 20, 22);
    }
}
