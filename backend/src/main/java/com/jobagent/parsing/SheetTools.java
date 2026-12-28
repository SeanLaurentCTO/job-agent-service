package com.jobagent.parsing;

import com.jobagent.parsing.ExcelReader.Preview;
import com.jobagent.parsing.ExcelReader.RowData;
import com.jobagent.parsing.ExcelReader.SheetInfo;
import com.jobagent.parsing.model.ExtractionResult;
import com.jobagent.parsing.model.ExtractionResult.JobRow;
import com.jobagent.parsing.model.ExtractionResult.ReviewReason;
import com.jobagent.parsing.model.ExtractionResult.SheetReport;
import com.jobagent.parsing.model.ExtractionResult.Status;
import com.jobagent.parsing.model.ParsePlan;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * 提供给 AI 的四个工具。每次解析新建一个实例并绑定一份附件，AI 无法指定或访问其他文件。
 *
 * @author Sean
 * @date 2026/12/25
 */
public class SheetTools {

    /** 一次解析最多提交几次方案 */
    static final int MAX_ATTEMPTS = 3;

    /** 预览时单元格的最大长度，超出部分截断以节省 token */
    private static final int MAX_CELL_LENGTH = 200;

    /** 报告中最多列出多少条问题 */
    private static final int MAX_MESSAGES = 40;

    private final ExcelReader reader;
    private final PlanExtractor extractor = new PlanExtractor();
    private int attempts;
    private ExtractionResult result;

    public SheetTools(ExcelReader reader) {
        this.reader = reader;
    }

    @Tool(name = "list_sheets", description = "列出全部子表的名称、行数、列数和是否隐藏")
    public List<SheetInfo> listSheets() {
        return reader.listSheets();
    }

    @Tool(name = "preview_rows", description = "查看子表中指定行的单元格内容，以及与这些行相交的合并区域。每次最多 30 行")
    public Preview previewRows(
            @ToolParam(description = "子表名称，与 list_sheets 返回的完全一致") String sheetName,
            @ToolParam(description = "起始行号，从 1 开始") int startRow,
            @ToolParam(description = "结束行号，包含该行") int endRow,
            @ToolParam(description = "是否返回完整文字。默认超过 200 字会截断，查看 notes 子表时填 true",
                    required = false) Boolean fullText) {
        Preview preview = reader.previewRows(sheetName, startRow, endRow);
        if (Boolean.TRUE.equals(fullText)) {
            return preview;
        }
        List<RowData> rows = preview.rows().stream()
                .map(row -> new RowData(row.rowNo(), truncate(row.cells()))).toList();
        return new Preview(rows, preview.mergedRegions());
    }

    @Tool(name = "submit_plan", description = "提交解析方案。程序会检查方案、提取岗位并返回校验报告。最多提交 3 次")
    public PlanReport submitPlan(@ToolParam(description = "解析方案，必须包含全部子表") ParsePlan plan) {
        if (attempts >= MAX_ATTEMPTS || isPassed()) {
            throw new IllegalStateException(isPassed() ? "方案已通过，无需再提交" : "提交次数已用完，请结束");
        }
        attempts++;
        ExtractionResult current = extractor.extract(reader, plan);
        // 后一次被退回时，保留之前已经提取成功的结果
        if (result == null || result.status() == Status.REJECTED || current.status() != Status.REJECTED) {
            result = current;
        }
        return report(current);
    }

    @Tool(name = "get_report", description = "查看当前采用的校验报告")
    public PlanReport getReport() {
        if (result == null) {
            throw new IllegalStateException("还没有提交过方案");
        }
        return report(result);
    }

    public int attempts() {
        return attempts;
    }

    /** 当前采用的提取结果；AI 没有提交过有效方案时为 null。 */
    public ExtractionResult result() {
        return result;
    }

    private boolean isPassed() {
        return result != null && result.status() == Status.PASSED;
    }

    private PlanReport report(ExtractionResult current) {
        Map<String, Map<String, String>> firstJobs = new LinkedHashMap<>();
        for (JobRow job : current.jobs()) {
            firstJobs.putIfAbsent(job.sheetName(), truncate(job.fields()));
        }
        return new PlanReport(current.status(), MAX_ATTEMPTS - attempts,
                current.errors().stream().limit(MAX_MESSAGES).toList(),
                current.reviewReasons().stream().map(ReviewReason::message).limit(MAX_MESSAGES).toList(),
                current.sheets(), firstJobs);
    }

    private Map<String, String> truncate(Map<String, String> cells) {
        Map<String, String> truncated = new LinkedHashMap<>();
        cells.forEach((key, text) -> truncated.put(key, text.length() <= MAX_CELL_LENGTH ? text
                : text.substring(0, MAX_CELL_LENGTH) + "…（共 " + text.length() + " 字）"));
        return truncated;
    }

    /**
     * 返回给 AI 的校验报告，不含全部岗位，只附每个子表的第一个岗位供核对。
     *
     * @param remainingAttempts 剩余提交次数
     * @param firstJobs         子表名到第一个岗位的标准字段
     */
    public record PlanReport(
            Status status,
            int remainingAttempts,
            List<String> errors,
            List<String> reviewReasons,
            List<SheetReport> sheets,
            Map<String, Map<String, String>> firstJobs) {
    }
}
