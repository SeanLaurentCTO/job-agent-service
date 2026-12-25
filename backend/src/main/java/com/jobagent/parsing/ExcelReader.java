package com.jobagent.parsing;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;

/**
 * 只读访问 .xls 和 .xlsx。对外的行号从 1 开始，列用字母表示，与 Excel 显示一致。非线程安全。
 *
 * @author Sean
 * @date 2026/12/23
 */
public class ExcelReader implements AutoCloseable {

    static final int MAX_PREVIEW_ROWS = 30;

    private final Workbook workbook;
    private final DataFormatter formatter = new DataFormatter(Locale.CHINA);

    public ExcelReader(File file) throws IOException {
        workbook = WorkbookFactory.create(file, null, true);
        // 公式取文件中保存的结果，不重新计算
        formatter.setUseCachedValuesForFormulaCells(true);
        // Excel 默认短日期在 POI 中按美式显示（12/31/26），容易误读
        formatter.addFormat("m/d/yy", new SimpleDateFormat("yyyy/M/d"));
    }

    public List<SheetInfo> listSheets() {
        List<SheetInfo> sheets = new ArrayList<>();
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet sheet = workbook.getSheetAt(i);
            int columns = 0;
            for (Row row : sheet) {
                columns = Math.max(columns, row.getLastCellNum());
            }
            boolean hidden = workbook.isSheetHidden(i) || workbook.isSheetVeryHidden(i);
            sheets.add(new SheetInfo(sheet.getSheetName(), sheet.getLastRowNum() + 1, columns, hidden));
        }
        return sheets;
    }

    /** 读取 startRow 到 endRow（含两端）。空行也会返回，其 cells 为空；超出表尾的行不返回。 */
    public Preview previewRows(String sheetName, int startRow, int endRow) {
        Sheet sheet = workbook.getSheet(sheetName);
        if (sheet == null) {
            throw new IllegalArgumentException("子表不存在：" + sheetName);
        }
        if (startRow < 1 || endRow < startRow || endRow - startRow >= MAX_PREVIEW_ROWS) {
            throw new IllegalArgumentException(
                    "行范围无效：" + startRow + "-" + endRow + "，行号从 1 开始，每次最多 " + MAX_PREVIEW_ROWS + " 行");
        }

        List<RowData> rows = new ArrayList<>();
        int lastRow = Math.min(endRow, sheet.getLastRowNum() + 1);
        for (int rowNo = startRow; rowNo <= lastRow; rowNo++) {
            rows.add(new RowData(rowNo, readCells(sheet.getRow(rowNo - 1))));
        }

        List<String> mergedRegions = sheet.getMergedRegions().stream()
                .filter(r -> r.getFirstRow() < endRow && r.getLastRow() >= startRow - 1)
                .map(CellRangeAddress::formatAsString)
                .toList();
        return new Preview(rows, mergedRegions);
    }

    /** 读取整个子表的非空行，键为行号，按行号升序。 */
    SortedMap<Integer, Map<String, String>> readNonEmptyRows(String sheetName) {
        SortedMap<Integer, Map<String, String>> rows = new TreeMap<>();
        for (Row row : workbook.getSheet(sheetName)) {
            Map<String, String> cells = readCells(row);
            if (!cells.isEmpty()) {
                rows.put(row.getRowNum() + 1, cells);
            }
        }
        return rows;
    }

    List<CellRangeAddress> mergedRegions(String sheetName) {
        return workbook.getSheet(sheetName).getMergedRegions();
    }

    private Map<String, String> readCells(Row row) {
        Map<String, String> cells = new LinkedHashMap<>();
        if (row != null) {
            for (Cell cell : row) {
                String text = formatter.formatCellValue(cell).strip();
                if (!text.isEmpty()) {
                    cells.put(CellReference.convertNumToColString(cell.getColumnIndex()), text);
                }
            }
        }
        return cells;
    }

    @Override
    public void close() throws IOException {
        workbook.close();
    }

    /** rowCount 和 columnCount 是最后一个已使用的行号和列号，中间可能有空行。 */
    public record SheetInfo(String name, int rowCount, int columnCount, boolean hidden) {
    }

    /** cells 的键为列字母，只含非空单元格；合并区域的值只出现在左上角。 */
    public record RowData(int rowNo, Map<String, String> cells) {
    }

    /** mergedRegions 形如 A1:B2，包含与预览范围相交的全部合并区域。 */
    public record Preview(List<RowData> rows, List<String> mergedRegions) {
    }
}
