package com.jobagent.parsing;

import com.jobagent.parsing.model.ExtractionResult.JobRow;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 从原文读取年龄下限。AI 只返回上限，不读下限会把未达到最低年龄的人判为满足。
 *
 * @author Sean
 * @date 2026/12/31
 */
public final class AgeLimits {

    /** 看得出有下限，但读不出数字 */
    public static final int UNKNOWN = 0;

    /** 低于这个数的是服务对象等其他年龄，例如“3-6 岁幼儿”；用户填写的年龄也不会更小 */
    private static final int MIN_WORKING_AGE = 14;

    private static final String CHINESE_DIGITS = "一二三四五六七八九";
    private static final Pattern CHINESE_NUMBER =
            Pattern.compile("([" + CHINESE_DIGITS + "]?)十([" + CHINESE_DIGITS + "]?)");

    private static final String N = "(?<![\\d.])(\\d\\d)(?![\\d.]\\d|\\d)";
    private static final String TO = " ?(?:-|–|—|−|~|〜|至|到|\\bto\\b|\\bthrough\\b) ?";
    private static final String OLD = "(?:周?岁|[ -]?(?:years?|yrs?)[ -](?:olds?|of age)\\b)";

    /** 后面是工作年限等其他单位时，不是年龄 */
    private static final String NOT_OTHER_UNIT =
            "(?! ?\\+? ?(?:%|(?:years?|yrs?)\\b(?![ -](?:olds?|of age))"
            + "|months?|weeks?|days?|hours?|minutes?|k[mg]\\b))";

    /** “35 岁以上勿投”“over 35 will not be considered”说的是上限 */
    private static final String NOT_REJECTED = "(?![^,;。\\n]{0,10}(?:勿|不予|不得报|不接受|不考虑|不招|不录|谢绝|除外))"
            + "(?![^.,;\\n]{0,40}\\b(?:need not|cannot apply|ineligible"
            + "|not (?:be )?(?:considered|accepted|eligible|apply|hired|permitted|allowed))\\b)";
    private static final String NOT_NEGATED = "(?<!(?:\\b(?:not|no|never|cannot)|n't)(?: be)? )";

    private static final List<Pattern> MINIMUMS = Stream.of(
            // 18-35 岁、18 周岁至 35 周岁、aged 18 to 35、between 18 and 35 years old
            N + "(?:周?岁)?(?:\\(含\\))?" + TO + "\\d\\d(?!\\d)(?:\\(含\\))?" + OLD,
            "年龄[^,;。\\n\\d]{0,8}" + N + "(?:周?岁)?" + TO + "\\d\\d(?!\\d)",
            "\\bage[ds]?\\b[^.;\\n\\d]{0,20}" + N + "(?:" + TO + "| and )\\d\\d(?!\\d)",
            "\\bbetween " + N + " (?:and|to) \\d\\d" + OLD,
            // 18 周岁以上、年龄 18 以上
            N + "周?岁(?:\\(含\\))?(?:及|或|和)?(?:其)?(?:以上|起)" + NOT_REJECTED,
            "年龄[^,;。\\n\\d]{0,8}" + N + "(?:\\(含\\))?(?:及|或)?以上" + NOT_REJECTED,
            // 年满 18 周岁、不低于 18 岁、未满 18 周岁勿投
            "(?<![不未])满" + N + "周?岁" + NOT_REJECTED,
            "(?:不[得能可应宜要]?(?:低于|小于|少于)|至少|≥|(?<![不得能可应宜要])(?:超过|大于|高于)|>=?)[^,;。\\n\\d]{0,3}"
                    + N + "周?岁" + NOT_REJECTED,
            "年龄[^,;。\\n\\d]{0,4}(?:(?<![不未])满|不[得能可应宜要]?(?:低于|小于|少于)|至少|≥|>=?)" + N,
            "(?:最[低小][^,;。\\n\\d]{0,4}年龄|年龄(?:下限|最[低小]))[^,;。\\n\\d]{0,6}" + N,
            "(?:未满|不满|不足|低于|小于)" + N + "周?岁[^,;。\\n]{0,6},?(?:请?勿|不予|谢绝|不接受|不招|不考虑|不录)",
            "(?:未满|不满|不足|低于|小于)" + N + "周?岁[^,;。\\n]{0,6}不[得能]",
            // at least 18 years old、over the age of 18、minimum age is 18、must be over 18
            NOT_NEGATED + "\\b(?:at least|over|above|older than|more than|minimum(?: of)?|from|reached|attained) "
                    + "(?:the )?(?:age of )?" + N + OLD + NOT_REJECTED,
            NOT_NEGATED + "\\b(?:at least|over|above|older than|from|reached|attained) (?:the )?age (?:of )?" + N
                    + NOT_OTHER_UNIT + NOT_REJECTED,
            "\\b(?:minimum|min\\.?|lower) age\\b[^.,;\\n\\d]{0,20}" + N,
            "\\bage[ds]?:? (?:must be |is )?(?:at least|over|above|from|≥|>=?) ?" + N + NOT_REJECTED,
            NOT_NEGATED + "\\b(?:be|is|are|candidates|applicants) (?:at least|over|above|older than) " + N
                    + "(?![\\w%-])(?! ?\\w)" + NOT_REJECTED,
            NOT_NEGATED + "\\b(?:be|is|are) (?:at least|over|above|older than) " + N
                    + "(?= (?:and|or|to|with|by|at|on|when|as)\\b)" + NOT_REJECTED,
            // 18 or older、18 years and over、aged 18+
            NOT_NEGATED + N + " ?(?:years?(?:[ -](?:old|of age))? )?(?:or|and) older\\b" + NOT_REJECTED,
            N + OLD + " (?:or|and) (?:over|above|up)\\b" + NOT_REJECTED,
            N + " years? (?:or|and) (?:over|above)\\b(?![^.,;\\n]{0,20}experience)" + NOT_REJECTED,
            "\\b(?:age[ds]?|must be|be)\\b:? " + N + " (?:years? )?(?:or|and) (?:over|above|up)\\b" + NOT_REJECTED,
            "\\b(?:age[ds]?|must be|be)\\b:? " + N + " ?\\+" + NOT_OTHER_UNIT,
            N + " ?\\+" + OLD,
            // not under 18、under 18s cannot apply
            "(?:\\b(?:not|no|cannot|nobody)|n't)(?: \\w+)? (?:under|below|younger than|less than) "
                    + "(?:the )?(?:age of )?" + N + NOT_OTHER_UNIT,
            "\\b(?:under|below|younger than) (?:the age of )?" + N + "s?" + NOT_OTHER_UNIT + "[^.,;\\n]{0,40}"
                    + "\\b(?:(?:will|may|are|is|can|must|should|do) not|cannot|can't|won't|ineligible)\\b")
            .map(Pattern::compile).toList();

    private static final Pattern UNREADABLE = Pattern.compile(
            "最[低小][^,;。\\n\\d]{0,4}年龄|年龄(?:下限|最[低小])|法定(?:最低)?(?:就业|工作|劳动|用工)年龄"
            + "|(?:年满|已满)[^,;。\\n\\d年]{0,4}周?岁"
            + "|\\b(?:minimum|lower) age\\b|\\blegal (?:working|employment) age\\b");

    /** 只对达到该年龄的人另有要求，例如“其中年龄 35-40 周岁的须有职称”，不是下限 */
    private static final Pattern PARTIAL_BEFORE = Pattern.compile("其中[^,;。\\n]{0,8}$");
    private static final Pattern PARTIAL_AFTER =
            Pattern.compile("^(?:周?岁)?(?:之间)?(?:的|者)[,:]?[^,;。\\n]{0,10}(?:须|需|应)");

    private static final Pattern PREFERRED_AFTER = Pattern.compile(
            "^(?:周?岁)?(?:以[上下])?(?:之间)?(?:者|的|人员)?(?:优先|为佳)|^[^.,;\\n]{0,15}\\b(?:preferred|desirable)\\b");

    /** 服务对象的年龄，例如“60 岁以上老人” */
    private static final Pattern OTHER_PEOPLE = Pattern.compile(
            "^(?:周?岁)?(?:以上)?的?(?:老|长者|儿童|幼儿|青少年|客户|人群|患者|学生)");

    private AgeLimits() {
    }

    /**
     * 一个岗位的全部年龄下限，包括适用于它的岗位行以外的文字。
     *
     * @param sourceText 拼接后的要求，带有“年龄：”等字段名称
     */
    public static List<Integer> minimums(JobRow job, String sourceText) {
        Set<Integer> found = new TreeSet<>(job.sharedMinAges());
        Stream.of(Stream.of(sourceText), job.fields().values().stream(), job.raw().values().stream())
                .flatMap(texts -> texts).forEach(text -> found.addAll(minimums(text)));
        return List.copyOf(found);
    }

    /** 文字中写明的年龄下限；读不出数字时为 {@link #UNKNOWN}，没有时为空。 */
    static Set<Integer> minimums(String source) {
        String text = CHINESE_NUMBER.matcher(englishNumbers(RequirementGaps.normalize(source))).replaceAll(number ->
                String.valueOf((number.group(1).isEmpty() ? 1 : CHINESE_DIGITS.indexOf(number.group(1)) + 1) * 10
                        + (number.group(2).isEmpty() ? 0 : CHINESE_DIGITS.indexOf(number.group(2)) + 1)));
        Set<Integer> found = new TreeSet<>();
        boolean readable = false;
        for (Pattern pattern : MINIMUMS) {
            Matcher matcher = pattern.matcher(text);
            while (matcher.find()) {
                readable = true;
                int age = Integer.parseInt(matcher.group(1));
                String after = text.substring(matcher.end());
                boolean applies = !PARTIAL_BEFORE.matcher(text.substring(0, matcher.start(1))).find()
                        && Stream.of(PARTIAL_AFTER, PREFERRED_AFTER, OTHER_PEOPLE)
                                .noneMatch(exception -> exception.matcher(after).find());
                if (age >= MIN_WORKING_AGE && applies) {
                    found.add(age);
                }
            }
        }
        if (!readable && UNREADABLE.matcher(text).find()) {
            found.add(UNKNOWN);
        }
        return found;
    }

    /** 最低年龄常见的英文写法，后面可能再用括号写一遍数字。 */
    private static String englishNumbers(String text) {
        return text.replaceAll("\\bsixteen\\b( ?\\(16\\))?", "16").replaceAll("\\beighteen\\b( ?\\(18\\))?", "18")
                .replaceAll("\\btwenty[- ]one\\b( ?\\(21\\))?", "21");
    }
}
