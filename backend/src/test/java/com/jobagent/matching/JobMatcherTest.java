package com.jobagent.matching;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.analysis.model.ConditionType;
import com.jobagent.analysis.model.ConditionVO;
import com.jobagent.analysis.model.JobVO;
import com.jobagent.matching.model.CheckResult;
import com.jobagent.matching.model.CheckVO;
import com.jobagent.matching.model.EducationLevel;
import com.jobagent.matching.model.JobMatchVO;
import com.jobagent.matching.model.MissingInfo;
import com.jobagent.matching.model.ProfileDTO;
import com.jobagent.matching.model.Verdict;
import com.jobagent.matching.model.WorkRights;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * 接口约定中每条判断规则的测试。
 *
 * @author Sean
 * @date 2026/12/28
 */
class JobMatcherTest {

    private static final ProfileDTO PROFILE =
            new ProfileDTO(EducationLevel.BACHELOR, "Computer Science", 2027, WorkRights.CITIZEN, null, null);
    private static final ProfileDTO EMPTY = new ProfileDTO(null, null, null, null, null, null);
    private static final ConditionVO BACHELOR = required(ConditionType.EDUCATION, "BACHELOR");

    @Test
    void eligibleOnlyWhenEveryStatedRequirementIsMet() {
        JobMatchVO match = JobMatcher.match(job(true, BACHELOR,
                required(ConditionType.MAJOR, "Computer Science"), required(ConditionType.GRADUATION_YEAR, "2027"),
                required(ConditionType.WORK_RIGHTS, "CITIZEN")), PROFILE);
        assertThat(match.jobId()).isEqualTo("7");
        assertThat(match.verdict()).isEqualTo(Verdict.ELIGIBLE);
        assertThat(match.checks()).extracting(CheckVO::type).containsExactly(ConditionType.EDUCATION,
                ConditionType.MAJOR, ConditionType.GRADUATION_YEAR, ConditionType.WORK_RIGHTS);
        assertThat(match.checks()).allSatisfy(check -> {
            assertThat(check.result()).isEqualTo(CheckResult.MET);
            assertThat(check.missingInfo()).isNull();
            assertThat(check.reason()).isNotBlank();
            assertThat(check.evidence()).hasSize(1);
        });
    }

    @Test
    void rule1NotStatedDoesNotAffectVerdict() {
        JobMatchVO match = JobMatcher.match(job(true, BACHELOR), PROFILE);
        assertThat(match.verdict()).isEqualTo(Verdict.ELIGIBLE);
        assertThat(match.checks()).extracting(CheckVO::result).containsExactly(CheckResult.MET,
                CheckResult.NOT_STATED, CheckResult.NOT_STATED, CheckResult.NOT_STATED);
        assertThat(match.checks().get(1).evidence()).isEmpty();
    }

    @Test
    void nothingStatedIsUnclear() {
        assertThat(JobMatcher.match(job(true), PROFILE).verdict()).isEqualTo(Verdict.UNCLEAR);
        assertThat(JobMatcher.match(job(true), EMPTY).verdict()).isEqualTo(Verdict.UNCLEAR);
    }

    @Test
    void rule2PreferencesNeverExclude() {
        ConditionVO master = condition(ConditionType.EDUCATION, "MASTER", false, false);
        JobMatchVO onlyPreferred = JobMatcher.match(job(true, master), PROFILE);
        assertThat(onlyPreferred.verdict()).isEqualTo(Verdict.UNCLEAR);
        CheckVO check = onlyPreferred.checks().get(0);
        assertThat(check.result()).isEqualTo(CheckResult.NOT_STATED);
        assertThat(check.reason()).contains("preference");
        assertThat(check.evidence()).containsExactly("MASTER 原文");

        // 本科必须、硕士优先
        assertThat(JobMatcher.match(job(true, BACHELOR, master), PROFILE).verdict()).isEqualTo(Verdict.ELIGIBLE);
        // 其他类型只有优先条件时不返回
        assertThat(JobMatcher.match(job(true, BACHELOR,
                condition(ConditionType.CERTIFICATE, "CPA", false, false)), PROFILE).checks()).hasSize(4);
    }

    @Test
    void rule3MissingProfileIsUnclear() {
        JobVO job = job(true, BACHELOR, required(ConditionType.MAJOR, "Law"),
                required(ConditionType.GRADUATION_YEAR, "2027"), required(ConditionType.WORK_RIGHTS, "CITIZEN"));
        JobMatchVO match = JobMatcher.match(job, EMPTY);
        assertThat(match.verdict()).isEqualTo(Verdict.UNCLEAR);
        assertThat(match.checks()).allSatisfy(check -> assertUnclear(check, MissingInfo.PROFILE));
        assertThat(match.summary())
                .isEqualTo("Your education, major, graduation year and work rights are missing.");

        assertThat(JobMatcher.match(job(true, required(ConditionType.WORK_RIGHTS, "CITIZEN")), EMPTY).summary())
                .isEqualTo("Your work rights are missing.");
        // 只填了空格等于没填
        assertUnclear(JobMatcher.match(job, new ProfileDTO(null, "  ", null, null, null, null)).checks().get(1),
                MissingInfo.PROFILE);
    }

    @Test
    void rule4AnyMajorOrYearIsEnough() {
        assertThat(result(1, required(ConditionType.MAJOR, "Law"), required(ConditionType.MAJOR, "Computer Science")))
                .isEqualTo(CheckResult.MET);
        assertThat(result(2, required(ConditionType.GRADUATION_YEAR, "2026"),
                required(ConditionType.GRADUATION_YEAR, "2027"))).isEqualTo(CheckResult.MET);
        assertThat(result(2, required(ConditionType.GRADUATION_YEAR, "2025"),
                required(ConditionType.GRADUATION_YEAR, "2026"))).isEqualTo(CheckResult.NOT_MET);
        // 只满足优先的专业不算满足
        assertThat(result(1, required(ConditionType.MAJOR, "Law"),
                condition(ConditionType.MAJOR, "Computer Science", false, false))).isEqualTo(CheckResult.UNCLEAR);
    }

    @Test
    void rule4DifferentValuesOfOtherTypesAreUnclear() {
        JobMatchVO education = JobMatcher.match(job(true, BACHELOR, required(ConditionType.EDUCATION, "ASSOCIATE")),
                new ProfileDTO(EducationLevel.DOCTOR, null, null, null, null, null));
        assertUnclear(education.checks().get(0), MissingInfo.POSTING);
        assertThat(education.checks().get(0).evidence()).hasSize(2);
        assertThat(education.verdict()).isEqualTo(Verdict.UNCLEAR);

        assertUnclear(JobMatcher.match(job(true, required(ConditionType.WORK_RIGHTS, "CITIZEN"),
                required(ConditionType.WORK_RIGHTS, "NO_SPONSORSHIP")), PROFILE).checks().get(3), MissingInfo.POSTING);
        // 相同的值重复出现不算多个
        assertThat(result(0, BACHELOR, BACHELOR)).isEqualTo(CheckResult.MET);
    }

    @ParameterizedTest
    @CsvSource({"computer science,MET", "ＣＯＭＰＵＴＥＲ　Science,MET", "'  Computer   Science ',MET",
        "Computer Sciences,UNCLEAR", "ComputerScience,UNCLEAR", "Law,UNCLEAR"})
    void rule5MajorNames(String major, CheckResult expected) {
        JobMatchVO match = JobMatcher.match(job(true, required(ConditionType.MAJOR, "Computer Science")),
                new ProfileDTO(null, major, null, null, null, null));
        assertThat(match.checks().get(1).result()).isEqualTo(expected);
        assertThat(match.verdict()).isEqualTo(expected == CheckResult.MET ? Verdict.ELIGIBLE : Verdict.UNCLEAR);
    }

    @Test
    void rule6RelaxableIsUnclearInsteadOfNotMet() {
        CheckVO check = JobMatcher.match(job(true, condition(ConditionType.EDUCATION, "MASTER", true, true)), PROFILE)
                .checks().get(0);
        assertUnclear(check, MissingInfo.POSTING);
        assertThat(result(0, condition(ConditionType.EDUCATION, "BACHELOR", true, true))).isEqualTo(CheckResult.MET);
        assertThat(result(0, required(ConditionType.EDUCATION, "MASTER"))).isEqualTo(CheckResult.NOT_MET);
    }

    @ParameterizedTest
    @EnumSource(value = ConditionType.class, names = {"CERTIFICATE", "POLITICAL_STATUS"})
    void rule7TypesWeDoNotAskAbout(ConditionType type) {
        JobMatchVO match = JobMatcher.match(job(true, BACHELOR, required(type, "1"), required(type, "2")), PROFILE);
        assertThat(match.verdict()).isEqualTo(Verdict.UNCLEAR);
        assertThat(match.checks()).hasSize(5);
        assertThat(match.checks().get(4).type()).isEqualTo(type);
        assertUnclear(match.checks().get(4), MissingInfo.NOT_ASKED);
    }

    @ParameterizedTest
    @CsvSource({"34,MET", "35,UNCLEAR", "36,NOT_MET", "14,MET", "100,NOT_MET"})
    void rule8Age(int age, CheckResult expected) {
        JobMatchVO match = JobMatcher.match(job(true, BACHELOR, required(ConditionType.MAX_AGE, "35")),
                profile(age, null));
        assertCheck(match, ConditionType.MAX_AGE, expected);
        if (expected == CheckResult.UNCLEAR) {
            assertUnclear(match.checks().get(4), MissingInfo.POSTING);
            assertThat(match.checks().get(4).reason()).contains("exactly at the limit");
            assertThat(match.summary()).isEqualTo("We can't confirm the requirement for age.");
        }
    }

    @ParameterizedTest
    @CsvSource({
        "18,17,UNCLEAR", "18,18,MET", "18,24,MET", "18,35,UNCLEAR", "18,36,NOT_MET",
        // 读不出数字时不能判为满足
        "0,17,UNCLEAR", "0,24,UNCLEAR", "0,35,UNCLEAR", "0,36,NOT_MET",
        // 比上限还大的数字不是这个岗位的下限
        "60,24,MET"})
    void rule8MinimumAge(int minimum, int age, CheckResult expected) {
        JobMatchVO match = JobMatcher.match(jobWithMinAge(minimum), profile(age, null));
        assertCheck(match, ConditionType.MAX_AGE, expected);
        if (expected == CheckResult.UNCLEAR) {
            assertUnclear(match.checks().get(4), MissingInfo.POSTING);
            assertThat(match.checks().get(4).reason().contains("below the minimum age")).isEqualTo(age < 35);
        }
        assertUnclear(JobMatcher.match(jobWithMinAge(minimum), PROFILE).checks().get(4), MissingInfo.PROFILE);
    }

    private static JobVO jobWithMinAge(int minimum) {
        return new JobVO("7", "工程师", "虚构公司", null, "岗位", 2, "原文", true,
                List.of(BACHELOR, required(ConditionType.MAX_AGE, "35")), List.of(minimum));
    }

    @ParameterizedTest
    @CsvSource({"3,2,NOT_MET", "3,3,MET", "3,4,MET", "3,0,NOT_MET", "1,0,NOT_MET", "0,0,MET", "3,60,MET"})
    void rule8Experience(String minimum, int years, CheckResult expected) {
        JobMatchVO match = JobMatcher.match(job(true, BACHELOR, required(ConditionType.EXPERIENCE, minimum)),
                profile(null, years));
        assertCheck(match, ConditionType.EXPERIENCE, expected);
        assertThat(match.checks().get(4).reason().contains("relevant to this job"))
                .isEqualTo(expected == CheckResult.MET);
    }

    @ParameterizedTest
    @EnumSource(value = ConditionType.class, names = {"EXPERIENCE", "MAX_AGE"})
    void rule8UncertainNumbersAreNeverEligible(ConditionType type) {
        // 没有填写
        JobMatchVO missing = JobMatcher.match(job(true, BACHELOR, required(type, "30")), PROFILE);
        assertCheck(missing, type, CheckResult.UNCLEAR);
        assertUnclear(missing.checks().get(4), MissingInfo.PROFILE);
        assertThat(missing.summary()).isEqualTo(
                type == ConditionType.MAX_AGE ? "Your age is missing." : "Your work experience is missing.");

        // 多个不同的值；相同的值不算多个
        ProfileDTO meetsAll = type == ConditionType.MAX_AGE ? profile(20, null) : profile(null, 60);
        JobMatchVO several = JobMatcher.match(job(true, BACHELOR, required(type, "30"), required(type, "40")),
                meetsAll);
        assertCheck(several, type, CheckResult.UNCLEAR);
        assertUnclear(several.checks().get(4), MissingInfo.POSTING);
        assertThat(several.checks().get(4).evidence()).hasSize(2);
        assertCheck(JobMatcher.match(job(true, BACHELOR, required(type, "30"), required(type, "30")), meetsAll),
                type, CheckResult.MET);

        // 不是数字，填没填都一样
        for (String value : List.of("", "三", "３０", "-1", "2.5", "30+", "99999999999")) {
            for (ProfileDTO profile : List.of(meetsAll, PROFILE)) {
                JobMatchVO invalid = JobMatcher.match(job(true, BACHELOR, required(type, value)), profile);
                assertCheck(invalid, type, CheckResult.UNCLEAR);
                assertUnclear(invalid.checks().get(4), MissingInfo.POSTING);
            }
        }

        // 不满足但可以放宽
        ProfileDTO fails = type == ConditionType.MAX_AGE ? profile(31, null) : profile(null, 29);
        JobMatchVO relaxed = JobMatcher.match(job(true, BACHELOR, condition(type, "30", true, true)), fails);
        assertCheck(relaxed, type, CheckResult.UNCLEAR);
        assertUnclear(relaxed.checks().get(4), MissingInfo.POSTING);
        assertThat(relaxed.checks().get(4).reason()).contains("relaxed");

        // 只有优先条件时不增加检查项，也不淘汰
        JobMatchVO preferred = JobMatcher.match(job(true, BACHELOR, condition(type, "30", false, false)), fails);
        assertThat(preferred.checks()).hasSize(4);
        assertThat(preferred.verdict()).isEqualTo(Verdict.ELIGIBLE);
    }

    @Test
    void rule8VerdictAndSummary() {
        ConditionVO age = required(ConditionType.MAX_AGE, "35");
        ConditionVO experience = required(ConditionType.EXPERIENCE, "3");
        assertThat(JobMatcher.match(job(true, BACHELOR, age, experience), profile(36, 2)).summary())
                .isEqualTo("You don't meet the requirement for work experience and age.");
        // 四项都没有写时，只满足年龄也不能判为符合
        JobMatchVO onlyAge = JobMatcher.match(job(true, age), profile(20, null));
        assertThat(onlyAge.verdict()).isEqualTo(Verdict.UNCLEAR);
        assertThat(onlyAge.summary()).contains("doesn't state a requirement for education");
        // 没有拆全的岗位不能判为符合，证书仍需用户自己核对
        assertThat(JobMatcher.match(job(false, BACHELOR, age, experience), profile(20, 5)).verdict())
                .isEqualTo(Verdict.UNCLEAR);
        assertThat(JobMatcher.match(job(true, BACHELOR, age, required(ConditionType.CERTIFICATE, "CPA")),
                profile(20, null)).summary()).isEqualTo("Please check these yourself: certificate.");
    }

    @ParameterizedTest
    @CsvSource({
        "CITIZEN,CITIZEN,MET", "CITIZEN,PERMANENT_RESIDENT,NOT_MET", "CITIZEN,FULL_WORK_RIGHTS,NOT_MET",
        "CITIZEN,LIMITED_WORK_RIGHTS,NOT_MET", "CITIZEN,NEEDS_SPONSORSHIP,NOT_MET",
        "CITIZEN_OR_PR,CITIZEN,MET", "CITIZEN_OR_PR,PERMANENT_RESIDENT,MET",
        "CITIZEN_OR_PR,FULL_WORK_RIGHTS,NOT_MET", "CITIZEN_OR_PR,LIMITED_WORK_RIGHTS,NOT_MET",
        "CITIZEN_OR_PR,NEEDS_SPONSORSHIP,NOT_MET",
        "NO_SPONSORSHIP,CITIZEN,MET", "NO_SPONSORSHIP,PERMANENT_RESIDENT,MET", "NO_SPONSORSHIP,FULL_WORK_RIGHTS,MET",
        "NO_SPONSORSHIP,LIMITED_WORK_RIGHTS,UNCLEAR", "NO_SPONSORSHIP,NEEDS_SPONSORSHIP,NOT_MET"})
    void rule9WorkRights(String requirement, WorkRights own, CheckResult expected) {
        JobMatchVO match = JobMatcher.match(job(true, required(ConditionType.WORK_RIGHTS, requirement)),
                new ProfileDTO(null, null, null, own, null, null));
        assertThat(match.checks().get(3).result()).isEqualTo(expected);
        assertThat(match.verdict()).isEqualTo(switch (expected) {
            case MET -> Verdict.ELIGIBLE;
            case NOT_MET -> Verdict.NOT_ELIGIBLE;
            default -> Verdict.UNCLEAR;
        });
    }

    @Test
    void verdictPriority() {
        JobVO incomplete = job(false, BACHELOR);
        assertThat(JobMatcher.match(incomplete, PROFILE).verdict()).isEqualTo(Verdict.UNCLEAR);
        assertThat(JobMatcher.match(incomplete, PROFILE).summary()).contains("could not be read");
        // 明确不满足优先于不确定和没有拆全
        ProfileDTO associate = new ProfileDTO(EducationLevel.ASSOCIATE, null, null, null, null, null);
        assertThat(JobMatcher.match(job(false, BACHELOR, required(ConditionType.MAJOR, "Law")), associate).verdict())
                .isEqualTo(Verdict.NOT_ELIGIBLE);
    }

    /** 每个学历组合都按层次比较。 */
    @ParameterizedTest
    @EnumSource(EducationLevel.class)
    void comparesEducationLevels(EducationLevel own) {
        for (EducationLevel minimum : EducationLevel.values()) {
            CheckResult result = JobMatcher.match(job(true, required(ConditionType.EDUCATION, minimum.name())),
                    new ProfileDTO(own, null, null, null, null, null)).checks().get(0).result();
            assertThat(result).isEqualTo(own.ordinal() >= minimum.ordinal() ? CheckResult.MET : CheckResult.NOT_MET);
        }
    }

    private static ProfileDTO profile(Integer age, Integer experienceYears) {
        return new ProfileDTO(EducationLevel.BACHELOR, "Computer Science", 2027, WorkRights.CITIZEN, age,
                experienceYears);
    }

    /** 第五项的结论，以及其余条件都满足时的总结论。 */
    private static void assertCheck(JobMatchVO match, ConditionType type, CheckResult expected) {
        assertThat(match.checks()).hasSize(5);
        assertThat(match.checks().get(4).type()).isEqualTo(type);
        assertThat(match.checks().get(4).result()).isEqualTo(expected);
        assertThat(match.verdict()).isEqualTo(switch (expected) {
            case MET -> Verdict.ELIGIBLE;
            case NOT_MET -> Verdict.NOT_ELIGIBLE;
            default -> Verdict.UNCLEAR;
        });
    }

    private static void assertUnclear(CheckVO check, MissingInfo missingInfo) {
        assertThat(check.result()).isEqualTo(CheckResult.UNCLEAR);
        assertThat(check.missingInfo()).isEqualTo(missingInfo);
        assertThat(check.reason()).isNotBlank();
        assertThat(check.evidence()).isNotEmpty();
    }

    private static CheckResult result(int index, ConditionVO... conditions) {
        return JobMatcher.match(job(true, conditions), PROFILE).checks().get(index).result();
    }

    private static JobVO job(boolean complete, ConditionVO... conditions) {
        return new JobVO("7", "工程师", "虚构公司", null, "岗位", 2, "原文", complete, List.of(conditions),
                List.of());
    }

    private static ConditionVO required(ConditionType type, String value) {
        return condition(type, value, true, false);
    }

    private static ConditionVO condition(ConditionType type, String value, boolean required, boolean relaxable) {
        return new ConditionVO(type, value, required, relaxable, value + " 原文");
    }
}
