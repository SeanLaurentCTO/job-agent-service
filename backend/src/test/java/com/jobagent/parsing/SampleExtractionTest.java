package com.jobagent.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import com.jobagent.parsing.ExcelReader.SheetInfo;
import com.jobagent.parsing.model.ExtractionResult;
import com.jobagent.parsing.model.ExtractionResult.JobRow;
import com.jobagent.parsing.model.ParsePlan;
import com.jobagent.parsing.model.ParsePlan.SheetPlan;
import com.jobagent.parsing.model.ParsePlan.SkipRow;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import tools.jackson.databind.json.JsonMapper;

/**
 * 用真实岗位表验证提取：把人工标注转成解析方案，再与标注比对，不经过 AI。
 * 样本在项目根目录的 samples 下，不进 Git；没有样本时不产生测试。
 *
 * @author Sean
 * @date 2026/12/25
 */
class SampleExtractionTest {

    static final File SAMPLES = new File("../samples");

    @TestFactory
    Stream<DynamicTest> extractsAnnotatedRows() {
        File[] files = new File(SAMPLES, "expected").listFiles((dir, name) -> name.endsWith(".json"));
        return files == null ? Stream.empty()
                : Stream.of(files).sorted().map(file -> dynamicTest(file.getName(), () -> verify(file)));
    }

    private void verify(File file) throws IOException {
        Expected expected = JsonMapper.shared().readValue(file, Expected.class);
        try (ExcelReader reader = new ExcelReader(workbook(expected))) {
            ExtractionResult result = new PlanExtractor().extract(reader, toPlan(expected, reader));
            assertThat(result.errors()).isEmpty();
            System.out.printf("[样本] %s %s 岗位 %d %s%n",
                    expected.file(), result.status(), result.jobs().size(), result.reviewReasons());

            Map<String, Boolean> hidden = reader.listSheets().stream()
                    .collect(Collectors.toMap(SheetInfo::name, SheetInfo::hidden));
            SoftAssertions softly = new SoftAssertions();
            for (ExpectedSheet sheet : expected.sheets()) {
                softly.assertThat(hidden.get(sheet.name())).as("%s 是否隐藏", sheet.name()).isEqualTo(sheet.hidden());
                compare(sheet, result, softly);
            }
            softly.assertAll();
        }
    }

    private void compare(ExpectedSheet sheet, ExtractionResult result, SoftAssertions softly) {
        Map<Integer, JobRow> jobs = new LinkedHashMap<>();
        result.jobs().stream().filter(job -> job.sheetName().equals(sheet.name()))
                .forEach(job -> jobs.put(job.rowNo(), job));
        // 隐藏子表按规则不提取，转人工确认
        List<Integer> jobRows = sheet.hidden() ? List.of() : orEmpty(sheet.jobRows());
        softly.assertThat(jobs.keySet()).as("%s 岗位行号", sheet.name()).containsExactlyElementsOf(jobRows);
        for (SampleRow sample : orEmpty(sheet.sampleRows())) {
            if (jobs.containsKey(sample.row())) {
                softly.assertThat(jobs.get(sample.row()).fields()).as("%s 第 %d 行", sheet.name(), sample.row())
                        .isEqualTo(strip(sample.fields()));
            }
        }
    }

    static ParsePlan toPlan(Expected expected, ExcelReader reader) {
        List<SheetPlan> sheets = new ArrayList<>();
        for (ExpectedSheet sheet : expected.sheets()) {
            Integer dataStartRow = orEmpty(sheet.headerRows()).isEmpty() ? null
                    : Collections.max(sheet.headerRows()) + 1;
            // 标注把空行也列为跳过行，方案只需要写明非空行
            var rows = reader.readNonEmptyRows(sheet.name());
            List<SkipRow> skipRows = orEmpty(sheet.skippedRows()).stream()
                    .filter(skip -> rows.containsKey(skip.row())).toList();
            List<String> fillDown = sheet.columns() == null ? List.of() : List.copyOf(sheet.columns().keySet());
            sheets.add(new SheetPlan(sheet.name(), sheet.role(), sheet.headerRows(), dataStartRow, fillDown,
                    sheet.columns(), null, skipRows, null, "标注为 " + sheet.role()));
        }
        return new ParsePlan(sheets);
    }

    /** 样本按编号首字母分目录存放。 */
    static File workbook(Expected expected) {
        return new File(SAMPLES, expected.file().charAt(0) + "/" + expected.file());
    }

    static Map<String, String> strip(Map<String, String> fields) {
        return fields.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().strip()));
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }

    record Expected(String file, List<ExpectedSheet> sheets) {
    }

    record ExpectedSheet(String name, boolean hidden, String role, List<Integer> headerRows,
            List<Integer> jobRows, List<SkipRow> skippedRows, Map<String, String> columns,
            List<SampleRow> sampleRows) {
    }

    record SampleRow(int row, Map<String, String> fields) {
    }
}
