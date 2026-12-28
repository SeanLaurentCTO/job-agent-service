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

    /** 子表分类：岗位数据 */
    public static final String ROLE_JOBS = "jobs";

    /** 子表分类：填表说明、通用条件 */
    public static final String ROLE_NOTES = "notes";

    /** 子表分类：代码表、下拉选项等对照数据 */
    public static final String ROLE_LOOKUP = "lookup";

    /** 子表分类：报名表模板 */
    public static final String ROLE_FORM = "form";

    /** 子表分类：空表或无关内容 */
    public static final String ROLE_IGNORE = "ignore";

    /** 允许的子表分类 */
    public static final Set<String> ROLES = Set.of(ROLE_JOBS, ROLE_NOTES, ROLE_LOOKUP, ROLE_FORM, ROLE_IGNORE);

    /** 标准字段：岗位名称 */
    public static final String FIELD_TITLE = "title";

    /** 标准字段：招聘人数 */
    public static final String FIELD_HEADCOUNT = "headcount";

    /** 标准字段：学历要求 */
    public static final String FIELD_EDUCATION = "education";

    /** 标准字段：截止时间 */
    public static final String FIELD_DEADLINE = "deadline";

    /** 标准字段：用人单位 */
    public static final String FIELD_EMPLOYER = "employer";

    /** 标准字段：工作地点 */
    public static final String FIELD_LOCATIONS = "locations";

    /** 允许的标准字段 */
    public static final Set<String> FIELDS = Set.of(
            FIELD_TITLE, FIELD_HEADCOUNT, FIELD_EDUCATION, FIELD_DEADLINE,
            FIELD_EMPLOYER, FIELD_LOCATIONS, "majors", "experience",
            "maxAge", "graduateYears", "applyMethod", "otherRequirements");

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
