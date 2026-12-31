package com.jobagent.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.parsing.model.Condition;
import com.jobagent.parsing.model.ExtractionResult;
import com.jobagent.parsing.model.ExtractionResult.JobRow;
import com.jobagent.parsing.model.ExtractionResult.ReviewReason;
import com.jobagent.parsing.model.ExtractionResult.SheetReport;
import com.jobagent.parsing.model.ExtractionResult.Status;
import com.jobagent.parsing.model.ParsePlan;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/**
 * 方案检查与岗位提取测试。
 *
 * @author Sean
 * @date 2026/12/23
 */
class PlanExtractorTest {

    private static final String PLAN = """
            {"sheets": [
              {"name": "南京公司", "role": "jobs", "headerRows": [2, 3], "dataStartRow": 4,
               "fillDownColumns": ["A"],
               "columns": {"B": "title", "C": "education", "D": "headcount", "E": "deadline"},
               "constants": {"employer": "$SHEET_NAME"},
               "skipRows": [{"row": 9, "reason": "合计行"}]},
              {"name": "填表说明", "role": "notes", "globalConditions": [
                {"field": "maxAge", "value": 35, "evidence": {"cell": "A1", "text": "年龄不超过35周岁"}}]}
            ]}""";

    @TempDir
    Path dir;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void extractsEveryRowWithSourcePosition(boolean xlsx) throws IOException {
        ExtractionResult result = run(xlsx, PLAN, "6");

        assertThat(result.errors()).isEmpty();
        assertThat(result.reviewReasons()).isEmpty();
        assertThat(result.status()).isEqualTo(Status.PASSED);
        assertThat(result.jobs()).extracting(JobRow::rowNo).containsExactly(4, 5, 7, 8);
        assertThat(result.globalConditions())
                .containsExactly(new Condition(Condition.MAX_AGE, "35", true, false, "年龄不超过35周岁"));

        JobRow first = result.jobs().get(0);
        assertThat(first.fields()).containsEntry("employer", "南京公司").containsEntry("title", "Java 开发");
        assertThat(first.headcount()).isEqualTo(3);
        assertThat(first.minEducation()).isEqualTo("BACHELOR");
        assertThat(first.deadline()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(first.raw()).containsEntry("F", "需出差");

        assertThat(result.sheets()).containsExactly(new SheetReport("南京公司", 5, 4, 1, List.of(1),
                List.of("A", "F"), Map.of("title", 0, "education", 2, "headcount", 1, "deadline", 3)));
    }

    @Test
    void fillsOnlyMergedCells() throws IOException {
        String plan = PLAN.replace("\"columns\": {", "\"columns\": {\"A\": \"locations\", ");
        List<JobRow> jobs = run(true, plan, "6").jobs();

        assertThat(jobs).extracting(job -> job.fields().get("locations"))
                .containsExactly("南京", "南京", "苏州", null);
        // raw 保留填充前的样子
        assertThat(jobs.get(1).raw()).doesNotContainKey("A");
    }

    @Test
    void joinsColumnsMappedToTheSameField() throws IOException {
        String plan = PLAN.replace("\"E\": \"deadline\"", "\"F\": \"otherRequirements\", \"E\": \"otherRequirements\"");
        assertThat(run(true, plan, "6").jobs().get(0).fields())
                .containsEntry("otherRequirements", "2026-12-31\n需出差");
    }

    @Test
    void keepsUnrecognizedTextAndSkipsTotalCheck() throws IOException {
        // C 列当作人数，内容是学历文字，无法识别
        String plan = PLAN.replace("\"C\": \"education\", \"D\": \"headcount\"", "\"C\": \"headcount\"");
        ExtractionResult result = run(true, plan, "6");
        assertThat(result.status()).isEqualTo(Status.PASSED);
        assertThat(result.jobs().get(0).headcount()).isNull();
        assertThat(result.jobs().get(0).fields()).containsEntry("headcount", "本科及以上");
        assertThat(result.jobs().get(0).unrecognized()).containsExactly("headcount");
    }

    @Test
    void sendsSuspiciousResultsToReview() throws IOException {
        assertReview(run(true, PLAN, "99"), "合计为 99");
        assertReview(run(true, PLAN.replace("{\"row\": 9, \"reason\": \"合计行\"}", ""), "6"), "疑似合计、备注或重复表头");
        assertReview(run(true, PLAN.replace("{\"row\": 9,", "{\"row\": 8, \"reason\": \"x\"}, {\"row\": 9,"), "6"),
                "看起来是岗位");
        assertReview(run(true, PLAN.replace("\"B\": \"title\"", "\"F\": \"title\""), "6"), "岗位名称为空");
        assertReview(run(true, """
                {"sheets": [{"name": "南京公司", "role": "form"}, {"name": "填表说明", "role": "notes"}]}""", "6"),
                "没有提取到任何岗位");
    }

    @Test
    void recognizesRepeatedHeaders() throws IOException {
        File file = dir.resolve("sections.xlsx").toFile();
        try (Workbook workbook = WorkbookFactory.create(true); var out = new FileOutputStream(file)) {
            Sheet sheet = workbook.createSheet("岗位");
            write(sheet, 1, "单位", "岗位名称");
            write(sheet, 2, "甲公司", "会计");
            write(sheet, 3, "单位", "岗位 名称");
            write(sheet, 4, "乙公司", "出纳");
            workbook.write(out);
        }
        String plan = """
                {"sheets": [{"name": "岗位", "role": "jobs", "headerRows": [1], "dataStartRow": 2,
                  "columns": {"B": "title"}, "skipRows": [{"row": 3, "reason": "重复表头"}]}]}""";

        ExtractionResult skipped = run(file, plan);
        assertThat(skipped.status()).isEqualTo(Status.PASSED);
        assertThat(skipped.jobs()).extracting(JobRow::rowNo).containsExactly(2, 4);

        // 没有写明跳过时，不能把表头当作岗位直接通过
        assertReview(run(file, plan.replace("{\"row\": 3, \"reason\": \"重复表头\"}", "")), "重复表头");
    }

    @Test
    void doesNotExtractHiddenSheets() throws IOException {
        File file = sample(true, "6");
        File hidden = dir.resolve("hidden.xlsx").toFile();
        try (Workbook workbook = WorkbookFactory.create(file); var out = new FileOutputStream(hidden)) {
            workbook.setActiveSheet(1);
            workbook.setSheetHidden(0, true);
            workbook.write(out);
        }
        ExtractionResult result = run(hidden, PLAN);
        assertThat(result.jobs()).isEmpty();
        assertReview(result, "隐藏子表有内容");

        // 隐藏的对照表不影响岗位，不单独要求人工确认
        String lookup = """
                {"sheets": [{"name": "南京公司", "role": "lookup"}, {"name": "填表说明", "role": "notes"}]}""";
        assertThat(run(hidden, lookup).reviewReasons()).extracting(ReviewReason::message)
                .containsExactly("没有提取到任何岗位");
    }

    @Test
    void marksJobsWhenWorkRightsAppearOutsideTheirText() throws IOException {
        String plan = """
                {"sheets": [{"name": "岗位", "role": "jobs", "headerRows": [2], "dataStartRow": 3,
                  "columns": {"A": "title", "B": "otherRequirements"}, "skipRows": [{"row": 5, "reason": "备注"}]}]}""";
        assertThat(marked("岗位表", "要求", "会计", "备注：无", plan)).containsExactly(false, false);
        assertThat(marked("须为澳大利亚公民", "要求", "会计", "备注：无", plan)).containsExactly(true, true);
        assertThat(marked("岗位表", "要求", "会计", "备注：不提供签证担保", plan)).containsExactly(true, true);
        // 表头写明工作权利，内容却只有“是”
        assertThat(marked("岗位表", "是否公民", "是", "备注：无", plan)).containsExactly(true, true);
        // 内容本身写清楚时由条件拆分处理
        assertThat(marked("岗位表", "工作权利", "须为公民", "备注：无", plan)).containsExactly(false, true);
        // 该列没有对应字段
        assertThat(marked("岗位表", "工作权利", "须为公民", "备注：无",
                plan.replace(", \"B\": \"otherRequirements\"", ""))).containsExactly(true, true);
    }

    @Test
    void extractsWorkRightsFromNotes() throws IOException {
        String citizen = PLAN.replace("}}]}\n", "}}, {\"field\": \"workRights\", \"value\": \"CITIZEN\", "
                + "\"evidence\": {\"cell\": \"A2\", \"text\": \"须为澳大利亚公民\"}}]}\n");
        assertThat(citizen).isNotEqualTo(PLAN);
        File file = dir.resolve("notes.xlsx").toFile();
        for (String note : List.of("须为澳大利亚公民", "须为澳大利亚公民或永久居民")) {
            try (Workbook workbook = WorkbookFactory.create(sample(true, "6")); var out = new FileOutputStream(file)) {
                write(workbook.getSheet("填表说明"), 2, note);
                workbook.write(out);
            }
            ExtractionResult result = run(file, citizen);
            boolean exact = note.endsWith("公民");
            // 归类不一致时不退回方案，但全部岗位都要标记
            assertThat(result.status()).isEqualTo(Status.PASSED);
            assertThat(result.globalConditions()).hasSize(exact ? 2 : 1);
            assertThat(result.jobs()).allSatisfy(job -> assertThat(
                    job.unrecognized().contains(Condition.WORK_RIGHTS)).isEqualTo(!exact));
        }
    }

    /** 两个岗位是否被标记为工作权利不明确。第二个岗位的 B 列为空。 */
    private List<Boolean> marked(String title, String header, String text, String note, String plan)
            throws IOException {
        File file = dir.resolve("rights.xlsx").toFile();
        try (Workbook workbook = WorkbookFactory.create(true); var out = new FileOutputStream(file)) {
            Sheet sheet = workbook.createSheet("岗位");
            write(sheet, 1, title);
            write(sheet, 2, "岗位名称", header);
            write(sheet, 3, "会计", text);
            write(sheet, 4, "出纳");
            write(sheet, 5, note);
            workbook.write(out);
        }
        return run(file, plan).jobs().stream()
                .map(job -> job.unrecognized().contains(Condition.WORK_RIGHTS)).toList();
    }

    /** 岗位表标题中的下限只适用于该表，说明子表的适用于全部岗位；岗位行自己的下限不影响其他岗位。 */
    @Test
    void marksJobsWhenGlobalPreferenceIsAmbiguous() throws IOException {
        for (String note : List.of("本科及以上学历、有经验者优先", "本科及以上学历（有经验者优先）")) {
            File file = dir.resolve("note.xlsx").toFile();
            try (Workbook workbook = WorkbookFactory.create(true);
                    FileOutputStream out = new FileOutputStream(file)) {
                Sheet jobs = workbook.createSheet("岗位");
                write(jobs, 1, "岗位名称");
                write(jobs, 2, "会计");
                write(workbook.createSheet("说明"), 1, note);
                workbook.write(out);
            }
            ExtractionResult result = run(file, """
                    {"sheets": [
                      {"name": "岗位", "role": "jobs", "headerRows": [1], "dataStartRow": 2, "columns": {"A": "title"}},
                      {"name": "说明", "role": "notes", "globalConditions": [
                        {"field": "education", "value": "BACHELOR",
                         "evidence": {"cell": "A1", "text": "本科及以上学历"}}]}]}""");
            boolean isClear = note.contains("（");
            // 修改方案解决不了，因此不退回，只标记岗位
            assertThat(result.errors()).isEmpty();
            assertThat(result.globalConditions()).hasSize(isClear ? 1 : 0);
            assertThat(result.jobs()).hasSize(1).allMatch(job ->
                    job.unrecognized().contains(RequirementGaps.UNSUPPORTED) != isClear);
        }
    }

    @Test
    void sharesMinimumAgeWithTheRightJobs() throws IOException {
        File file = dir.resolve("ages.xlsx").toFile();
        try (Workbook workbook = WorkbookFactory.create(true); var out = new FileOutputStream(file)) {
            for (String name : List.of("甲", "乙")) {
                Sheet sheet = workbook.createSheet(name);
                write(sheet, 1, name.equals("甲") ? "应聘者须年满20周岁" : "岗位表");
                write(sheet, 2, "岗位名称", "要求");
                write(sheet, 3, "会计", "年满25周岁");
                write(sheet, 4, "出纳");
            }
            write(workbook.createSheet("说明"), 1, "年满18周岁");
            write(workbook.createSheet("报名表"), 1, "年满22周岁");
            workbook.write(out);
        }
        String jobs = "{\"name\": \"%s\", \"role\": \"jobs\", \"headerRows\": [2], \"dataStartRow\": 3, "
                + "\"columns\": {\"A\": \"title\", \"B\": \"otherRequirements\"}},";
        ExtractionResult result = run(file, "{\"sheets\": [" + jobs.formatted("甲") + jobs.formatted("乙")
                + "{\"name\": \"说明\", \"role\": \"notes\"}, {\"name\": \"报名表\", \"role\": \"form\"}]}");
        assertThat(result.errors()).isEmpty();
        assertThat(result.jobs()).extracting(JobRow::sharedMinAges)
                .containsExactly(Set.of(18, 20), Set.of(18, 20), Set.of(18), Set.of(18));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "\"name\": \"填表说明\"      | \"name\": \"不存在\"        | 子表没有分类：填表说明",
        "\"name\": \"填表说明\"      | \"name\": \"南京公司\"      | 子表重复",
        "\"role\": \"notes\"         | \"role\": \"other\"         | role 无效",
        "\"role\": \"notes\"         | \"role\": \"ignore\"        | 必须写明 reason",
        "\"dataStartRow\": 4         | \"dataStartRow\": 5         | dataStartRow 必须是",
        "\"B\": \"title\"            | \"B\": \"majors\"           | 缺少 title",
        "\"B\": \"title\"            | \"B\": \"title\", \"Z\": \"majors\" | 列不存在：Z",
        "\"education\"               | \"salary\"                  | 字段无效：salary",
        "\"employer\": \"$SHEET_NAME\" | \"employer\": \"编造公司\" | constants 的值只能是",
        "\"row\": 9                  | \"row\": 6                  | skipRows 不是数据区内的非空行",
        "年龄不超过35周岁            | 年龄不超过30周岁            | 原文在对应单元格中不存在",
        "\"value\": 35               | \"value\": 30               | value 与原文不一致"})
    void rejectsInvalidPlans(String from, String to, String expectedError) throws IOException {
        assertThat(PLAN).contains(from);
        ExtractionResult result = run(true, PLAN.replace(from, to), "6");
        assertThat(result.status()).isEqualTo(Status.REJECTED);
        assertThat(result.jobs()).isEmpty();
        assertThat(result.errors()).anyMatch(e -> e.contains(expectedError));
    }

    private void assertReview(ExtractionResult result, String reason) {
        assertThat(result.status()).isEqualTo(Status.NEEDS_REVIEW);
        assertThat(result.reviewReasons()).anyMatch(r -> r.message().contains(reason));
    }

    private ExtractionResult run(boolean xlsx, String plan, String total) throws IOException {
        return run(sample(xlsx, total), plan);
    }

    private ExtractionResult run(File file, String plan) throws IOException {
        try (ExcelReader reader = new ExcelReader(file)) {
            return new PlanExtractor().extract(reader, JsonMapper.shared().readValue(plan, ParsePlan.class));
        }
    }

    /** 第 6 行为空行；第 4-5 行的 A 列合并；第 8 行的 A 列是普通空单元格。 */
    private File sample(boolean xlsx, String total) throws IOException {
        File file = dir.resolve(xlsx ? "jobs.xlsx" : "jobs.xls").toFile();
        try (Workbook workbook = WorkbookFactory.create(xlsx); var out = new FileOutputStream(file)) {
            Sheet jobs = workbook.createSheet("南京公司");
            write(jobs, 1, "2027 校园招聘岗位表");
            write(jobs, 2, "地点", "岗位", "要求", null, null, "备注");
            write(jobs, 3, null, null, "学历", "人数", "截止日期");
            write(jobs, 4, "南京", "Java 开发", "本科及以上", "3", "2026-12-31", "需出差");
            write(jobs, 5, null, "测试", "硕士研究生", "2");
            write(jobs, 7, "苏州", "运维", null, "1");
            write(jobs, 8, null, "行政");
            write(jobs, 9, "合 计", null, null, total);
            jobs.addMergedRegion(new CellRangeAddress(3, 4, 0, 0));
            write(workbook.createSheet("填表说明"), 1, "1. 年龄不超过35周岁；2. 身体健康");
            workbook.write(out);
        }
        return file;
    }

    private void write(Sheet sheet, int rowNo, String... values) {
        Row row = sheet.createRow(rowNo - 1);
        for (int i = 0; i < values.length; i++) {
            if (values[i] != null) {
                row.createCell(i).setCellValue(values[i]);
            }
        }
    }
}
