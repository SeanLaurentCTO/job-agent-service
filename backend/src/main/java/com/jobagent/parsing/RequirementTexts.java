package com.jobagent.parsing;

import com.jobagent.parsing.RequirementReply.Item;
import com.jobagent.parsing.RequirementReply.RawCondition;
import com.jobagent.parsing.model.Condition;
import com.jobagent.parsing.model.ExtractionResult.JobRow;
import com.jobagent.parsing.model.JobRequirements;
import com.jobagent.parsing.model.ParsePlan;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * 组织发给 AI 的任职要求文字，并核对返回的条件。
 *
 * @author Sean
 * @date 2026/12/25
 */
public final class RequirementTexts {

    /** 可能包含条件的标准字段及其名称 */
    private static final Map<String, String> LABELS = new LinkedHashMap<>();

    static {
        LABELS.put(ParsePlan.FIELD_EDUCATION, "学历");
        LABELS.put(Condition.MAJORS, "专业");
        LABELS.put(Condition.EXPERIENCE, "工作经验");
        LABELS.put(Condition.MAX_AGE, "年龄");
        LABELS.put(Condition.GRADUATE_YEARS, "毕业年份");
        LABELS.put("otherRequirements", "其他要求");
    }

    private RequirementTexts() {
    }

    /** 拼接一个岗位需要拆分的要求文字；没有时返回空字符串。 */
    public static String of(JobRow job) {
        // 学历列已经识别出标准值时不再交给 AI
        return join(job, job.minEducation() != null);
    }

    /** 合并表格中已识别的学历和 AI 拆出的条件。 */
    public static JobRequirements toRequirements(JobRow job, Checked checked) {
        String sourceText = join(job, false);
        List<Condition> conditions = new ArrayList<>();
        if (job.minEducation() != null) {
            conditions.add(ConditionChecker.check(Condition.EDUCATION, job.minEducation(), true,
                    job.fields().get(ParsePlan.FIELD_EDUCATION), sourceText));
        }
        conditions.addAll(checked.conditions());

        RequirementGaps.Reviewed reviewed = RequirementGaps.review(sourceText, conditions);
        List<Condition> supported = reviewed.conditions();
        Set<String> gaps = new LinkedHashSet<>(checked.problems());
        gaps.addAll(checked.ambiguous());
        gaps.addAll(reviewed.problems());
        gaps.addAll(RequirementGaps.missing(sourceText, supported));
        Stream.concat(job.fields().values().stream(), job.raw().values().stream())
                .forEach(text -> gaps.addAll(RequirementGaps.review(text, supported).problems()));

        // 工作权利可能写在没有交给 AI 的列里，例如岗位名称或没有对应字段的列
        List<String> problems = new ArrayList<>(gaps);
        Stream.of(Stream.of(sourceText), job.fields().values().stream(), job.raw().values().stream())
                .flatMap(Function.identity())
                .flatMap(text -> WorkRightsChecker.uncovered(text, supported).stream())
                .map(RequirementTexts::workRightsProblem).distinct()
                .filter(problem -> !problems.contains(problem)).forEach(problems::add);
        if (job.unrecognized().contains(Condition.WORK_RIGHTS)) {
            problems.add("表格中有工作权利相关的内容，但没有识别为条件");
        }
        if (job.unrecognized().contains(RequirementGaps.UNSUPPORTED)) {
            problems.add("有要求无法准确表达，或没有确定属于哪个岗位");
        }
        return new JobRequirements(job, sourceText, supported, List.copyOf(problems));
    }

    private static String workRightsProblem(String sentence) {
        return "提到工作权利，但没有拆成对应的 workRights 条件：" + sentence;
    }

    private static String join(JobRow job, boolean skipEducation) {
        StringBuilder text = new StringBuilder();
        LABELS.forEach((field, label) -> {
            String value = job.fields().get(field);
            if (value != null && !(skipEducation && ParsePlan.FIELD_EDUCATION.equals(field))) {
                // 粘贴的文字没有列名，原样保留
                text.append(job.sheetName() == null ? "" : label + "：").append(value).append('\n');
            }
        });
        return text.toString();
    }

    /** 生成一批文字的请求内容，编号从 1 开始；重试时附上次的问题。 */
    public static String toMessage(List<String> batch, Map<String, Checked> previous) {
        StringBuilder message = new StringBuilder();
        for (int i = 0; i < batch.size(); i++) {
            String text = batch.get(i);
            message.append("<text id=\"").append(i + 1).append("\">\n").append(text).append("</text>\n");
            if (previous.containsKey(text)) {
                message.append("上次的问题：").append(String.join("；", previous.get(text).problems())).append('\n');
            }
        }
        return message.append('\n').toString();
    }

    /** 核对一批返回结果。reply 为 null 表示返回格式错误。 */
    public static Map<String, Checked> check(List<String> batch, RequirementReply reply) {
        List<Item> items = reply == null || reply.items() == null ? List.of() : reply.items();
        Map<String, Checked> results = new LinkedHashMap<>();
        for (int i = 0; i < batch.size(); i++) {
            int id = i + 1;
            String text = batch.get(i);
            results.put(text, items.stream().filter(Objects::nonNull).filter(item -> item.id() == id).findFirst()
                    .map(item -> check(text, item))
                    .orElse(new Checked(List.of(), List.of("没有返回拆分结果"), List.of())));
        }
        return results;
    }

    private static Checked check(String text, Item item) {
        List<Condition> conditions = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        List<String> ambiguous = new ArrayList<>();
        for (RawCondition raw : item.conditions() == null ? List.<RawCondition>of() : item.conditions()) {
            // “有相关经验者优先”没有写年数，模型有时填 0，等于没有限制
            if (raw != null && Condition.EXPERIENCE.equals(raw.type()) && "0".equals(raw.value())) {
                continue;
            }
            Condition condition = raw == null ? null
                    : ConditionChecker.check(raw.type(), raw.value(), raw.required(), raw.evidence(), text);
            if (condition == null && raw != null && ConditionChecker.isAmbiguous(raw.type(), raw.value(),
                    raw.required(), raw.evidence(), text)) {
                ambiguous.add("无法确定是必须还是优先：" + raw.evidence());
            } else if (condition == null) {
                problems.add("类型无效、原文不存在或值与原文不一致：" + raw);
            } else if (!conditions.contains(condition)) {
                conditions.add(condition);
            }
        }
        WorkRightsChecker.uncovered(text, conditions).forEach(s -> problems.add(workRightsProblem(s)));
        return new Checked(List.copyOf(conditions), List.copyOf(problems), List.copyOf(ambiguous));
    }

    /**
     * 一段文字核对后的条件和问题。
     *
     * @param ambiguous 原文本身不明确的条件，重试无法解决
     */
    public record Checked(List<Condition> conditions, List<String> problems, List<String> ambiguous) {

        /** 没有需要拆分的内容 */
        public static final Checked EMPTY = new Checked(List.of(), List.of(), List.of());

        /** 调用模型失败，没有得到任何条件 */
        public static final Checked CALL_FAILED = new Checked(List.of(), List.of("调用模型失败"), List.of());
    }
}
