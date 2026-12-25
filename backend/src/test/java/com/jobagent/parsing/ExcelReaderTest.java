package com.jobagent.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.jobagent.parsing.ExcelReader.RowData;
import com.jobagent.parsing.ExcelReader.SheetInfo;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.SheetVisibility;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Excel 读取测试，.xls 和 .xlsx 各验证一遍。
 *
 * @author Sean
 * @date 2026/12/23
 */
class ExcelReaderTest {

    @TempDir
    Path dir;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void listsAllSheetsIncludingHidden(boolean xlsx) throws IOException {
        try (ExcelReader reader = new ExcelReader(sample(xlsx))) {
            assertThat(reader.listSheets()).containsExactly(
                    new SheetInfo("南京公司", 40, 4, false),
                    new SheetInfo("隐藏", 0, 0, true),
                    new SheetInfo("深度隐藏", 0, 0, true));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void previewsRowsWithExcelNumbering(boolean xlsx) throws IOException {
        try (ExcelReader reader = new ExcelReader(sample(xlsx))) {
            var preview = reader.previewRows("南京公司", 1, 5);

            assertThat(preview.rows()).containsExactly(
                    new RowData(1, Map.of("A", "2027 校园招聘岗位表")),
                    new RowData(2, Map.of("A", "部门", "B", "岗位", "C", "人数", "D", "截止日期")),
                    new RowData(3, Map.of("A", "研发部", "B", "Java 开发", "C", "3", "D", "2026/12/31")),
                    new RowData(4, Map.of("B", "测试", "C", "6")),
                    new RowData(5, Map.of()));
            assertThat(preview.mergedRegions()).containsExactlyInAnyOrder("A1:D1", "A3:A4");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void clipsToSheetEndAndReportsOnlyIntersectingMerges(boolean xlsx) throws IOException {
        try (ExcelReader reader = new ExcelReader(sample(xlsx))) {
            var middle = reader.previewRows("南京公司", 4, 4);
            assertThat(middle.mergedRegions()).containsExactly("A3:A4");

            var end = reader.previewRows("南京公司", 40, 69);
            assertThat(end.rows()).containsExactly(new RowData(40, Map.of("A", "合计")));
            assertThat(end.mergedRegions()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rejectsInvalidRequests(boolean xlsx) throws IOException {
        try (ExcelReader reader = new ExcelReader(sample(xlsx))) {
            assertThatIllegalArgumentException().isThrownBy(() -> reader.previewRows("不存在", 1, 1));
            assertThatIllegalArgumentException().isThrownBy(() -> reader.previewRows("南京公司", 0, 1));
            assertThatIllegalArgumentException().isThrownBy(() -> reader.previewRows("南京公司", 5, 4));
            assertThatIllegalArgumentException().isThrownBy(() -> reader.previewRows("南京公司", 1, 31));
        }
    }

    private File sample(boolean xlsx) throws IOException {
        File file = dir.resolve(xlsx ? "jobs.xlsx" : "jobs.xls").toFile();
        try (Workbook workbook = WorkbookFactory.create(xlsx); var out = new FileOutputStream(file)) {
            Sheet sheet = workbook.createSheet("南京公司");
            sheet.createRow(0).createCell(0).setCellValue("2027 校园招聘岗位表");
            sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, 3));

            Row header = sheet.createRow(1);
            String[] titles = {"部门", "岗位", "人数", "截止日期"};
            for (int i = 0; i < titles.length; i++) {
                header.createCell(i).setCellValue(titles[i]);
            }

            Row first = sheet.createRow(2);
            first.createCell(0).setCellValue("研发部");
            first.createCell(1).setCellValue(" Java 开发 ");
            first.createCell(2).setCellValue(3);
            Cell deadline = first.createCell(3);
            deadline.setCellValue(LocalDate.of(2026, 12, 31));
            CellStyle shortDate = workbook.createCellStyle();
            shortDate.setDataFormat((short) 14);
            deadline.setCellStyle(shortDate);
            sheet.addMergedRegion(new CellRangeAddress(2, 3, 0, 0));

            Row second = sheet.createRow(3);
            second.createCell(1).setCellValue("测试");
            Cell formula = second.createCell(2);
            formula.setCellFormula("C3*2");
            workbook.getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(formula);

            sheet.createRow(39).createCell(0).setCellValue("合计");

            workbook.createSheet("隐藏");
            workbook.setSheetVisibility(1, SheetVisibility.HIDDEN);
            workbook.createSheet("深度隐藏");
            workbook.setSheetVisibility(2, SheetVisibility.VERY_HIDDEN);
            workbook.write(out);
        }
        return file;
    }
}
