package com.jobagent.matching;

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
import com.jobagent.parsing.AgeLimits;
import com.jobagent.parsing.model.Condition;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * 按接口约定的规则判断一个岗位。拿不准时一律返回 UNCLEAR，不会因此判为 ELIGIBLE。
 *
 * @author Sean
 * @date 2026/12/28
 */
public final class JobMatcher {

    /** 固定返回的四项及其名称 */
    private static final Map<ConditionType, String> PROFILE_LABELS = new LinkedHashMap<>();

    /** 只在岗位有必须条件时返回的类型及其名称 */
    private static final Map<ConditionType, String> OTHER_LABELS = new LinkedHashMap<>();

    /** 本工具不收集的类型 */
    private static final Set<ConditionType> NOT_ASKED =
            Set.of(ConditionType.CERTIFICATE, ConditionType.POLITICAL_STATUS);

    /** 值必须是数字的类型 */
    private static final Set<ConditionType> NUMERIC = Set.of(ConditionType.EXPERIENCE, ConditionType.MAX_AGE);
    private static final Pattern NUMBER = Pattern.compile("[0-9]{1,4}");

    static {
        PROFILE_LABELS.put(ConditionType.EDUCATION, "education");
        PROFILE_LABELS.put(ConditionType.MAJOR, "major");
        PROFILE_LABELS.put(ConditionType.GRADUATION_YEAR, "graduation year");
        PROFILE_LABELS.put(ConditionType.WORK_RIGHTS, "work rights");
        OTHER_LABELS.put(ConditionType.EXPERIENCE, "work experience");
        OTHER_LABELS.put(ConditionType.MAX_AGE, "age");
        OTHER_LABELS.put(ConditionType.CERTIFICATE, "certificate");
        OTHER_LABELS.put(ConditionType.POLITICAL_STATUS, "political status");
    }

    private JobMatcher() {
    }

    public static JobMatchVO match(JobVO job, ProfileDTO profile) {
        List<CheckVO> checks = new ArrayList<>();
        PROFILE_LABELS.keySet().forEach(type -> checks.add(check(type, job, profile)));
        OTHER_LABELS.forEach((type, label) -> {
            List<ConditionVO> required = required(type, job);
            if (required.isEmpty()) {
                return;
            }
            checks.add(NOT_ASKED.contains(type)
                    ? unclear(type, "We don't ask about this. Please check the " + label
                            + " requirement yourself.", MissingInfo.NOT_ASKED, required)
                    : check(type, job, profile));
        });

        boolean complete = Boolean.TRUE.equals(job.complete());
        Verdict verdict = verdict(checks, complete);
        return new JobMatchVO(job.id(), verdict, summary(verdict, checks, complete), List.copyOf(checks));
    }

    private static CheckVO check(ConditionType type, JobVO job, ProfileDTO profile) {
        String label = label(type);
        List<ConditionVO> required = required(type, job);
        if (required.isEmpty()) {
            List<ConditionVO> preferred = job.conditions().stream().filter(c -> c.type() == type).toList();
            return new CheckVO(type, CheckResult.NOT_STATED, preferred.isEmpty()
                    ? "The posting doesn't state a requirement for " + label + "."
                    : "The posting only states a preference for " + label + ", not a requirement.",
                    null, evidence(preferred));
        }

        // 专业和毕业年份满足一个即可；其他类型的多个值可能是不同情况的要求，不自行取舍
        boolean anyOf = type == ConditionType.MAJOR || type == ConditionType.GRADUATION_YEAR;
        if (!anyOf && required.stream().map(ConditionVO::value).distinct().count() > 1) {
            return unclear(type, "The posting states more than one requirement for " + label
                    + ". Please check which one applies to you.", MissingInfo.POSTING, required);
        }
        if (NUMERIC.contains(type) && required.stream().anyMatch(c -> !NUMBER.matcher(c.value()).matches())) {
            return unclear(type, "The posting doesn't give a clear number for " + label
                    + ". Please check this requirement yourself.", MissingInfo.POSTING, required);
        }
        List<CheckResult> results = required.stream().map(condition -> compare(condition, profile)).toList();
        if (results.contains(null)) {
            return unclear(type, "Add your " + label + " to check this requirement.", MissingInfo.PROFILE, required);
        }
        if (type == ConditionType.MAX_AGE && results.contains(CheckResult.MET)
                && mayBeTooYoung(job, required, profile)) {
            return unclear(type, "You may be below the minimum age in this posting. Please check it yourself.",
                    MissingInfo.POSTING, required);
        }
        if (results.contains(CheckResult.MET)) {
            return new CheckVO(type, CheckResult.MET, "Your " + label
                    + (type == ConditionType.WORK_RIGHTS ? " meet" : " meets") + " this requirement."
                    + (type == ConditionType.EXPERIENCE ? " Please check that it is relevant to this job." : ""),
                    null, evidence(required));
        }
        if (results.contains(CheckResult.UNCLEAR)) {
            return unclear(type, unclearReason(type), MissingInfo.POSTING, required);
        }
        String doesNotMeet = (type == ConditionType.WORK_RIGHTS ? " don't" : " doesn't") + " meet this requirement";
        if (required.stream().anyMatch(ConditionVO::relaxable)) {
            return unclear(type, "Your " + label + doesNotMeet + ", but the posting says it may be"
                    + " relaxed.", MissingInfo.POSTING, required);
        }
        return new CheckVO(type, CheckResult.NOT_MET, "Your " + label + doesNotMeet + ".", null,
                evidence(required));
    }

    /** 是否可能低于年龄下限。不小于上限的数字说的是其他人，例如“服务 60 岁以上老人”，不算下限。 */
    private static boolean mayBeTooYoung(JobVO job, List<ConditionVO> required, ProfileDTO profile) {
        int limit = Integer.parseInt(required.getFirst().value());
        return job.minAges().stream().anyMatch(age -> age == AgeLimits.UNKNOWN
                || age < limit && profile.age() < age);
    }

    /** 比较一个条件；用户没有填写时返回 null。 */
    private static CheckResult compare(ConditionVO condition, ProfileDTO profile) {
        String value = condition.value();
        return switch (condition.type()) {
            case EDUCATION -> profile.education() == null ? null
                    : met(profile.education().compareTo(EducationLevel.valueOf(value)) >= 0);
            case MAJOR -> profile.major() == null || profile.major().isBlank() ? null
                    // 名称不同不代表专业不相关，不能判为不满足
                    : normalize(profile.major()).equals(normalize(value)) ? CheckResult.MET : CheckResult.UNCLEAR;
            case GRADUATION_YEAR -> profile.graduationYear() == null ? null
                    : met(profile.graduationYear().toString().equals(value));
            case WORK_RIGHTS -> profile.workRights() == null ? null : compareWorkRights(value, profile.workRights());
            // 是否含上限当岁、按哪天计算，各招聘方不同
            case MAX_AGE -> profile.age() == null ? null
                    : profile.age() == Integer.parseInt(value) ? CheckResult.UNCLEAR
                    : met(profile.age() < Integer.parseInt(value));
            case EXPERIENCE -> profile.experienceYears() == null ? null
                    : met(profile.experienceYears() >= Integer.parseInt(value));
            default -> CheckResult.UNCLEAR;
        };
    }

    private static CheckResult compareWorkRights(String required, WorkRights own) {
        return switch (required) {
            case Condition.CITIZEN -> met(own == WorkRights.CITIZEN);
            case Condition.CITIZEN_OR_PR -> met(own == WorkRights.CITIZEN || own == WorkRights.PERMANENT_RESIDENT);
            case Condition.NO_SPONSORSHIP -> own == WorkRights.LIMITED_WORK_RIGHTS ? CheckResult.UNCLEAR
                    : met(own != WorkRights.NEEDS_SPONSORSHIP);
            default -> CheckResult.UNCLEAR;
        };
    }

    private static CheckResult met(boolean met) {
        return met ? CheckResult.MET : CheckResult.NOT_MET;
    }

    private static Verdict verdict(List<CheckVO> checks, boolean complete) {
        if (has(checks, CheckResult.NOT_MET)) {
            return Verdict.NOT_ELIGIBLE;
        }
        boolean nothingStated = checks.stream().filter(check -> PROFILE_LABELS.containsKey(check.type()))
                .allMatch(check -> check.result() == CheckResult.NOT_STATED);
        return has(checks, CheckResult.UNCLEAR) || !complete || nothingStated ? Verdict.UNCLEAR : Verdict.ELIGIBLE;
    }

    private static String summary(Verdict verdict, List<CheckVO> checks, boolean complete) {
        if (verdict == Verdict.ELIGIBLE) {
            return "You meet every requirement we could check.";
        }
        if (verdict == Verdict.NOT_ELIGIBLE) {
            return "You don't meet the requirement for "
                    + labels(checks, check -> check.result() == CheckResult.NOT_MET) + ".";
        }
        List<String> sentences = new ArrayList<>();
        String missing = labels(checks, check -> check.missingInfo() == MissingInfo.PROFILE);
        if (!missing.isEmpty()) {
            sentences.add("Your " + missing + (missing.contains(" and ") || missing.endsWith("rights")
                    ? " are missing." : " is missing."));
        }
        String posting = labels(checks, check -> check.missingInfo() == MissingInfo.POSTING);
        if (!posting.isEmpty()) {
            sentences.add("We can't confirm the requirement for " + posting + ".");
        }
        String notAsked = labels(checks, check -> check.missingInfo() == MissingInfo.NOT_ASKED);
        if (!notAsked.isEmpty()) {
            sentences.add("Please check these yourself: " + notAsked + ".");
        }
        if (!complete) {
            sentences.add("Some requirements in this posting could not be read.");
        }
        return sentences.isEmpty() ? "The posting doesn't state a requirement for education, major,"
                + " graduation year or work rights."
                : String.join(" ", sentences);
    }

    private static String labels(List<CheckVO> checks, Predicate<CheckVO> filter) {
        List<String> labels = checks.stream().filter(filter).map(check -> label(check.type())).toList();
        if (labels.size() <= 1) {
            return String.join("", labels);
        }
        return String.join(", ", labels.subList(0, labels.size() - 1)) + " and " + labels.getLast();
    }

    private static String label(ConditionType type) {
        return PROFILE_LABELS.getOrDefault(type, OTHER_LABELS.get(type));
    }

    private static String unclearReason(ConditionType type) {
        return switch (type) {
            case WORK_RIGHTS -> "Your work rights are limited. Please check whether this job fits those limits.";
            case MAX_AGE -> "Your age is exactly at the limit. Please check whether the posting includes it.";
            default -> "The posting names a different major. Please check whether yours is accepted.";
        };
    }

    private static CheckVO unclear(ConditionType type, String reason, MissingInfo missingInfo,
            List<ConditionVO> conditions) {
        return new CheckVO(type, CheckResult.UNCLEAR, reason, missingInfo, evidence(conditions));
    }

    private static List<ConditionVO> required(ConditionType type, JobVO job) {
        return job.conditions().stream().filter(c -> c.type() == type && c.required()).toList();
    }

    private static List<String> evidence(List<ConditionVO> conditions) {
        return conditions.stream().map(ConditionVO::evidence).distinct().toList();
    }

    private static boolean has(List<CheckVO> checks, CheckResult result) {
        return checks.stream().anyMatch(check -> check.result() == result);
    }

    /** 只忽略大小写、全半角和多余空白。 */
    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).strip()
                .replaceAll("\\s+", " ");
    }
}
