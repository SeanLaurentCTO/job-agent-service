package com.jobagent.parsing;

import com.jobagent.parsing.model.Condition;
import java.text.Normalizer;
import java.util.List;
import java.util.Map;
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
            Condition.EDUCATION, Pattern.compile("学历|学位|本科|硕士|博士"),
            Condition.MAJORS, Pattern.compile("专业"),
            Condition.EXPERIENCE, Pattern.compile("经验|经历|年限"),
            Condition.MAX_AGE, Pattern.compile("年龄|岁"),
            Condition.CERTIFICATE, Pattern.compile("证书|职称|资格"));

    private static final String RELAX = "放宽";
    private static final String CHINESE_DIGITS = "一二三四五六七八九十";
    private static final Pattern NUMBER = Pattern.compile("\\d{1,4}");
    private static final Pattern EDGE_PUNCTUATION = Pattern.compile("^[,;。、.]+|[,;。、.]+$");

    /** 换行的占位符，用来保留分句边界 */
    private static final char LINE_BREAK = '\u0001';
    private static final String SENTENCE_ENDS = ";。" + LINE_BREAK;
    private static final String CLAUSE_ENDS = "," + SENTENCE_ENDS;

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
        String text = Normalizer.normalize(source, Normalizer.Form.NFKC).strip()
                .replaceAll("\\s*\\R\\s*", String.valueOf(LINE_BREAK)).replaceAll("\\s+", "");
        String fragment = EDGE_PUNCTUATION.matcher(FieldParser.clean(evidence)).replaceAll("");
        // 原文片段可以跨行
        Matcher matcher = Pattern.compile(fragment.chars().mapToObj(c -> Pattern.quote(String.valueOf((char) c)))
                .collect(Collectors.joining(LINE_BREAK + "?"))).matcher(text);
        if (fragment.isEmpty() || !matcher.find()) {
            return null;
        }
        boolean preferred = expand(text, matcher, CLAUSE_ENDS).contains("优先");
        boolean relaxable = expand(text, matcher, SENTENCE_ENDS).contains(RELAX) || relaxedElsewhere(type, text);
        return new Condition(type, value.strip(), required && !preferred, relaxable, evidence.strip());
    }

    /** 放宽说明单独成句时：写明了对象就只适用于该类条件，如“年龄可放宽”；没写对象则适用于全部条件。 */
    private static boolean relaxedElsewhere(String type, String text) {
        return Pattern.compile("[" + SENTENCE_ENDS + "]").splitAsStream(text)
                .filter(sentence -> sentence.contains(RELAX))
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
        return switch (type) {
            case Condition.EDUCATION -> EDUCATION_WORDS.getOrDefault(v, List.of()).stream().anyMatch(text::contains);
            case Condition.MAX_AGE -> isNumber(v) && (find(text, number(v) + "(\\(含\\))?周?岁")
                    || find(text, "年龄\\D{0,8}" + number(v)));
            case Condition.EXPERIENCE -> isNumber(v)
                    && find(text, number(v) + "(\\(含\\))?\\+?([-~—至到]\\d+)?(个?完整)?(年|周年)");
            case Condition.GRADUATE_YEARS -> v.length() == 4 && isNumber(v)
                    && (find(text, number(v)) || find(text, number(v.substring(2)) + "届"));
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
        while (start > 0 && ends.indexOf(text.charAt(start - 1)) < 0) {
            start--;
        }
        int end = matcher.end();
        while (end < text.length() && ends.indexOf(text.charAt(end)) < 0) {
            end++;
        }
        return text.substring(start, end);
    }
}
