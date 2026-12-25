package com.jobagent.parsing.model;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AI 提交的解析方案。只描述表格结构，岗位数据由 PlanExtractor 提取。
 *
 * @author Sean
 * @date 2026/12/23
 */
public record ParsePlan(List<SheetPlan> sheets) {

    /** 允许的子表分类 */
    public static final Set<String> ROLES = Set.of("jobs", "notes", "lookup", "form", "ignore");

    /** 允许的标准字段 */
    public static final Set<String> FIELDS = Set.of(
            "employer", "title", "locations", "headcount", "education", "majors", "experience",
            "maxAge", "graduateYears", "deadline", "applyMethod", "otherRequirements");

    /** constants 唯一允许的值：引用子表名。不接受写死的文字，防止编造。 */
    public static final String SHEET_NAME = "$SHEET_NAME";

    public ParsePlan {
        sheets = sheets == null ? List.of() : sheets;
    }

    /**
     * 单个子表的解析方案。
     *
     * @param columns   列字母到标准字段；多列对应同一字段时按列顺序用换行连接
     * @param skipRows  数据区内不是岗位的非空行，如合计、备注
     * @param reason    role 为 ignore 时必填
     */
    public record SheetPlan(
            String name,
            String role,
            List<Integer> headerRows,
            Integer dataStartRow,
            List<String> fillDownColumns,
            Map<String, String> columns,
            Map<String, String> constants,
            List<SkipRow> skipRows,
            List<GlobalCondition> globalConditions,
            String reason) {

        public SheetPlan {
            headerRows = headerRows == null ? List.of() : headerRows;
            fillDownColumns = fillDownColumns == null ? List.of() : fillDownColumns;
            columns = columns == null ? Map.of() : columns;
            constants = constants == null ? Map.of() : constants;
            skipRows = skipRows == null ? List.of() : skipRows;
            globalConditions = globalConditions == null ? List.of() : globalConditions;
        }
    }

    /** 需要跳过的行及原因。 */
    public record SkipRow(int row, String reason) {
    }

    /** 适用于全部岗位的条件，必须附原文。 */
    public record GlobalCondition(String field, Object value, Evidence evidence) {
    }

    /** 原文所在的单元格（如 A5）和原文片段。 */
    public record Evidence(String cell, String text) {
    }
}
