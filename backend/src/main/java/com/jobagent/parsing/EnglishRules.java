package com.jobagent.parsing;

import com.jobagent.parsing.model.Condition;
import java.text.Normalizer;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 英文原文的核对规则。按单词边界匹配，避免把 “Scrum Master” 之类的词当成学历。
 *
 * @author Sean
 * @date 2026/12/28
 */
final class EnglishRules {

    /** 区分大小写的缩写写在 (?-i:) 中，例如 BA 只在后面接学位说法时才算学士 */
    private static final Map<String, Pattern> EDUCATION = Map.of(
            "ASSOCIATE",
            ignoreCase("\\bassociate('s|s)? (degree|diploma)\\b|\\bassociate of (arts|science|applied)\\b"),
            "BACHELOR", ignoreCase("\\bbachelor(s|'s|s')?\\b|\\bundergraduate (degree|qualification)\\b"
                    + "|(?-i:\\bB\\.?(Sc|Eng|Com|Tech)\\b|\\bB\\.[AS]\\.|\\bB[AS](?= degree|/| in | or ))"),
            "MASTER", ignoreCase("(?<!scrum )(\\bmaster('s|s')(?! (the|your))\\b"
                    + "|\\bmasters? (degree|qualification|level)\\b|\\bmasters (in|or|and|preferred|required)\\b"
                    + "|\\bmaster of (science|arts|engineering|business|commerce|information|laws?|finance|education"
                    + "|data|public|technology|computer|computing|applied|research|philosophy|economics|accounting"
                    + "|design|architecture|social|nursing|health|management)\\b)"
                    + "|\\bpost-?graduate (degree|qualification)\\b"
                    + "|(?-i:\\bM\\.?(Sc|Eng|Phil)\\b|\\bMBA\\b|\\bM\\.[AS]\\.|\\bM[AS](?= degree| in ))"),
            "DOCTOR", ignoreCase("\\bph\\.? ?d\\b|\\bdoctorate\\b|\\bdoctoral (degree|qualification)\\b"
                    + "|\\bdoctor of philosophy\\b"));

    private static final List<String> NUMBER_WORDS =
            List.of("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten");

    /** 说明不是必须的词 */
    private static final String PREFERENCE = "(prefer(red|ably|ence)?|desirable|desired|favou?rable|favou?red"
            + "|advantageous|an? (\\w+ )?(advantage|plus|bonus)|bonus points"
            + "|(nice|good)[- ]to[- ]have|ideal(ly)?|optional"
            + "|not (strictly )?(required|essential|mandatory|necessary))\\b";
    private static final Pattern PREFERRED = ignoreCase("\\b" + PREFERENCE);
    private static final Pattern PREFERRED_AFTER = ignoreCase(
            "^[ ()\\-–—]*(is |are |would be |will be )?(also |strongly |highly |considered )*" + PREFERENCE);
    private static final Pattern PREFERRED_BEFORE = ignoreCase("\\b" + PREFERENCE + " ?:? ?(an? |have |has |hold )?$");
    private static final Pattern MANDATORY = ignoreCase(
            "\\b(must|required?|requires|mandatory|essential|only|needs?|have to|has to|minimum|at least)\\b");

    /** 栏目标题：以冒号结尾，或本身就是常见的栏目名称 */
    private static final Pattern HEADING = ignoreCase("^.{0,60}:$|^.{0,40}\\b(qualifications?|skills|requirements"
            + "|criteria|to[- ]have|about you|responsibilities|benefits|education|bonus points)$");
    private static final Pattern RELAXABLE = ignoreCase("\\b(be|been) (relaxed|waived)\\b|\\bwaivers?\\b"
            + "|\\bexceptions? (may|can|will|could)\\b|\\bnegotiable\\b|\\bflexib(le|ility) (on|about|regarding)\\b");
    private static final Pattern EQUIVALENT = ignoreCase(
            "\\bor (an? )?(equivalent|comparable|commensurate)\\b"
            + "|\\bequivalent (work |professional |industry )?experience\\b");

    private EnglishRules() {
    }

    /** 统一全半角、弯引号和空白，保留大小写。 */
    static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).replaceAll("[\u2018\u2019\u02BC]", "'")
                .replaceAll("[\u201C\u201D]", "\"").replaceAll("\\s+", " ").strip();
    }

    static boolean hasChinese(String text) {
        return text.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN);
    }

    /** 值是否能从英文原文片段中直接得出。 */
    static boolean valueMatches(String type, String value, String evidence) {
        String text = normalize(evidence);
        return switch (type) {
            case Condition.EDUCATION -> EDUCATION.containsKey(value) && EDUCATION.get(value).matcher(text).find();
            case Condition.EXPERIENCE -> isNumber(value)
                    && ignoreCase("(?<![\\d.])(?<!\\d ?(-|–|—|~|to) ?)" + number(value)
                    + " ?(\\+|plus|or more|\\(\\d+\\))? ?((-|–|—|~|to) ?\\d+ ?\\+? ?)?"
                    + "(full )?(years?|yrs?)\\b(?! (old|of age))")
                    .matcher(text).find();
            case Condition.MAX_AGE -> isNumber(value)
                    && ignoreCase("\\bage|\\bold(er)?\\b|\\byounger\\b").matcher(text).find()
                    && ignoreCase("\\b(under|below|up to|maximum|max|older than|exceed|exceeding|at most|younger than"
                    + "|limit)( age| of| is| the| :|:)* " + number(value) + "\\b"
                    + "|\\b" + number(value) + " (years old |years of age |years )?(or|and) (under|below|younger)\\b"
                    + "|\\bage[ds]?:? (between )?\\d+ ?(-|–|to|and) ?" + number(value) + "\\b").matcher(text).find();
            case Condition.GRADUATE_YEARS -> value.length() == 4 && isNumber(value)
                    && Pattern.compile("(?<!\\d)" + value + "(?!\\d)").matcher(text).find()
                    && ignoreCase("graduat|class of|complet|finish|conferr|cohort|final[- ]year|penultimate")
                    .matcher(text).find();
            default -> containsWord(text, value);
        };
    }

    /** 按单词边界查找，不区分大小写。 */
    static boolean containsWord(String text, String value) {
        return wordPattern(normalize(value)).matcher(normalize(text)).find();
    }

    /** 两端是英文字母或数字时，不能紧邻其他字母或数字。 */
    static Pattern wordPattern(String value) {
        return Pattern.compile("(?<![A-Za-z0-9](?=[A-Za-z0-9]))" + Pattern.quote(value)
                + "(?!(?<=[A-Za-z0-9])[A-Za-z0-9])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    /**
     * 判定英文条件是否必须。
     *
     * @param required AI 的判断
     * @param clause   所在分句
     * @param sentence 所在整句
     * @param before   片段之前的全部文字，用换行分隔
     * @param after    片段之后的文字
     * @return AI 的判断与原文冲突、又不能确定时返回 null
     */
    static Boolean required(boolean required, String evidence, String clause, String sentence, String before,
            String after) {
        boolean direct = PREFERRED.matcher(evidence).find() || PREFERRED_AFTER.matcher(after).find()
                || PREFERRED_BEFORE.matcher(before).find();
        boolean clausePreferred = onlyPreferred(clause);
        if (required) {
            if (direct && !isMandatory(clause)) {
                return false;
            }
            return clausePreferred || !isMandatory(clause) && underPreferredHeading(before) ? null : Boolean.TRUE;
        }
        return direct || clausePreferred || onlyPreferred(sentence) || underPreferredHeading(before)
                ? Boolean.FALSE : null;
    }

    static boolean isRelaxable(String sentence) {
        return RELAXABLE.matcher(sentence).find();
    }

    /** “或同等经验”等替代条件，只对所在整句有效。 */
    static boolean hasEquivalent(String sentence) {
        return EQUIVALENT.matcher(sentence).find();
    }

    private static boolean onlyPreferred(String text) {
        return PREFERRED.matcher(text).find() && !isMandatory(text);
    }

    private static boolean isMandatory(String text) {
        return MANDATORY.matcher(PREFERRED.matcher(text).replaceAll(" ")).find();
    }

    /** 最近的栏目标题是否为 “Nice to have” 之类。 */
    private static boolean underPreferredHeading(String before) {
        List<String> lines = before.lines().toList();
        for (int i = lines.size() - 1; i >= 0; i--) {
            if (isHeading(lines.get(i))) {
                return onlyPreferred(lines.get(i));
            }
        }
        return false;
    }

    /** 整行是否为栏目标题；行首的列表符号和 Markdown 标记不影响判断。 */
    static boolean isHeading(String line) {
        return HEADING.matcher(normalize(line).replaceAll("[*#_]+", "").strip()).find();
    }

    /** 整段文字只表达优先，没有必须的说法。 */
    static boolean isPreference(String text) {
        return onlyPreferred(normalize(text));
    }

    private static String number(String digits) {
        int n = Integer.parseInt(digits);
        return n < 1 || n > NUMBER_WORDS.size() ? digits : "(" + digits + "|" + NUMBER_WORDS.get(n - 1) + ")";
    }

    private static boolean isNumber(String text) {
        return text.matches("\\d{1,4}");
    }

    private static Pattern ignoreCase(String regex) {
        return Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
    }
}
