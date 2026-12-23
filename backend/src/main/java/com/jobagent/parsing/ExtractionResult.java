package com.jobagent.parsing;

import com.jobagent.parsing.ParsePlan.GlobalCondition;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 提取结果和校验报告。
 *
 * @param errors        方案本身的错误，需要修改方案；非空时不提取任何岗位
 * @param reviewReasons 需要人工确认的问题
 */
public record ExtractionResult(
        Status status,
        List<String> errors,
        List<String> reviewReasons,
        List<SheetReport> sheets,
        List<JobRow> jobs,
        List<GlobalCondition> globalConditions) {

    public enum Status { PASSED, NEEDS_REVIEW, REJECTED }

    /**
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
     * @param fields       标准字段的原文
     * @param headcount    无法识别时为空，minEducation 和 deadline 相同
     * @param raw          整行原始内容，键为列字母
     * @param unrecognized 有原文但无法转换的字段
     * @param issues       该行的异常，非空时需要人工确认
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
            List<String> issues) {
    }
}
