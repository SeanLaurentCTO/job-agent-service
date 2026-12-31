package com.jobagent.parsing;

import com.jobagent.parsing.ExcelReader.SheetInfo;
import com.jobagent.parsing.model.Condition;
import com.jobagent.parsing.model.ExtractionResult;
import com.jobagent.parsing.model.ExtractionResult.JobRow;
import com.jobagent.parsing.model.ExtractionResult.ReviewReason;
import com.jobagent.parsing.model.ExtractionResult.SheetReport;
import com.jobagent.parsing.model.ExtractionResult.Status;
import com.jobagent.parsing.model.ParsePlan;
import com.jobagent.parsing.model.ParsePlan.Evidence;
import com.jobagent.parsing.model.ParsePlan.GlobalCondition;
import com.jobagent.parsing.model.ParsePlan.SheetPlan;
import com.jobagent.parsing.model.ParsePlan.SkipRow;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;

/**
 * 检查解析方案，并按方案从表格中提取岗位。
 *
 * @author Sean
 * @date 2026/12/23
 */
public class PlanExtractor {

    private static final Set<String> REVIEW_WHEN_HIDDEN = Set.of(ParsePlan.ROLE_JOBS, ParsePlan.ROLE_NOTES);
    private static final Pattern COLUMN = Pattern.compile("[A-Z]{1,3}");
    private static final Pattern CELL = Pattern.compile("([A-Z]{1,3})([1-9]\\d{0,6})");
    private static final Pattern SUMMARY = Pattern.compile("^(合计|总计|小计|备注|注:).*");
    private static final String ISSUE_NO_TITLE = "岗位名称为空";
    private static final String ISSUE_NOT_JOB = "疑似合计、备注或重复表头";

    /** 岗位行异常对应的英文说明 */
    private static final Map<String, String> ISSUE_NOTICES = Map.of(
            ISSUE_NO_TITLE, "has no job title.",
            ISSUE_NOT_JOB, "may be a total, a note or a repeated header rather than a job.");
    private static final Pattern TOTAL = Pattern.compile("^(合计|总计).*");

    public ExtractionResult extract(ExcelReader reader, ParsePlan plan) {
        Map<String, SheetInfo> infos = reader.listSheets().stream()
                .collect(Collectors.toMap(SheetInfo::name, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        Map<String, SortedMap<Integer, Map<String, String>>> rows = new LinkedHashMap<>();
        infos.keySet().forEach(name -> rows.put(name, reader.readNonEmptyRows(name)));

        List<String> errors = validate(plan, infos, rows);
        if (!errors.isEmpty()) {
            return new ExtractionResult(Status.REJECTED, errors, List.of(), List.of(), List.of(), List.of());
        }

        List<ReviewReason> reviewReasons = new ArrayList<>();
        List<SheetReport> reports = new ArrayList<>();
        List<JobRow> jobs = new ArrayList<>();
        List<Condition> conditions = new ArrayList<>();
        boolean workRightsMissed = false;
        boolean unsupported = false;
        Map<String, Set<Integer>> minAges = new LinkedHashMap<>();
        for (SheetPlan sheet : plan.sheets()) {
            var sheetRows = rows.get(sheet.name());
            workRightsMissed |= missesWorkRights(sheet, sheetRows, reader.mergedRegions(sheet.name()));
            minAges.put(sheet.name(), sharedRows(sheet, sheetRows).flatMap(row -> row.getValue().values().stream())
                    .flatMap(text -> AgeLimits.minimums(text).stream()).collect(Collectors.toSet()));
            if (infos.get(sheet.name()).hidden()) {
                // 隐藏的对照表、报名表很常见，不影响岗位；隐藏的岗位和说明才需要确认
                if (!sheetRows.isEmpty() && REVIEW_WHEN_HIDDEN.contains(sheet.role())) {
                    reviewReasons.add(new ReviewReason("隐藏子表有内容，未提取：" + sheet.name(),
                            "The hidden sheet \"" + sheet.name() + "\" was not included."));
                }
            } else if (ParsePlan.ROLE_JOBS.equals(sheet.role())) {
                extractSheet(sheet, sheetRows, reader.mergedRegions(sheet.name()), jobs, reports, reviewReasons);
            } else if (ParsePlan.ROLE_NOTES.equals(sheet.role())) {
                unsupported |= collectConditions(sheet, sheetRows, conditions);
            }
        }
        if (workRightsMissed) {
            jobs.replaceAll(PlanExtractor::markWorkRights);
        }
        if (unsupported) {
            jobs.replaceAll(job -> mark(job, RequirementGaps.UNSUPPORTED));
        }
        // 岗位表自己的标题和备注只适用于该表，其他子表的说明适用于全部岗位
        Set<String> jobSheets = plan.sheets().stream().filter(sheet -> ParsePlan.ROLE_JOBS.equals(sheet.role()))
                .map(SheetPlan::name).collect(Collectors.toSet());
        jobs.replaceAll(job -> withMinAges(job, minAges.entrySet().stream()
                .filter(entry -> entry.getKey().equals(job.sheetName()) || !jobSheets.contains(entry.getKey()))
                .flatMap(entry -> entry.getValue().stream()).collect(Collectors.toSet())));
        if (jobs.isEmpty()) {
            reviewReasons.add(new ReviewReason("没有提取到任何岗位", "No jobs were found in this file."));
        }
        Status status = reviewReasons.isEmpty() ? Status.PASSED : Status.NEEDS_REVIEW;
        return new ExtractionResult(status, List.of(), reviewReasons, reports, jobs, conditions);
    }

    private List<String> validate(ParsePlan plan, Map<String, SheetInfo> infos,
            Map<String, SortedMap<Integer, Map<String, String>>> rows) {
        List<String> errors = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (SheetPlan sheet : plan.sheets()) {
            SheetInfo info = infos.get(sheet.name());
            if (info == null) {
                errors.add("子表不存在：" + sheet.name());
                continue;
            }
            if (!seen.add(sheet.name())) {
                errors.add("子表重复：" + sheet.name());
            }
            if (sheet.role() == null || !ParsePlan.ROLES.contains(sheet.role())) {
                errors.add(sheet.name() + "：role 无效：" + sheet.role());
                continue;
            }
            List<String> sheetErrors = switch (sheet.role()) {
                case ParsePlan.ROLE_JOBS -> validateJobs(sheet, info, rows.get(sheet.name()));
                case ParsePlan.ROLE_NOTES -> validateConditions(sheet, rows.get(sheet.name()));
                case ParsePlan.ROLE_IGNORE -> isBlank(sheet.reason()) ? List.of("忽略子表必须写明 reason") : List.<String>of();
                default -> List.<String>of();
            };
            sheetErrors.forEach(e -> errors.add(sheet.name() + "：" + e));
        }
        infos.keySet().stream().filter(name -> !seen.contains(name))
                .forEach(name -> errors.add("子表没有分类：" + name));
        return errors;
    }

    private List<String> validateJobs(SheetPlan sheet, SheetInfo info,
            SortedMap<Integer, Map<String, String>> rows) {
        List<String> errors = new ArrayList<>();
        if (sheet.headerRows().isEmpty() || Collections.min(sheet.headerRows()) < 1) {
            errors.add("headerRows 不能为空，行号从 1 开始");
        } else if (sheet.dataStartRow() == null || sheet.dataStartRow() != Collections.max(sheet.headerRows()) + 1) {
            // 不允许留空隙，否则夹在中间的行会无声地丢失
            errors.add("dataStartRow 必须是最后一个表头行的下一行；其后的非岗位行请写入 skipRows");
        } else if (sheet.dataStartRow() > info.rowCount()) {
            errors.add("dataStartRow 超出子表的 " + info.rowCount() + " 行");
        }

        Set<String> usedColumns = new TreeSet<>(sheet.columns().keySet());
        usedColumns.addAll(sheet.fillDownColumns());
        for (String column : usedColumns) {
            if (!COLUMN.matcher(column).matches()
                    || CellReference.convertColStringToIndex(column) >= info.columnCount()) {
                errors.add("列不存在：" + column);
            }
        }
        for (String field : sheet.columns().values()) {
            if (field == null || !ParsePlan.FIELDS.contains(field)) {
                errors.add("字段无效：" + field);
            }
        }
        if (!sheet.columns().containsValue(ParsePlan.FIELD_TITLE)) {
            errors.add("columns 中缺少 title");
        }
        sheet.constants().forEach((field, value) -> {
            if (!ParsePlan.FIELDS.contains(field) || sheet.columns().containsValue(field)) {
                errors.add("constants 的字段无效或与 columns 重复：" + field);
            }
            if (!ParsePlan.SHEET_NAME.equals(value)) {
                errors.add("constants 的值只能是 " + ParsePlan.SHEET_NAME + "：" + field);
            }
        });

        Set<Integer> skipped = new HashSet<>();
        for (SkipRow skip : sheet.skipRows()) {
            boolean inData = sheet.dataStartRow() != null && skip.row() >= sheet.dataStartRow();
            if (!inData || !rows.containsKey(skip.row())) {
                errors.add("skipRows 不是数据区内的非空行：" + skip.row());
            }
            if (!skipped.add(skip.row())) {
                errors.add("skipRows 重复：" + skip.row());
            }
            if (isBlank(skip.reason())) {
                errors.add("skipRows 必须写明 reason：" + skip.row());
            }
        }
        return errors;
    }

    private List<String> validateConditions(SheetPlan sheet, SortedMap<Integer, Map<String, String>> rows) {
        List<String> errors = new ArrayList<>();
        for (GlobalCondition condition : sheet.globalConditions()) {
            if (!evidenceExists(condition.evidence(), rows)) {
                errors.add("通用条件的原文在对应单元格中不存在：" + condition);
            } else if (!Condition.WORK_RIGHTS.equals(condition.field()) && !isMinAge(condition, rows)
                    && !isAmbiguous(condition, rows) && checkCondition(condition, rows) == null) {
                // 工作权利归不了类很常见，不因此退回整份方案，由 missesWorkRights 标记；
                // 把年龄下限当成上限时也只丢弃该条件，下限另行读取；
                // 分不清必须还是优先时修改方案也没有用，由 collectConditions 标记
                errors.add("通用条件的 field 无效，或 value 与原文不一致：" + condition);
            }
        }
        return errors;
    }

    /** 用整个单元格的文字判定“优先”和“放宽”；未通过核对时返回 null。原文所在的单元格必须存在。 */
    private Condition checkCondition(GlobalCondition condition, SortedMap<Integer, Map<String, String>> rows) {
        return ConditionChecker.check(condition.field(), String.valueOf(condition.value()), true,
                condition.evidence().text(), source(condition, rows));
    }

    private static boolean isAmbiguous(GlobalCondition condition, SortedMap<Integer, Map<String, String>> rows) {
        return ConditionChecker.isAmbiguous(condition.field(), String.valueOf(condition.value()), true,
                condition.evidence().text(), source(condition, rows));
    }

    private static String source(GlobalCondition condition, SortedMap<Integer, Map<String, String>> rows) {
        var cell = CELL.matcher(condition.evidence().cell());
        return cell.matches() ? rows.get(Integer.valueOf(cell.group(2))).get(cell.group(1)) : "";
    }

    private static boolean isMinAge(GlobalCondition condition, SortedMap<Integer, Map<String, String>> rows) {
        return Condition.MAX_AGE.equals(condition.field()) && AgeLimits.minimums(source(condition, rows)).stream()
                .anyMatch(age -> String.valueOf(age).equals(String.valueOf(condition.value())));
    }

    /** 岗位行以外、可能适用于全部岗位的行。报名表和对照表只有填写项，不包括在内。 */
    private static Stream<Map.Entry<Integer, Map<String, String>>> sharedRows(SheetPlan sheet,
            SortedMap<Integer, Map<String, String>> rows) {
        if (ParsePlan.ROLE_FORM.equals(sheet.role()) || ParsePlan.ROLE_LOOKUP.equals(sheet.role())) {
            return Stream.empty();
        }
        Set<Integer> skipped = sheet.skipRows().stream().map(SkipRow::row).collect(Collectors.toSet());
        return rows.entrySet().stream().filter(row -> !ParsePlan.ROLE_JOBS.equals(sheet.role())
                || row.getKey() < sheet.dataStartRow() || skipped.contains(row.getKey()));
    }

    /**
     * 岗位行以外的文字提到了工作权利，但没有对应的通用条件。这类文字可能适用于全部岗位，因此全部标记。
     * 报名表和对照表常有“国籍”等填写项，不检查。
     */
    private boolean missesWorkRights(SheetPlan sheet, SortedMap<Integer, Map<String, String>> rows,
            List<CellRangeAddress> regions) {
        boolean isJobs = ParsePlan.ROLE_JOBS.equals(sheet.role());
        List<Condition> conditions = sheet.globalConditions().stream()
                .filter(condition -> ParsePlan.ROLE_NOTES.equals(sheet.role()))
                .map(condition -> checkCondition(condition, rows)).filter(Objects::nonNull).toList();
        boolean outsideJobs = sharedRows(sheet, rows)
                .flatMap(row -> row.getValue().entrySet().stream()
                        // 已对应字段的列由 extractSheet 逐行检查
                        .filter(cell -> !sheet.headerRows().contains(row.getKey())
                                || !sheet.columns().containsKey(cell.getKey())))
                .map(Map.Entry::getValue)
                .anyMatch(text -> !WorkRightsChecker.uncovered(text, conditions).isEmpty());
        // 纵向合并、但方案没有要求向下填充的单元格，只有第一行能读到
        return outsideJobs || isJobs && regions.stream()
                .filter(region -> region.getLastRow() > region.getFirstRow())
                .filter(region -> !sheet.fillDownColumns()
                        .contains(CellReference.convertNumToColString(region.getFirstColumn())))
                .map(region -> rows.getOrDefault(region.getFirstRow() + 1, Map.of())
                        .getOrDefault(CellReference.convertNumToColString(region.getFirstColumn()), ""))
                .anyMatch(WorkRightsChecker::mentions);
    }

    /** 收集说明子表的通用条件；有现有条件无法准确表达的写法时返回 true。 */
    private boolean collectConditions(SheetPlan sheet, SortedMap<Integer, Map<String, String>> rows,
            List<Condition> conditions) {
        List<Condition> checked = sheet.globalConditions().stream()
                .map(condition -> checkCondition(condition, rows)).filter(Objects::nonNull).toList();
        List<Condition> supported = new ArrayList<>(checked);
        boolean unsupported = sheet.globalConditions().stream().anyMatch(condition -> isAmbiguous(condition, rows));
        for (String text : rows.values().stream().flatMap(row -> row.values().stream()).toList()) {
            List<Condition> own = checked.stream().filter(condition -> text.contains(condition.evidence())).toList();
            RequirementGaps.Reviewed reviewed = RequirementGaps.review(text, own);
            supported.removeIf(condition -> own.contains(condition) && !reviewed.conditions().contains(condition));
            reviewed.conditions().stream().filter(condition -> !checked.contains(condition)).forEach(supported::add);
            unsupported |= !reviewed.problems().isEmpty();
        }
        conditions.addAll(supported);
        return unsupported;
    }

    private static JobRow markWorkRights(JobRow job) {
        return mark(job, Condition.WORK_RIGHTS);
    }

    private static JobRow mark(JobRow job, String mark) {
        List<String> unrecognized = new ArrayList<>(job.unrecognized());
        unrecognized.add(mark);
        return new JobRow(job.sheetName(), job.rowNo(), job.fields(), job.headcount(), job.minEducation(),
                job.deadline(), job.raw(), List.copyOf(unrecognized), job.issues(), job.sharedMinAges());
    }

    private static JobRow withMinAges(JobRow job, Set<Integer> minAges) {
        return new JobRow(job.sheetName(), job.rowNo(), job.fields(), job.headcount(), job.minEducation(),
                job.deadline(), job.raw(), job.unrecognized(), job.issues(), minAges);
    }

    private boolean evidenceExists(Evidence evidence, SortedMap<Integer, Map<String, String>> rows) {
        if (evidence == null || isBlank(evidence.text()) || evidence.cell() == null) {
            return false;
        }
        var cell = CELL.matcher(evidence.cell());
        return cell.matches()
                && rows.getOrDefault(Integer.valueOf(cell.group(2)), Map.of())
                        .getOrDefault(cell.group(1), "").contains(evidence.text());
    }

    private void extractSheet(SheetPlan sheet, SortedMap<Integer, Map<String, String>> rows,
            List<CellRangeAddress> regions, List<JobRow> jobs, List<SheetReport> reports,
            List<ReviewReason> reviewReasons) {
        var dataRows = rows.tailMap(sheet.dataStartRow());
        Map<String, Map<Integer, String>> filled = fillDown(sheet, rows, regions);
        Set<Integer> skipRows = sheet.skipRows().stream().map(SkipRow::row).collect(Collectors.toSet());
        // 先短后长再按字母，即 Excel 的列顺序
        List<String> columns = sheet.columns().keySet().stream()
                .sorted((a, b) -> a.length() != b.length() ? a.length() - b.length() : a.compareTo(b)).toList();

        // 有的表分成多段，每段重复一次表头
        Set<String> headerTitles = sheet.headerRows().stream()
                .flatMap(rowNo -> rows.getOrDefault(rowNo, Map.of()).entrySet().stream())
                .filter(cell -> ParsePlan.FIELD_TITLE.equals(sheet.columns().get(cell.getKey())))
                .map(cell -> FieldParser.clean(cell.getValue())).collect(Collectors.toSet());

        // 表头写明工作权利的列，内容可能只有“是”“否”，单看内容无法判断
        List<String> workRightsColumns = columns.stream().filter(column -> sheet.headerRows().stream()
                .anyMatch(rowNo -> WorkRightsChecker.mentions(
                        rows.getOrDefault(rowNo, Map.of()).getOrDefault(column, "")))).toList();

        List<JobRow> extracted = new ArrayList<>();
        Map<Integer, Integer> totals = new TreeMap<>();
        Set<String> unmapped = new TreeSet<>();
        Map<String, Integer> emptyCounts = new TreeMap<>();
        sheet.columns().values().forEach(field -> emptyCounts.put(field, 0));

        dataRows.forEach((rowNo, raw) -> {
            Map<String, String> fields = new LinkedHashMap<>();
            for (String column : columns) {
                String text = raw.getOrDefault(column, filled.getOrDefault(column, Map.of()).get(rowNo));
                if (text != null) {
                    fields.merge(sheet.columns().get(column), text, (a, b) -> a + "\n" + b);
                }
            }
            String firstCell = FieldParser.clean(raw.values().iterator().next());
            String title = FieldParser.clean(fields.getOrDefault(ParsePlan.FIELD_TITLE, ""));
            boolean notJob = SUMMARY.matcher(firstCell).matches() || SUMMARY.matcher(title).matches()
                    || headerTitles.contains(title);

            if (skipRows.contains(rowNo)) {
                if (!notJob && fields.containsKey(ParsePlan.FIELD_TITLE)) {
                    String skippedTitle = fields.get(ParsePlan.FIELD_TITLE);
                    reviewReasons.add(new ReviewReason(
                            sheet.name() + " 第 " + rowNo + " 行被跳过，但看起来是岗位：" + skippedTitle,
                            position(sheet.name(), rowNo) + " was skipped, but it may be a job: " + skippedTitle));
                }
                Integer total = FieldParser.headcount(fields.getOrDefault(ParsePlan.FIELD_HEADCOUNT, ""));
                if (total != null && TOTAL.matcher(firstCell).matches()) {
                    totals.put(rowNo, total);
                }
                return;
            }

            raw.keySet().stream().filter(c -> !sheet.columns().containsKey(c)).forEach(unmapped::add);
            emptyCounts.replaceAll((field, count) -> fields.containsKey(field) ? count : count + 1);
            sheet.constants().keySet().forEach(field -> fields.put(field, sheet.name()));
            JobRow job = toJob(sheet.name(), rowNo, fields, raw, notJob);
            job.issues().forEach(issue -> reviewReasons.add(new ReviewReason(
                    sheet.name() + " 第 " + rowNo + " 行：" + issue,
                    position(sheet.name(), rowNo) + " " + ISSUE_NOTICES.get(issue))));
            boolean unclearWorkRights = workRightsColumns.stream().map(column ->
                            raw.getOrDefault(column, filled.getOrDefault(column, Map.of()).getOrDefault(rowNo, "")))
                    .anyMatch(text -> !WorkRightsChecker.mentions(text));
            extracted.add(unclearWorkRights ? markWorkRights(job) : job);
        });

        checkTotals(sheet.name(), extracted, totals, reviewReasons);
        jobs.addAll(extracted);
        reports.add(new SheetReport(sheet.name(), dataRows.size(), extracted.size(), skipRows.size(),
                List.copyOf(rows.headMap(Collections.min(sheet.headerRows())).keySet()),
                List.copyOf(unmapped), emptyCounts));
    }

    /** 只填充数据区内、从该列开始的合并区域；普通空单元格和横跨多列的备注不会被填入。 */
    private Map<String, Map<Integer, String>> fillDown(SheetPlan sheet,
            SortedMap<Integer, Map<String, String>> rows, List<CellRangeAddress> regions) {
        Map<String, Map<Integer, String>> filled = new LinkedHashMap<>();
        for (CellRangeAddress region : regions) {
            String column = CellReference.convertNumToColString(region.getFirstColumn());
            int firstRow = region.getFirstRow() + 1;
            String text = rows.getOrDefault(firstRow, Map.of()).get(column);
            if (text != null && firstRow >= sheet.dataStartRow() && sheet.fillDownColumns().contains(column)) {
                for (int rowNo : rows.subMap(firstRow, region.getLastRow() + 2).keySet()) {
                    filled.computeIfAbsent(column, c -> new LinkedHashMap<>()).put(rowNo, text);
                }
            }
        }
        return filled;
    }

    private JobRow toJob(String sheetName, int rowNo, Map<String, String> fields, Map<String, String> raw,
            boolean notJob) {
        List<String> issues = new ArrayList<>();
        if (!fields.containsKey(ParsePlan.FIELD_TITLE)) {
            issues.add(ISSUE_NO_TITLE);
        }
        if (notJob) {
            issues.add(ISSUE_NOT_JOB);
        }

        List<String> unrecognized = new ArrayList<>();
        Integer headcount = convert(fields, ParsePlan.FIELD_HEADCOUNT, FieldParser::headcount, unrecognized);
        String education = convert(fields, ParsePlan.FIELD_EDUCATION, FieldParser::minEducation, unrecognized);
        LocalDate deadline = convert(fields, ParsePlan.FIELD_DEADLINE, FieldParser::date, unrecognized);
        return new JobRow(sheetName, rowNo, fields, headcount, education, deadline, raw, unrecognized, issues,
                Set.of());
    }

    private <T> T convert(Map<String, String> fields, String field, Function<String, T> parser,
            List<String> unrecognized) {
        String text = fields.get(field);
        T value = text == null ? null : parser.apply(text);
        if (text != null && value == null) {
            unrecognized.add(field);
        }
        return value;
    }

    private void checkTotals(String sheetName, List<JobRow> jobs, Map<Integer, Integer> totals,
            List<ReviewReason> reviewReasons) {
        // 有“若干”等无法识别的人数时，合计没有可比性
        if (jobs.stream().anyMatch(job -> job.unrecognized().contains(ParsePlan.FIELD_HEADCOUNT))) {
            return;
        }
        int sum = jobs.stream().filter(job -> job.headcount() != null).mapToInt(JobRow::headcount).sum();
        totals.forEach((rowNo, total) -> {
            if (total != sum) {
                reviewReasons.add(new ReviewReason(
                        sheetName + " 第 " + rowNo + " 行合计为 " + total + "，提取的人数合计为 " + sum,
                        position(sheetName, rowNo) + " says " + total
                                + " openings in total, but the extracted jobs add up to " + sum + "."));
            }
        });
    }

    private static String position(String sheetName, int rowNo) {
        return "Sheet \"" + sheetName + "\", row " + rowNo;
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
