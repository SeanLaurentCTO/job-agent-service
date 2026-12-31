package com.jobagent.parsing;

import com.jobagent.parsing.model.Condition;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 判断中文“优先”是否修饰某个条件。“本科及以上（硕士优先）”中只修饰硕士，“硕士、博士优先”中修饰全部并列项。
 *
 * @author Sean
 * @date 2026/12/31
 */
final class PreferenceRules {

    /** 只有“优先”能把 AI 判为必须的条件改成优先 */
    static final Pattern PRIORITY = Pattern.compile("优先");

    /** 全部表示优先的说法 */
    static final Pattern ANY = Pattern.compile("优先|优选|加分|为佳|者佳");

    private static final String LEVEL = "(专科|大专|本科|学士|硕士|研究生|博士)";
    private static final Pattern LEVEL_PATTERN = Pattern.compile(LEVEL);

    /** 并列项的分隔；学历前的空格常代替标点，如“法学专业 硕士优先” */
    private static final Pattern SEPARATOR = Pattern.compile("、| (?=" + LEVEL + ")");

    /** 本身已经完整的要求 */
    private static final Pattern CLOSED = Pattern.compile("以上|以下|以内");
    private static final Pattern MANDATORY = Pattern.compile("必须|须|需(?!求)|要求|(?<![年不])限|至少|最低|不低于");
    private static final Pattern DEGREE = Pattern.compile("学历|学位");
    private static final String MAJOR_WORD = "专业";
    private static final Pattern HOLDS = Pattern.compile("具有|具备|持有|取得");

    /** “具有 A、B 者优先”可能修饰整个列表 */
    private static final Pattern WHOLE_LIST = Pattern.compile("(者|的|人员) ?$");

    /** 不构成独立内容的词，如“本科及以上学历者优先” */
    private static final Pattern FILLER = Pattern.compile("[学历位文化程度者的人员毕业生及其 ]+");

    /** “优先”前面没有具体对象，如“同等条件下优先考虑硕士”“以下专业优先：法学” */
    private static final String NO_OBJECT_TEXT = "([\\d.•*\\-() 、一二三四五六]|同等|条件|情况|以下|下列|下"
            + "|相关|具备|具有|持有|有|高|学历|专业|证书|者|的|可|将|在)*";
    private static final Pattern NO_OBJECT = Pattern.compile(NO_OBJECT_TEXT);

    /** 单独成行的栏目标题，如“加分项”“以下条件优先：”；“硕士优先”本身是条件，不算标题 */
    private static final Pattern PREFERRED_HEADING = Pattern.compile(
            "[\\[【]?" + NO_OBJECT_TEXT + "(优先|优选|加分)(条件|项|要求|考虑|录用)?[\\]】]? ?:?");

    /** 用连词接在后面的内容与前面是同一项，如“硕士及以上学历及中级职称优先” */
    private static final Pattern JOINED = Pattern.compile("^(学历|学位)? ?(及|和|或|且|与)");

    /** 标题和修饰语的最大长度；更长的不是标题，也避免正则处理超长文字 */
    private static final int MAX_HEADING = 30;

    /** 向一侧查看的最大字数。超出时按没有写优先处理，避免没有标点的长文字反复扫描 */
    private static final int MAX_DISTANCE = 200;

    /** 向外查看的最多括号层数 */
    private static final int MAX_NESTING = 3;

    private static final String LINE_ENDS = "\n" + ConditionChecker.LINE_BREAK;
    private static final String CLAUSE_ENDS = ",;。!?" + LINE_ENDS;
    private static final String OPENING = "([【";
    private static final String CLOSING = ")]】";

    private PreferenceRules() {
    }

    /** “优先”与一个条件的关系。 */
    enum Scope {
        /** 同一分句没有写优先 */
        NONE,
        /** 优先修饰该条件 */
        PREFERRED,
        /** 写了优先，但修饰的是其他内容 */
        REQUIRED,
        /** 无法确定修饰哪些内容 */
        UNCERTAIN
    }

    /**
     * 判断 text 中 start 至 end 的条件是否被优先修饰。text 须已统一全半角。
     *
     * @param words 表示优先的说法
     */
    static Scope scope(String text, int start, int end, String type, Pattern words) {
        String item = text.substring(start, end);
        int from = start;
        int to = end;
        String left = outside(text, from, -1);
        String right = outside(text, to, 1);
        for (int i = 0; !words.matcher(left).find() && !words.matcher(right).find(); i++) {
            // 括号内没有写优先时，看括号所在的分句，如“优先（硕士、博士）”
            int open = i < MAX_NESTING ? bracket(text, from, -1) : -1;
            if (open < 0) {
                return Scope.NONE;
            }
            int close = bracket(text, to, 1);
            String before = inline(text.substring(open + 1, start));
            String after = inline(text.substring(end, close));
            from = open;
            to = Math.min(close + 1, text.length());
            left = outside(text, from, -1) + before;
            right = after + outside(text, to, 1);
        }
        Matcher next = words.matcher(right);
        return next.find() ? before(left, item, right.substring(0, next.start()), type, words)
                : after(left, item, right, type, words);
    }

    static boolean hasPreferredHeading(String text) {
        return text.lines().map(String::strip).anyMatch(PreferenceRules::isPreferredHeading);
    }

    private static boolean isPreferredHeading(String line) {
        return line.length() <= MAX_HEADING && PREFERRED_HEADING.matcher(line).matches();
    }

    /** 该位置最近的栏目标题是否写了优先。 */
    static boolean underPreferredHeading(String text, int position) {
        String[] lines = text.substring(0, position).split("[" + LINE_ENDS + "]", -1);
        // 最后一段是条件所在的行
        for (int i = lines.length - 2; i >= 0; i--) {
            String line = lines[i].strip();
            if (isPreferredHeading(line)) {
                return true;
            }
            if (line.endsWith(":")) {
                return false;
            }
        }
        return false;
    }

    /** 条件写在“优先”之前；tail 是两者之间的文字。 */
    private static Scope before(String left, String item, String tail, String type, Pattern words) {
        boolean isEducation = Condition.EDUCATION.equals(type);
        String prefix = left.substring(Math.max(Math.max(left.lastIndexOf('、'), left.lastIndexOf(':')) + 1,
                lastEnd(words, left)));
        Matcher separator = SEPARATOR.matcher(tail);
        boolean isList = separator.find();
        Matcher closing = CLOSED.matcher(isList ? tail.substring(0, separator.start()) : tail);
        boolean isClosed = closing.find();
        if (!isList && !isClosed) {
            return Scope.PREFERRED;
        }
        String own = prefix + item + tail.substring(0, isList ? separator.start() : closing.end());
        String rest = tail.substring(isList ? separator.end() : closing.end());
        boolean hasLevel = LEVEL_PATTERN.matcher(rest).find();
        if (FILLER.matcher(rest).replaceAll("").isEmpty()
                || !isList && !hasLevel && (!isEducation || JOINED.matcher(rest).find())) {
            return Scope.PREFERRED;
        }
        boolean isWholeList = WHOLE_LIST.matcher(rest).find();
        if (isClosed || MANDATORY.matcher(own).find()) {
            return hasLevel && (isEducation || !isWholeList) ? Scope.REQUIRED : Scope.UNCERTAIN;
        }
        boolean isStated = switch (type) {
            case Condition.EDUCATION -> DEGREE.matcher(own).find();
            case Condition.MAJORS -> own.contains(MAJOR_WORD) && !rest.contains(MAJOR_WORD)
                    && !(isWholeList && HOLDS.matcher(left + item).find());
            default -> HOLDS.matcher(own).find() && hasLevel && !isWholeList;
        };
        return isStated ? Scope.UNCERTAIN : Scope.PREFERRED;
    }

    /** 条件写在“优先”之后。 */
    private static Scope after(String left, String item, String right, String type, Pattern words) {
        MatchResult last = words.matcher(left).results().reduce((a, b) -> b).orElseThrow();
        String head = left.substring(0, last.start());
        head = head.substring(Math.max(head.lastIndexOf('、'), head.lastIndexOf(':')) + 1);
        String gap = left.substring(last.end());
        boolean isSeparate = SEPARATOR.matcher(gap).find();
        if (head.length() <= MAX_HEADING && NO_OBJECT.matcher(head).matches()
                || !isSeparate && Condition.MAJORS.equals(type) && head.contains(MAJOR_WORD)) {
            return Scope.PREFERRED;
        }
        String own = gap.substring(gap.lastIndexOf('、') + 1) + item + right.split("、", 2)[0];
        return isSeparate && (CLOSED.matcher(own).find() || MANDATORY.matcher(own).find())
                ? Scope.REQUIRED : Scope.UNCERTAIN;
    }

    /** 从 position 向一侧取到分句边界，略过其间的括号内容。 */
    private static String outside(String text, int position, int step) {
        StringBuilder found = new StringBuilder();
        int depth = 0;
        for (int i = step < 0 ? position - 1 : position; isNear(text, position, i); i += step) {
            char c = text.charAt(i);
            if (LINE_ENDS.indexOf(c) >= 0 || depth == 0 && CLAUSE_ENDS.indexOf(c) >= 0) {
                break;
            }
            int change = depthChange(c, step);
            if (depth + change < 0) {
                break;
            }
            if (depth == 0 && change == 0) {
                found.append(c);
            }
            depth += change;
        }
        return (step < 0 ? found.reverse() : found).toString();
    }

    /** 包住 position 的括号位置；左侧没有时返回 -1，右侧没有时返回行尾或最远处。 */
    private static int bracket(String text, int position, int step) {
        int depth = 0;
        int i = step < 0 ? position - 1 : position;
        for (; isNear(text, position, i) && LINE_ENDS.indexOf(text.charAt(i)) < 0; i += step) {
            depth += depthChange(text.charAt(i), step);
            if (depth < 0) {
                return i;
            }
        }
        return step < 0 ? -1 : i;
    }

    private static boolean isNear(String text, int position, int i) {
        return i >= 0 && i < text.length() && Math.abs(i - position) <= MAX_DISTANCE;
    }

    private static int depthChange(char c, int step) {
        return OPENING.indexOf(c) >= 0 ? step : CLOSING.indexOf(c) >= 0 ? -step : 0;
    }

    /** 括号内的文字并入所在分句，其中的标点只表示并列。 */
    private static String inline(String text) {
        return text.replaceAll("[()\\[\\]【】]", "").replaceAll("[,;。!?]", "、");
    }

    private static int lastEnd(Pattern words, String text) {
        return words.matcher(text).results().mapToInt(MatchResult::end).max().orElse(0);
    }
}
