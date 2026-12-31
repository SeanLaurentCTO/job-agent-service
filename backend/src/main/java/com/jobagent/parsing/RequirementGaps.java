package com.jobagent.parsing;

import com.jobagent.parsing.PreferenceRules.Scope;
import com.jobagent.parsing.model.Condition;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 找出现有条件类型无法准确表达的写法：专业随学历不同、排除某些专业、毕业年份不能逐年列出。
 * 只看原文，不依赖 AI 是否发现。
 *
 * @author Sean
 * @date 2026/12/28
 */
final class RequirementGaps {

    /** 岗位以外的文字含有无法表达或没有归类的要求时，写入 JobRow.unrecognized 的标记 */
    static final String UNSUPPORTED = "unsupported";

    /** 逐年列出的上限，超过时视为写法异常 */
    private static final int MAX_YEARS = 10;

    private static final int ASSOCIATE = 1;
    private static final int LEVELS = 4;

    /** 按从低到高排列，与分组顺序一致 */
    private static final List<String> EDUCATION_VALUES = List.of("ASSOCIATE", "BACHELOR", "MASTER", "DOCTOR");
    private static final Pattern YEAR = Pattern.compile("(?<!\\d)20\\d\\d(?!\\d)|\\d\\d届");

    /** 四个分组依次为专科、本科、硕士、博士；博士写在前面，避免“博士研究生”被当成硕士 */
    private static final String LEVEL = "(?:(?<d>博士研究生|博士|\\bph\\.? ?d\\b|\\bdoctora(?:te|l)\\b)"
            + "|(?<a>专科|大专|\\bassociate(?:'s|s)? degree\\b)"
            + "|(?<b>本科|学士|\\bbachelor(?:'s|s)?\\b|\\bundergraduates?\\b|\\bb\\.?(?:sc|eng|com)\\b)"
            + "|(?<m>硕士|研究生|\\bpost-?graduates?\\b|\\bm\\.?sc\\b"
            + "|(?<!scrum )\\bmaster'?s?\\b(?= ?(?:[:(]|degree|in\\b|or\\b"
            + "|of\\b|level|students?|graduates?|applicants?|candidates?|must|majors?))))";
    private static final Pattern LEVEL_PATTERN = Pattern.compile(LEVEL);
    private static final Pattern LEVEL_LABEL = Pattern.compile(LEVEL + "[^,;。\\n:]{0,8}:");
    private static final Pattern LEVEL_MAJOR = Pattern.compile(LEVEL + "[^,;。\\n]{0,12}专业");
    private static final Pattern LEVEL_AFTER = Pattern.compile("^[专业类学历 (]{0,4}" + LEVEL);

    /** 被排除的专业所在的片段 */
    private static final List<Pattern> EXCLUSIONS = Stream.of(
            "(?:不招收?|不接受|不考虑|不含|不包括|不包含|排除|谢绝|除了?|(?<!并|法律\\(|是|而|除)非(?!常))([^,;。\\n)]{1,40})",
            "([^,;。\\n(]{1,30})(?:除外|不予考虑|不招|不接受|不得报考)",
            "\\b(?:except(?:ing)?(?: for)?|excluding|excludes?|other than|not (?:open|available) to"
                    + "|(?:do|does|will|can) ?not (?:accept|consider|hire|recruit)|don't (?:accept|consider)"
                    + "|not accepting|non-) ?([^.;\\n]{1,80})",
            "([^.;,\\n]{1,60}?) (?:are|is|will be) (?:not (?:accepted|eligible|considered)|ineligible|excluded)",
            "([^.;\\n]{1,60}) need not apply").map(Pattern::compile).toList();
    private static final Pattern MAJOR_WORDS = Pattern.compile(
            "专业|\\b(majors?|degrees?|graduates?|students?|disciplines?|fields? of study)\\b");

    private static final Pattern ANY_MAJOR = Pattern.compile("专业不限|不限专业|(所有|任何|各)专业"
            + "|\\b(any|all) (\\w+ )?(majors?|degrees?|disciplines?|fields?|backgrounds?)\\b");

    private static final Pattern SENTENCE_END = Pattern.compile("[;。\\n]|(?<!\\b[a-z])\\.(?=\\s|$)");
    private static final Pattern GRADUATION =
            Pattern.compile("毕业|\\d届|graduat(ed|ing|ion)\\b|\\bclass of\\b|\\bcohort\\b"
            + "|\\bgraduates? (from|in|of|between|by|before|after|since|no|within)\\b"
            + "|\\d\\+?( (or|and) \\w+)? graduates?\\b"
            + "|\\b(complet|finish)\\w* .{0,30}(degree|stud)");
    private static final String TO = "\\s?(?:-|–|—|~|至|到|to|through)\\s?";
    private static final Pattern RANGE = Pattern.compile(
            "(?<!\\d)(20\\d\\d) ?(?:年|届)?(?:毕业)?" + TO + "(20\\d\\d)(?!\\d)"
            + "|\\bbetween (20\\d\\d) and (20\\d\\d)(?!\\d)|(?<!\\d)(\\d\\d)届?" + TO + "(\\d\\d)届");
    private static final Pattern EXACT_CLASS = Pattern.compile("(?<!\\d)(?:20)?(\\d\\d)届(?!" + TO + "|及|或以|以|之|前|后|起)");

    /** 带月份的日期，常用来说明毕业时间段或取得证书的期限 */
    private static final String MONTH = "(?:20\\d\\d ?(?:年|[./-]) ?\\d{1,2}(?!\\d)"
            + "|\\b(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.? (?:\\d{1,2},? )?20\\d\\d)";
    private static final Pattern MONTH_PATTERN = Pattern.compile(MONTH);
    private static final Pattern RELATION = Pattern.compile("前|后|至|到|期间|起|[-–—~]\\s?(20|[a-z]{3})"
            + "|\\b(between|by|before|after|from|since|until|later|earlier|onwards?|through|to)\\b");
    private static final Pattern OPEN = Pattern.compile("20\\d\\d ?(年|届)?(毕业生?)?(及|或|和|以及)?其?"
            + "(以后|之后|往后|以前|之前|以来|以上|起|后|前)"
            + "|(?<!\\d)\\d\\d届(及|或|和|以及)?其?(以后|之后|往后|以前|之前|以上|起)"
            + "|20\\d\\d ?(\\+|onwards?|(or|and) (later|after|onwards?|beyond|earlier|before))"
            + "|\\b(after|since|before|by|prior to|(later|earlier) than|from|until) (the end of |early |late |mid-?)?"
            + "20\\d\\d(?! ?(to|-|–|through) ?20)");
    private static final Pattern RELATIVE = Pattern.compile("毕业.{0,6}[一二两三四五\\d]年(以)?内|近[一二两三四五\\d](年|届)"
            + "|\\b(last|past|within)\\b.{0,16}\\b(years?|months?)\\b");

    private static final String COUNT = "(\\d+|one|two|three|four|five|six|seven|eight|nine|ten)";

    /** 写明了具体要求的说法；对应的条件一条都没有时，说明 AI 漏拆 */
    private static final Map<String, Pattern> STATED = Map.of(
            Condition.EXPERIENCE, Pattern.compile("[\\d一二两三四五六七八九十](\\(含\\))?\\s?年[^,;。\\n]{0,40}(经验|经历)"
                    + "|\\b" + COUNT + " ?(\\+|plus|or more)? ?(years?|yrs?)\\b[^.;\\n]{0,40}\\bexperience"
                    + "|\\bexperience\\b[^.;\\n]{0,20}\\b" + COUNT + " ?\\+? ?(years|yrs)\\b"),
            Condition.MAX_AGE, Pattern.compile("\\d+(\\(含\\))?周?岁|年龄[^,;。\\n]{0,8}\\d"
                    + "|\\b(under|below|over) (the age of )?\\d+ years (old|of age)\\b"
                    + "|\\bage limit\\b|\\bmaximum age\\b"),
            Condition.MAJORS, Pattern.compile("(相关|相近|等|类)专业|专业(要求)?:(?!无|[^,;。\\n]{0,6}不限)"
                    + "|\\b(degree|major(ing|ed)?|bachelor'?s?|master'?s?|ph\\.?d|diploma) in (?!any\\b|progress\\b)"
                    + "|(?<!\\b(any|all) )\\bmajors\\b"));
    private static final Pattern CERTIFICATE = Pattern.compile("证书|职称|资格证|执业资格|党员"
            + "|\\b(certifications?|certificates?|certified|licen[cs]ed?|chartered|registration)\\b");

    private RequirementGaps() {
    }

    /** 文字是否写明了某一类条件，用来发现没有归到岗位的要求。 */
    static boolean mentionsRequirement(String source) {
        String text = normalize(source);
        return LEVEL_PATTERN.matcher(text).find() || GRADUATION.matcher(text).find()
                || CERTIFICATE.matcher(text).find() || WorkRightsChecker.mentions(source)
                || !AgeLimits.minimums(source).isEmpty()
                || STATED.values().stream().anyMatch(pattern -> pattern.matcher(text).find())
                || !review(source, List.of()).problems().isEmpty();
    }

    /** 原文写明、但没有拆成条件的必须要求。优先条件漏拆不影响结论，不检查。 */
    static List<String> missing(String source, List<Condition> conditions) {
        String text = normalize(source);
        // 中文“优先”可能只修饰一句话的一部分，不能跳过整句
        List<String> sentences = SENTENCE_END.splitAsStream(text)
                .filter(sentence -> PreferenceRules.ANY.matcher(sentence).find()
                        || !EnglishRules.isPreference(sentence)).toList();
        List<String> problems = new ArrayList<>();
        STATED.forEach((type, pattern) -> {
            if (ofType(conditions, type).findAny().isEmpty()
                    && sentences.stream().anyMatch(sentence -> isStated(pattern, type, sentence))) {
                problems.add("原文写明了要求，但没有拆成条件：" + type);
            }
        });
        // 只拆出优先的硕士时，漏掉的必须本科也要发现；英文和“优先条件”栏目下的学历不在这里区分
        boolean isRequiredOnly = EnglishRules.hasChinese(text) && !PreferenceRules.hasPreferredHeading(text);
        int highest = ofType(conditions, Condition.EDUCATION)
                .filter(condition -> !isRequiredOnly || condition.required()
                        || !EnglishRules.hasChinese(condition.evidence()))
                .mapToInt(condition -> EDUCATION_VALUES.indexOf(condition.value()) + 1).max().orElse(0);
        // 同一句提到多个学历时，最低的一个才是要求；“硕士需 1 年经验”说的是年限，不是更高的学历要求
        if (sentences.stream()
                .filter(sentence -> highest == 0 || !STATED.get(Condition.EXPERIENCE).matcher(sentence).find())
                .map(RequirementGaps::statedLevels).filter(levels -> !levels.isEmpty())
                .anyMatch(levels -> Collections.min(levels) > highest)) {
            problems.add("原文写明的学历没有拆成条件，或高于已拆出的学历");
        }
        if (ofType(conditions, Condition.GRADUATE_YEARS).findAny().isEmpty() && sentences.stream()
                .anyMatch(sentence -> isStated(GRADUATION, Condition.GRADUATE_YEARS, sentence)
                        && YEAR.matcher(sentence).find())) {
            problems.add("原文写明了毕业年份，但没有拆成条件");
        }
        return problems;
    }

    /** 一句话是否写明了某类要求，只修饰为优先的不算。 */
    private static boolean isStated(Pattern pattern, String type, String sentence) {
        return pattern.matcher(sentence).results().anyMatch(found -> !isPreferred(sentence, found.start(), type));
    }

    private static Set<Integer> statedLevels(String sentence) {
        Set<Integer> levels = new TreeSet<>();
        Matcher matcher = LEVEL_PATTERN.matcher(sentence);
        while (matcher.find()) {
            if (!isPreferred(sentence, matcher.start(), Condition.EDUCATION)) {
                levels.add(level(matcher));
            }
        }
        return levels;
    }

    private static boolean isPreferred(String sentence, int start, String type) {
        return PreferenceRules.scope(sentence, start, start + 1, type, PreferenceRules.ANY) == Scope.PREFERRED;
    }

    /** 检查一段要求，返回修正后的条件和发现的问题。 */
    static Reviewed review(String source, List<Condition> conditions) {
        String text = normalize(source);
        List<Condition> reviewed = new ArrayList<>(conditions);
        List<String> problems = new ArrayList<>();
        if (majorDependsOnEducation(text, reviewed)) {
            problems.add("专业要求随学历不同");
        }
        if (removeExcludedMajors(text, reviewed)) {
            problems.add("排除了某些专业");
        }
        reviewGraduation(text, reviewed, problems);
        return new Reviewed(List.copyOf(reviewed), List.copyOf(problems));
    }

    /** 年份是否在原文片段写明的有限范围内。 */
    static boolean inYearRange(String year, String evidence) {
        return ranges(normalize(evidence)).stream().anyMatch(range -> range.contains(year));
    }

    private static boolean majorDependsOnEducation(String text, List<Condition> conditions) {
        if (levels(LEVEL_LABEL, text).size() > 1 || levels(LEVEL_MAJOR, text).size() > 1) {
            return true;
        }
        // 每个必须专业在同一句中对应的学历；不同专业对应不同学历时，不能按“满足一个”处理
        Set<Set<Integer>> keys = new HashSet<>();
        for (Condition major : ofType(conditions, Condition.MAJORS).filter(Condition::required).toList()) {
            Set<Integer> levels = new TreeSet<>();
            Matcher matcher = wordPattern(major.value()).matcher(text);
            while (matcher.find()) {
                Matcher after = LEVEL_AFTER.matcher(text.substring(matcher.end()));
                if (after.find()) {
                    levels.add(level(after));
                } else {
                    int start = 0;
                    Matcher end = SENTENCE_END.matcher(text);
                    while (end.find() && end.end() <= matcher.start()) {
                        start = end.end();
                    }
                    Matcher before = LEVEL_PATTERN.matcher(text).region(start, matcher.start());
                    int last = 0;
                    while (before.find()) {
                        last = level(before);
                    }
                    if (last > 0) {
                        levels.add(last);
                    }
                }
            }
            if (!levels.isEmpty()) {
                keys.add(levels);
            }
        }
        return keys.size() > 1;
    }

    private static boolean removeExcludedMajors(String text, List<Condition> conditions) {
        List<String> excluded = EXCLUSIONS.stream().flatMap(pattern -> pattern.matcher(text).results())
                .map(result -> result.group(1)).toList();
        boolean removed = conditions.removeIf(condition -> Condition.MAJORS.equals(condition.type())
                && excluded.stream().anyMatch(part -> wordPattern(condition.value()).matcher(part).find()));
        return removed || excluded.stream().anyMatch(part -> MAJOR_WORDS.matcher(part).find())
                // “专业不限，法学除外”：排除的部分没有写“专业”，要看整句
                || SENTENCE_END.splitAsStream(text).filter(sentence -> ANY_MAJOR.matcher(sentence).find())
                        .anyMatch(sentence -> EXCLUSIONS.stream().anyMatch(p -> p.matcher(sentence).find()));
    }

    private static void reviewGraduation(String text, List<Condition> conditions, List<String> problems) {
        List<String> sentences = SENTENCE_END.splitAsStream(text)
                .filter(sentence -> GRADUATION.matcher(sentence).find()).toList();
        Set<String> classes = EXACT_CLASS.matcher(text).results().map(result -> "20" + result.group(1))
                .collect(Collectors.toSet());
        boolean hasMonths = false;
        boolean open = false;
        for (String sentence : sentences) {
            boolean months = MONTH_PATTERN.matcher(sentence).find() && RELATION.matcher(sentence).find();
            hasMonths |= months;
            // “2027 届（2026 年 9 月至 2027 年 8 月毕业）”已经写明届别，时间段只是说明
            open |= months && classes.isEmpty()
                    || OPEN.matcher(sentence.replaceAll(MONTH + "( ?月)?( ?\\d{1,2} ?日)?", " ")).find()
                    || RELATIVE.matcher(sentence).find();
        }
        List<Set<String>> ranges = sentences.stream().flatMap(sentence -> ranges(sentence).stream()).toList();
        if (open || ranges.stream().anyMatch(Set::isEmpty)) {
            conditions.removeIf(condition -> Condition.GRADUATE_YEARS.equals(condition.type()));
            problems.add("毕业年份是范围，不能逐年列出");
            return;
        }
        if (hasMonths && ranges.isEmpty()) {
            conditions.removeIf(condition -> Condition.GRADUATE_YEARS.equals(condition.type())
                    && !classes.contains(condition.value()));
        }
        for (Set<String> range : ranges) {
            List<Condition> stated = ofType(conditions, Condition.GRADUATE_YEARS)
                    .filter(condition -> range.contains(condition.value())).toList();
            if (stated.isEmpty()) {
                problems.add("毕业年份的范围没有拆成条件");
                continue;
            }
            Condition first = stated.getFirst();
            range.stream().filter(year -> stated.stream().noneMatch(c -> c.value().equals(year)))
                    .map(year -> new Condition(first.type(), year, first.required(),
                            first.relaxable(), first.evidence()))
                    .forEach(conditions::add);
        }
    }

    /** 原文写明的有限范围，每个范围逐年列出；顺序颠倒或过长时为空集合。 */
    private static List<Set<String>> ranges(String text) {
        return RANGE.matcher(text).results().map(result -> {
            List<String> bounds = groups(result);
            int from = Integer.parseInt(bounds.get(0)) % 100;
            int to = Integer.parseInt(bounds.get(1)) % 100;
            Set<String> years = new LinkedHashSet<>();
            if (to - from < MAX_YEARS) {
                for (int year = from; year <= to; year++) {
                    years.add(String.valueOf(2000 + year));
                }
            }
            return years;
        }).toList();
    }

    private static List<String> groups(MatchResult result) {
        List<String> groups = new ArrayList<>();
        for (int i = 1; i <= result.groupCount(); i++) {
            if (result.group(i) != null) {
                groups.add(result.group(i));
            }
        }
        return groups;
    }

    private static Set<Integer> levels(Pattern pattern, String text) {
        Set<Integer> levels = new TreeSet<>();
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            levels.add(level(matcher));
        }
        return levels;
    }

    private static int level(Matcher matcher) {
        List<String> names = List.of("a", "b", "m", "d");
        for (int i = 0; i < LEVELS; i++) {
            if (matcher.group(names.get(i)) != null) {
                return ASSOCIATE + i;
            }
        }
        return 0;
    }

    private static Stream<Condition> ofType(List<Condition> conditions, String type) {
        return conditions.stream().filter(condition -> type.equals(condition.type()));
    }

    /** 中文名称直接查找，英文名称按单词边界查找。 */
    private static Pattern wordPattern(String value) {
        return EnglishRules.wordPattern(normalize(value));
    }

    /** 统一全半角、大小写和空白，每行单独处理。 */
    static String normalize(String text) {
        return Stream.of(text.split("\\R")).map(EnglishRules::normalize).map(line -> line.toLowerCase(Locale.ROOT))
                // 中文之间的空格没有意义，去掉后才能识别“2026 届”“法学 专业”
                .map(line -> line.replaceAll("(?<=[\\u4e00-\\u9fff]) | (?=[\\u4e00-\\u9fff])", ""))
                // 《本科专业目录》等文件名不是要求
                .map(line -> line.replaceAll("《[^》]*》", "")).collect(Collectors.joining("\n"));
    }

    /** 检查后的条件和问题。 */
    record Reviewed(List<Condition> conditions, List<String> problems) {
    }
}
