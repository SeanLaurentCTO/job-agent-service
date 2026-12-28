package com.jobagent.parsing;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把原文转换为标准值。没有把握就返回 null，由调用方保留原文，不猜测。
 *
 * @author Sean
 * @date 2026/12/23
 */
final class FieldParser {

    private static final Pattern HEADCOUNT = Pattern.compile("(\\d{1,6})[人名个]?");
    private static final Pattern PREFERRED = Pattern.compile("优先|优选|加分|为佳|者佳");
    private static final Pattern DATE = Pattern.compile("(\\d{4})[-/.年](\\d{1,2})[-/.月](\\d{1,2})日?");

    private FieldParser() {
    }

    static Integer headcount(String text) {
        Matcher m = HEADCOUNT.matcher(clean(text));
        return m.matches() ? Integer.valueOf(m.group(1)) : null;
    }

    static LocalDate date(String text) {
        Matcher m = DATE.matcher(clean(text));
        if (!m.matches()) {
            return null;
        }
        try {
            return LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                    Integer.parseInt(m.group(3)));
        } catch (DateTimeException e) {
            return null;
        }
    }

    /** 只在原文恰好提到一个学历层次时识别；“硕士优先”不是最低学历，与“本科，硕士优先”一样留给后续步骤判断。 */
    static String minEducation(String text) {
        String s = clean(text).replace("博士研究生", "博士").replace("硕士研究生", "硕士");
        if (s.contains("以下") || s.contains("中专") || s.contains("高中")
                || PREFERRED.matcher(s).find()) {
            return null;
        }
        List<String> levels = new ArrayList<>();
        if (s.contains("专科") || s.contains("大专")) {
            levels.add("ASSOCIATE");
        }
        if (s.contains("本科") || s.contains("学士")) {
            levels.add("BACHELOR");
        }
        if (s.contains("硕士") || s.contains("研究生")) {
            levels.add("MASTER");
        }
        if (s.contains("博士")) {
            levels.add("DOCTOR");
        }
        return levels.size() == 1 ? levels.get(0) : null;
    }

    /** 全角转半角并去掉所有空白。 */
    static String clean(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).replaceAll("\\s+", "");
    }
}
