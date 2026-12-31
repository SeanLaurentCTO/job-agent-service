package com.jobagent.parsing;

import com.jobagent.parsing.PreferenceRules.Scope;
import com.jobagent.parsing.model.Condition;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 核对 AI 给出的条件：原文片段必须存在，值必须与原文片段一致。
 *
 * @author Sean
 * @date 2026/12/25
 */
final class ConditionChecker {

    private static final Map<String, List<String>> EDUCATION_WORDS = Map.of(
            "ASSOCIATE", List.of("专科", "大专"),
            "BACHELOR", List.of("本科", "学士"),
            "MASTER", List.of("硕士", "研究生"),
            "DOCTOR", List.of("博士"));

    /** 放宽说明中表示各类条件的词 */
    private static final Map<String, Pattern> TOPICS = Map.of(
            Condition.EDUCATION, Pattern.compile("学历|学位|本科|硕士|博士|(?i:\\b(degree|education|qualification))"),
            Condition.MAJORS, Pattern.compile("专业|(?i:\\b(majors?|disciplines?|fields? of study)\\b)"),
            Condition.EXPERIENCE, Pattern.compile("经验|经历|年限|(?i:\\bexperience)"),
            Condition.MAX_AGE, Pattern.compile("年龄|岁|(?i:\\bage\\b)"),
            Condition.CERTIFICATE, Pattern.compile("证书|职称|资格|(?i:\\b(certificat|licen[cs]e))"));

    /** 值照抄原文的类型 */
    private static final Set<String> VERBATIM = Set.of(
            Condition.MAJORS, Condition.CERTIFICATE, Condition.POLITICAL_STATUS);

    private static final String RELAX = "放宽";
    private static final String CHINESE_DIGITS = "一二三四五六七八九十";
    private static final Pattern NUMBER = Pattern.compile("\\d{1,4}");
    private static final Pattern EDGE_PUNCTUATION = Pattern.compile("^[,;。、.]+|[,;。、.]+$");

    /** 换行的占位符，用来保留分句边界 */
    static final char LINE_BREAK = '\u0001';
    private static final String SENTENCE_ENDS = ";。" + LINE_BREAK;
    private static final String ENGLISH_CLAUSE_ENDS = "()," + SENTENCE_ENDS;

    private ConditionChecker() {
    }

    /**
     * 核对一个条件，并由代码判定“优先”和“放宽”。
     *
     * @return 核对后的条件；未通过时返回 null
     */
    static Condition check(String type, String value, boolean required, String evidence, String source) {
        if (type == null || value == null || evidence == null || !valueMatches(type, value, evidence)) {
            return null;
        }
        // “年满 18 周岁”是下限，当成上限会把 17 岁判为满足
        if (Condition.MAX_AGE.equals(type)
                && AgeLimits.minimums(source).contains(Integer.valueOf(FieldParser.clean(value)))) {
            return null;
        }
        if (Condition.WORK_RIGHTS.equals(type)) {
            return WorkRightsChecker.check(value, required, evidence, source);
        }
        String text = joinLines(source);
        Matcher matcher = locate(evidence, text);
        if (matcher == null) {
            return null;
        }
        boolean isEnglish = !EnglishRules.hasChinese(evidence);
        String sentence = expand(text, matcher, SENTENCE_ENDS);
        Scope scope = scope(type, value, required, text, matcher);
        boolean mustHave = required;
        if (scope == Scope.UNCERTAIN || scope == Scope.REQUIRED && !required) {
            return null;
        }
        if (scope == Scope.PREFERRED) {
            mustHave = false;
        } else if (scope == Scope.NONE && isEnglish) {
            Boolean english = EnglishRules.required(required, fragmentOf(text, matcher),
                    expand(text, matcher, ENGLISH_CLAUSE_ENDS), sentence,
                    text.substring(0, matcher.start()).replace(LINE_BREAK, '\n'), text.substring(matcher.end()));
            if (english == null) {
                return null;
            }
            mustHave = english;
        } else if (!required && !PreferenceRules.underPreferredHeading(text, matcher.start())) {
            // 原文没有写优先，采用会漏掉硬条件
            return null;
        }
        boolean relaxable = isRelaxed(sentence) || EnglishRules.hasEquivalent(sentence) || relaxedElsewhere(type, text);
        // 全角数字等写法统一为标准值，匹配时才能比较
        String standard = VERBATIM.contains(type) ? value.strip() : FieldParser.clean(value);
        return new Condition(type, standard, mustHave, relaxable, evidence.strip());
    }

    /** 条件本身有原文依据，但无法确定是必须还是优先。这时重试也没有用，应标为不完整。 */
    static boolean isAmbiguous(String type, String value, boolean required, String evidence, String source) {
        if (type == null || value == null || evidence == null || Condition.WORK_RIGHTS.equals(type)
                || !valueMatches(type, value, evidence)) {
            return false;
        }
        String text = joinLines(source);
        Matcher matcher = locate(evidence, text);
        return matcher != null && scope(type, value, required, text, matcher) == Scope.UNCERTAIN;
    }

    private static String joinLines(String source) {
        return source.lines().map(EnglishRules::normalize).filter(line -> !line.isEmpty())
                .collect(Collectors.joining(String.valueOf(LINE_BREAK)));
    }

    /** 在原文中查找片段；找不到时返回 null。 */
    private static Matcher locate(String evidence, String text) {
        String fragment = EDGE_PUNCTUATION.matcher(FieldParser.clean(EnglishRules.normalize(evidence))).replaceAll("");
        if (fragment.isEmpty()) {
            return null;
        }
        // 原文片段可以跨行
        Matcher matcher = Pattern.compile("(?<![A-Za-z](?=[A-Za-z]))" + fragment.codePoints()
                .mapToObj(c -> Pattern.quote(Character.toString(c)))
                .collect(Collectors.joining("[ " + LINE_BREAK + "]*")) + "(?!(?<=[A-Za-z])[A-Za-z])",
                Pattern.CASE_INSENSITIVE).matcher(text);
        return matcher.find() ? matcher : null;
    }

    /** 片段可能同时包含必须和优先的内容，因此按值所在的位置判断；值出现多次且结论不同时无法确定。 */
    private static Scope scope(String type, String value, boolean required, String text, Matcher matcher) {
        Pattern words = required ? PreferenceRules.PRIORITY : PreferenceRules.ANY;
        String fragment = fragmentOf(text, matcher);
        String v = FieldParser.clean(value);
        Pattern position = Condition.EDUCATION.equals(type)
                // “博士研究生”中的“研究生”不是硕士
                ? Pattern.compile("(?<!博士)(" + String.join("|", EDUCATION_WORDS.get(v)) + ")")
                : VERBATIM.contains(type) ? spaced(v) : Pattern.compile(number(v));
        List<Scope> scopes = position.matcher(fragment).results().map(found -> PreferenceRules.scope(text,
                matcher.start() + found.start(), matcher.start() + found.end(), type, words)).distinct().toList();
        if (scopes.isEmpty()) {
            return PreferenceRules.scope(text, matcher.start(), matcher.start() + 1, type, words);
        }
        return scopes.size() == 1 ? scopes.getFirst() : Scope.UNCERTAIN;
    }

    private static Pattern spaced(String value) {
        return Pattern.compile(value.codePoints().mapToObj(c -> Pattern.quote(Character.toString(c)))
                .collect(Collectors.joining("[ " + LINE_BREAK + "]*")), Pattern.CASE_INSENSITIVE);
    }

    private static String fragmentOf(String text, Matcher matcher) {
        return text.substring(matcher.start(), matcher.end());
    }

    private static boolean isRelaxed(String sentence) {
        return FieldParser.clean(sentence).contains(RELAX) || EnglishRules.isRelaxable(sentence);
    }

    /** 放宽说明单独成句时：写明了对象就只适用于该类条件，如“年龄可放宽”；没写对象则适用于全部条件。 */
    private static boolean relaxedElsewhere(String type, String text) {
        return Pattern.compile("[" + SENTENCE_ENDS + "]|(?<=[A-Za-z)]{2})\\.(?= |$)").splitAsStream(text)
                .filter(ConditionChecker::isRelaxed)
                .anyMatch(sentence -> TOPICS.containsKey(type) && TOPICS.get(type).matcher(sentence).find()
                        || TOPICS.values().stream().noneMatch(topic -> topic.matcher(sentence).find()));
    }

    /** 值是否能从原文片段中直接得出。 */
    static boolean valueMatches(String type, String value, String evidence) {
        String v = FieldParser.clean(value);
        String text = FieldParser.clean(evidence);
        if (v.isEmpty() || !Condition.TYPES.contains(type)) {
            return false;
        }
        if (!EnglishRules.hasChinese(evidence) && !Condition.WORK_RIGHTS.equals(type)) {
            return EnglishRules.valueMatches(type, VERBATIM.contains(type) ? value : v, evidence)
                    || Condition.GRADUATE_YEARS.equals(type) && (text.equals(v)
                    || RequirementGaps.inYearRange(v, evidence));
        }
        return switch (type) {
            case Condition.EDUCATION -> EDUCATION_WORDS.getOrDefault(v, List.of()).stream().anyMatch(text::contains);
            case Condition.MAX_AGE -> isNumber(v) && (find(text, number(v) + "(\\(含\\))?周?岁")
                    || find(text, "年龄\\D{0,8}" + number(v)));
            case Condition.EXPERIENCE -> isNumber(v)
                    && find(text, number(v) + "(\\(含\\))?\\+?([-~—至到]\\d+)?(个?完整)?(年|周年)");
            case Condition.GRADUATE_YEARS -> v.length() == 4 && isNumber(v)
                    && (find(text, number(v)) || find(text, number(v.substring(2)) + "届")
                    || RequirementGaps.inYearRange(v, evidence));
            case Condition.WORK_RIGHTS -> WorkRightsChecker.valueMatches(v, evidence);
            default -> text.contains(v);
        };
    }

    /** 匹配前后不紧邻其他数字的数值；一到十同时接受中文写法。 */
    private static String number(String digits) {
        int n = Integer.parseInt(digits);
        String chinese = n < 1 || n > CHINESE_DIGITS.length() ? ""
                : "|(?<![" + CHINESE_DIGITS + "])" + (n == 2 ? "[二两]" : CHINESE_DIGITS.charAt(n - 1));
        return "((?<!\\d)" + digits + "(?!\\d)" + chinese + ")";
    }

    private static boolean isNumber(String text) {
        return NUMBER.matcher(text).matches();
    }

    private static boolean find(String text, String regex) {
        return Pattern.compile(regex).matcher(text).find();
    }

    /** 从匹配位置向两侧扩展到最近的边界。 */
    private static String expand(String text, Matcher matcher, String ends) {
        int start = matcher.start();
        while (start > 0 && !isEnd(text, start - 1, ends)) {
            start--;
        }
        int end = matcher.end();
        while (end < text.length() && !isEnd(text, end, ends)) {
            end++;
        }
        return text.substring(start, end);
    }

    /** 英文句号后面有空格才算句尾；“e.g.”“U.S.”等单个字母后的句号不算。 */
    private static boolean isEnd(String text, int index, String ends) {
        char c = text.charAt(index);
        if (c != '.') {
            return ends.indexOf(c) >= 0;
        }
        boolean beforeSpace = index + 1 == text.length() || " \u0001".indexOf(text.charAt(index + 1)) >= 0;
        return beforeSpace && index >= 2 && isLatin(text.charAt(index - 1)) && isLatin(text.charAt(index - 2));
    }

    private static boolean isLatin(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }
}
