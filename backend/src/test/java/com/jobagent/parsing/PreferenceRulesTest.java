package com.jobagent.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;

import com.jobagent.parsing.model.Condition;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * “优先”作用范围的测试。AI 一律标为必须，由代码更正。
 *
 * @author Sean
 * @date 2026/12/31
 */
class PreferenceRulesTest {

    private static final String REQUIRED = "必须";
    private static final String PREFERRED = "优先";
    private static final String AMBIGUOUS = "不明确";

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        // 括号外、顿号前的必须条件
        "本科及以上（硕士优先）|BACHELOR|本科及以上|必须", "本科及以上(硕士优先)|BACHELOR|本科及以上|必须",
        "本科及以上（硕士优先）|BACHELOR|本科及以上（硕士优先）|必须", "本科及以上（硕士优先）|MASTER|硕士优先|优先",
        "本科及以上(硕士优先)|MASTER|本科及以上(硕士优先)|优先", "学历：本科及以上【硕士优先】|BACHELOR|本科|必须",
        "本科及以上学历、硕士优先|BACHELOR|本科及以上学历|必须", "本科及以上学历、硕士优先|MASTER|硕士优先|优先",
        "本科及以上学历、硕士优先|BACHELOR|本科及以上学历、硕士优先|必须",
        "（硕士优先）本科及以上|BACHELOR|本科及以上|必须", "（硕士优先）本科及以上|MASTER|硕士|优先",
        "（本科及以上）硕士优先|BACHELOR|本科及以上|必须", "本科及以上硕士优先|BACHELOR|本科及以上|必须",
        "本科及以上 硕士优先|BACHELOR|本科及以上|必须", "须本科、硕士优先|BACHELOR|本科|必须",
        "本科及以上（硕士优先，有经验者优先）|BACHELOR|本科及以上|必须",
        "本科及以上（硕士优先，有经验者优先）|MASTER|硕士优先|优先",
        "本科及以上（硕士、博士优先）|MASTER|硕士|优先", "本科及以上（硕士、博士优先）|BACHELOR|本科|必须",
        "硕士优先、本科及以上|BACHELOR|本科及以上|必须", "1）本科及以上（硕士优先）|BACHELOR|本科及以上|必须",
        "硕士研究生及以上、博士研究生优先|MASTER|硕士研究生及以上、博士研究生优先|必须",
        // 并列项全部是优先
        "硕士、博士优先|MASTER|硕士|优先", "硕士、博士优先|DOCTOR|博士|优先", "本科、硕士优先|BACHELOR|本科|优先",
        "学历：本科、硕士优先|BACHELOR|本科|优先", "本科或硕士学历优先|BACHELOR|本科|优先",
        "优先（硕士、博士）|MASTER|硕士|优先", "优先(硕士、博士)|DOCTOR|博士|优先", "优先（硕士，博士）|DOCTOR|博士|优先",
        "同等条件下优先考虑硕士|MASTER|硕士|优先", "优先条件：硕士、博士|DOCTOR|博士|优先",
        "本科及以上学历者优先|BACHELOR|本科及以上学历|优先", "硕士（全日制）优先|MASTER|硕士|优先",
        "党员、具有硕士及以上学历及相关专业中级职称优先|MASTER|硕士及以上学历|优先",
        // 可能只修饰后一项，也可能修饰全部
        "本科学历、硕士优先|BACHELOR|本科学历|不明确", "本科及以上学历、有经验者优先|BACHELOR|本科及以上学历|不明确",
        "本科及以上学历有经验者优先|BACHELOR|本科及以上学历|不明确", "硕士优先（本科及以上）|BACHELOR|本科及以上|不明确"})
    void education(String text, String value, String evidence, String expected) {
        assertThat(judge(Condition.EDUCATION, value, evidence, text)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "majors|计算机|计算机、软件工程专业优先|优先", "majors|软件工程|计算机、软件工程专业优先|优先",
        "majors|软件工程|计算机（软件工程）专业优先|优先", "majors|法学|相关专业优先（法学、会计学）|优先",
        "majors|法学|法学专业、会计学专业优先|优先", "majors|会计学|具有会计学专业、成本测算、预算等工作经验者优先|优先",
        "majors|会计学|会计学专业（硕士优先）|必须",
        "majors|会计学|会计学专业、硕士优先|不明确", "experience|3|3年以上经验（5年以上优先）|必须",
        "experience|5|3年以上经验（5年以上优先）|优先", "experience|3|3年以上相关行业工作经验者优先|优先",
        "experience|3|3年以上经验、硕士优先|必须", "experience|3|3年以上经验、硕士学历者优先|不明确",
        "maxAge|35|35岁以下、硕士优先|必须", "maxAge|35|35岁以下优先|优先",
        "certificate|会计证书|会计证书（硕士优先）|必须", "certificate|高级职称|高级职称、博士优先|优先",
        "certificate|CPA|持有CPA、CFA证书者优先|优先", "certificate|CPA|持有CPA（硕士优先）|必须",
        "politicalStatus|中共党员|中共党员、具有项目经验者优先|优先"})
    void otherTypes(String type, String value, String text, String expected) {
        String evidence = type.equals(Condition.EXPERIENCE) ? value + "年以上"
                : type.equals(Condition.MAX_AGE) ? value + "岁以下" : value;
        assertThat(judge(type, value, evidence, text)).isEqualTo(expected);
    }

    @Test
    void requiredConditionIsNotAcceptedAsPreferred() {
        // AI 标为优先，但原文没有这样写
        for (String text : List.of("本科及以上", "本科及以上（硕士优先）", "本科及以上，硕士优先")) {
            assertThat(ConditionChecker.check(Condition.EDUCATION, "BACHELOR", false, "本科及以上", text))
                    .as(text).isNull();
        }
        for (String text : List.of("加分项：\n硕士", "优先条件\n1.英语流利\n2.硕士", "硕士者佳", "硕士优先")) {
            assertThat(ConditionChecker.check(Condition.EDUCATION, "MASTER", false, "硕士", text).required())
                    .as(text).isFalse();
        }
        assertThat(ConditionChecker.check(Condition.EDUCATION, "MASTER", false, "硕士", "加分项：\n英语\n要求：\n硕士"))
                .isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"本科及以上（硕士优先）", "本科及以上学历、硕士优先", "本科及以上，硕士优先", "本科及以上。\n硕士优先"})
    void reportsMissedMinimumNextToPreference(String text) {
        Condition master = new Condition(Condition.EDUCATION, "MASTER", false, false, "硕士优先");
        Condition bachelor = new Condition(Condition.EDUCATION, "BACHELOR", true, false, "本科及以上");
        assertThat(RequirementGaps.missing(text, List.of())).hasSize(1);
        assertThat(RequirementGaps.missing(text, List.of(master))).hasSize(1);
        assertThat(RequirementGaps.missing(text, List.of(bachelor, master))).isEmpty();
        // 优先条件漏拆仍然不算问题
        assertThat(RequirementGaps.missing(text, List.of(bachelor))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"硕士、博士优先", "优先（硕士、博士）", "法学、会计学等相关专业优先", "3年以上工作经验者优先"})
    void preferencesAreNotReportedAsMissed(String text) {
        assertThat(RequirementGaps.missing(text, List.of())).isEmpty();
    }

    @Test
    void longTextIsCheckedQuickly() {
        for (String part : List.of("3年经验者优先", "硕士、", "本科(", "硕士优先、本科", "- ")) {
            String text = part.repeat(20_000 / part.length());
            assertTimeout(Duration.ofSeconds(3), () -> RequirementGaps.missing(text, List.of()), part);
        }
    }

    private static String judge(String type, String value, String evidence, String text) {
        Condition condition = ConditionChecker.check(type, value, true, evidence, text);
        if (condition == null) {
            return ConditionChecker.isAmbiguous(type, value, true, evidence, text) ? AMBIGUOUS : "未通过核对";
        }
        return condition.required() ? REQUIRED : PREFERRED;
    }
}
