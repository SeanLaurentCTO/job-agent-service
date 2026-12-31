package com.jobagent.parsing.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 提取结果和校验报告。
 *
 * @param errors        方案本身的错误，需要修改方案；非空时不提取任何岗位
 * @param reviewReasons 需要人工确认的问题
 * @param globalConditions 适用于全部岗位的条件，已核对原文
 * @author Sean
 * @date 2026/12/23
 */
public record ExtractionResult(
        Status status,
        List<String> errors,
        List<ReviewReason> reviewReasons,
        List<SheetReport> sheets,
        List<JobRow> jobs,
        List<Condition> globalConditions) {

    /**
     * 一个需要人工确认的问题。
     *
     * @param message 中文说明，返回给 AI 用于修改方案
     * @param notice  英文说明，展示给用户
     */
    public record ReviewReason(String message, String notice) {
    }

    /** 校验结论。 */
    public enum Status {
        /** 通过，可以入库 */
        PASSED,
        /** 已提取，但需要人工确认 */
        NEEDS_REVIEW,
        /** 方案有误，没有提取任何岗位 */
        REJECTED
    }

    /**
     * 单个子表的提取统计。
     *
     * @param rowsAboveHeader 表头之前的非空行，通常是标题
     * @param unmappedColumns 有数据但没有对应标准字段的列，内容保留在 raw 中
     * @param emptyCounts     各标准字段为空的行数
     */
    public record SheetReport(
            String name,
            int nonEmptyRows,
            int extractedRows,
            int skippedRows,
            List<Integer> rowsAboveHeader,
            List<String> unmappedColumns,
            Map<String, Integer> emptyCounts) {
    }

    /**
     * 从表格中提取的一行岗位。
     *
     * @param fields       标准字段的原文
     * @param headcount    无法识别时为空，minEducation 和 deadline 相同
     * @param raw          整行原始内容，键为列字母
     * @param unrecognized 有原文但无法转换的字段
     * @param issues       该行的异常，非空时需要人工确认
     * @param sharedMinAges 岗位行以外、适用于该岗位的文字写明的年龄下限
     */
    public record JobRow(
            String sheetName,
            int rowNo,
            Map<String, String> fields,
            Integer headcount,
            String minEducation,
            LocalDate deadline,
            Map<String, String> raw,
            List<String> unrecognized,
            List<String> issues,
            Set<Integer> sharedMinAges) {
    }
}
