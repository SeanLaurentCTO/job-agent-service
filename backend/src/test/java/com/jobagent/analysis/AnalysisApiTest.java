package com.jobagent.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.parsing.ExcelReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.apache.poi.poifs.crypt.EncryptionInfo;
import org.apache.poi.poifs.crypt.EncryptionMode;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.AssistantMessage.ToolCall;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.web.client.ResourceAccessException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 通过真实 HTTP 请求测试上传和查询接口。用预设回复代替模型，不联网、不产生费用，也不需要数据库。
 *
 * @author Sean
 * @date 2026/12/28
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.ai.dashscope.api-key=not-used")
@Import(AnalysisApiTest.Config.class)
class AnalysisApiTest {

    private static final int MEGABYTE = 1024 * 1024;
    private static final String PLAN = """
            {"plan": {"sheets": [
              {"name": "岗位", "role": "jobs", "headerRows": [1], "dataStartRow": 2, "columns": {"A": "title",
               "B": "employer", "C": "locations", "D": "education", "E": "otherRequirements"}},
              {"name": "说明", "role": "notes", "globalConditions": [
                {"field": "maxAge", "value": 35, "evidence": {"cell": "A1", "text": "年龄35周岁以下"}}]}]}}""";
    private static final String PLAN_WITHOUT_NOTES = PLAN.replaceAll("(?s)\"notes\".*", "\"notes\"}]}}");
    /** 第一行被跳过，会触发人工复核 */
    private static final String REVIEW_PLAN = PLAN.replace("\"columns\": {\"A\"",
            "\"skipRows\": [{\"row\": 2, \"reason\": \"x\"}], \"columns\": {\"A\"");
    private static final String NO_CONDITIONS = split("");
    private static final String YEAR_2027 = split("""
            {"type": "graduateYears", "value": "2027", "required": true, "evidence": "2027届"}""");

    @Autowired
    FakeModel model;

    @Autowired
    ApplicationContext context;

    @Value("${local.server.port}")
    int port;

    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void resetModel() {
        model.plans = List.of(PLAN);
        model.afterPlans = () -> { };
        model.split = AnalysisApiTest::splitYear;
    }

    @Test
    void startsWithoutDatabase() {
        assertThat(context.getBeanProvider(DataSource.class).getIfAvailable()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"jobs.xlsx", "jobs.XLS"})
    void returnsJobsWithConditions(String name) throws Exception {
        model.split = request -> """
                {"items": [{"id": 1, "conditions": [
                  {"type": "majors", "value": "法学", "required": true, "evidence": "法学专业"},
                  {"type": "graduateYears", "value": "2027", "required": true, "evidence": "2027届"}]}]}""";
        JsonNode result = analyze(name, workbook(name.endsWith("xlsx"), 1));

        assertThat(fieldNames(result)).containsExactly("id", "sourceType", "sourceName", "status", "stage",
                "elapsedSeconds", "error", "notices", "jobs");
        assertThat(result.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(result.get("sourceType").asString()).isEqualTo("EXCEL");
        assertThat(result.get("sourceName").asString()).isEqualTo(name);
        assertThat(result.get("stage").isNull()).isTrue();
        assertThat(result.get("error").isNull()).isTrue();
        assertThat(result.get("notices").isEmpty()).isTrue();

        JsonNode job = result.get("jobs").get(0);
        assertThat(job).isEqualTo(JsonMapper.shared().readTree("""
                {"id": "1", "title": "法务1", "employer": "虚构公司", "location": "南京", "sheetName": "岗位", "rowNo": 2,
                 "sourceText": "学历：本科及以上\\n其他要求：法学专业，2027届，编号1\\n", "complete": true, "conditions": [
                  {"type": "EDUCATION", "value": "BACHELOR", "required": true, "relaxable": false,
                   "evidence": "本科及以上"},
                  {"type": "MAJOR", "value": "法学", "required": true, "relaxable": false, "evidence": "法学专业"},
                  {"type": "GRADUATION_YEAR", "value": "2027", "required": true, "relaxable": false,
                   "evidence": "2027届"},
                  {"type": "MAX_AGE", "value": "35", "required": true, "relaxable": false,
                   "evidence": "年龄35周岁以下"}]}"""));
        assertThat(tempFiles()).isEmpty();
    }

    @Test
    void rejectsBadFiles() throws Exception {
        assertError(upload("empty.xlsx", new byte[0]), 400, "FILE_EMPTY");
        assertError(upload("jobs.pdf", workbook(true, 1)), 400, "FILE_TYPE_UNSUPPORTED");
        assertError(upload("text.xlsx", "不是表格".getBytes(StandardCharsets.UTF_8)), 400, "FILE_UNREADABLE");
        byte[] workbook = workbook(true, 1);
        assertError(upload("cut.xlsx", Arrays.copyOf(workbook, workbook.length / 2)), 400,
                "FILE_UNREADABLE");
        byte[] old = workbook(false, 1);
        assertError(upload("cut.xls", Arrays.copyOf(old, old.length / 2)), 400, "FILE_UNREADABLE");
        assertError(upload("locked.xlsx", encrypted(workbook)), 400, "FILE_UNREADABLE");
        assertError(upload("big.xlsx", new byte[10 * MEGABYTE + 1]), 413, "FILE_TOO_LARGE");
        assertError(upload("bigger.xlsx", new byte[20 * MEGABYTE]), 413, "FILE_TOO_LARGE");
        assertThat(tempFiles()).isEmpty();

        // 被拒绝的上传不占用名额
        assertThat(analyze("jobs.xlsx", workbook).get("status").asString()).isEqualTo("COMPLETED");
    }

    @Test
    void rejectsBadRequests() throws Exception {
        assertError(get("/api/analyses/unknown"), 404, "ANALYSIS_NOT_FOUND");
        assertError(get("/api/analyses/excel/extra"), 400, "INVALID_REQUEST");
        assertError(send(request("/api/analyses/excel").POST(BodyPublishers.noBody())), 400, "INVALID_REQUEST");
        assertError(send(multipart("other", "jobs.xlsx", workbook(true, 1))), 400, "INVALID_REQUEST");
    }

    @Test
    void reportsModelFailures() throws Exception {
        model.plans = List.of();
        model.afterPlans = () -> {
            throw new ResourceAccessException("timeout", new SocketTimeoutException("Read timed out"));
        };
        assertFailed("MODEL_TIMEOUT");

        model.afterPlans = () -> {
            throw new ResourceAccessException("refused", new IOException("secret detail"));
        };
        assertFailed("MODEL_UNAVAILABLE");

        model.afterPlans = () -> {
            throw new IllegalStateException("secret detail");
        };
        assertFailed("INTERNAL_ERROR");

        // 模型没有提交方案
        model.afterPlans = () -> { };
        assertFailed("NO_JOBS_FOUND");
        assertThat(tempFiles()).isEmpty();
    }

    @Test
    void keepsJobsWhenModelStopsBeforePlanPasses() throws Exception {
        model.plans = List.of(REVIEW_PLAN);
        model.afterPlans = () -> {
            throw new ResourceAccessException("timeout", new SocketTimeoutException("Read timed out"));
        };
        JsonNode result = analyze("jobs.xlsx", workbook(true, 3));

        assertThat(result.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(result.get("jobs")).hasSize(2)
                .allSatisfy(job -> assertThat(job.get("complete").asBoolean()).isFalse());
        assertThat(texts(result.get("notices"))).containsExactly(
                "Sheet \"岗位\", row 2 was skipped, but it may be a job: 法务1",
                "The AI service stopped partway through, so some jobs or requirements may be missing.");

        // 方案已通过，只差收尾回复，结果是完整的
        model.plans = List.of(PLAN);
        JsonNode passed = analyze("jobs.xlsx", workbook(true, 3));
        assertThat(passed.get("jobs")).hasSize(3)
                .allSatisfy(job -> assertThat(job.get("complete").asBoolean()).isTrue());
    }

    @Test
    void failedBatchOnlyAffectsItsJobs() throws Exception {
        model.split = request -> {
            // 每批 3 条，编号 9 在最后一批
            if (request.contains("编号9\n")) {
                throw new ResourceAccessException("timeout", new SocketTimeoutException("Read timed out"));
            }
            return splitYear(request);
        };
        JsonNode result = analyze("jobs.xlsx", workbook(true, 9));

        assertThat(result.get("status").asString()).isEqualTo("COMPLETED");
        List<Boolean> complete = new ArrayList<>();
        result.get("jobs").forEach(job -> complete.add(job.get("complete").asBoolean()));
        assertThat(complete).containsExactly(true, true, true, true, true, true, false, false, false);
        assertThat(texts(result.get("notices"))).containsExactly(
                "Some requirements could not be read for 3 of 9 jobs. Please check the original text.");
    }

    @Test
    void uploadsQueriesAndMatches() throws Exception {
        model.plans = List.of(PLAN_WITHOUT_NOTES);
        model.split = request -> """
                {"items": [{"id": 1, "conditions": [
                  {"type": "majors", "value": "法学", "required": true, "evidence": "法学专业"},
                  {"type": "workRights", "value": "CITIZEN_OR_PR", "required": true,
                   "evidence": "须为澳大利亚公民或永久居民"}]}]}""";
        String id = submit("jobs.xlsx", workbook("法学专业；须为澳大利亚公民或永久居民"));
        JsonNode job = poll(id, null).get("jobs").get(0);
        assertThat(job.get("complete").asBoolean()).isTrue();
        assertThat(job.get("conditions").get(2).get("type").asString()).isEqualTo("WORK_RIGHTS");

        String profile = "{\"education\": \"BACHELOR\", \"major\": \"法学\", \"graduationYear\": 2027, "
                + "\"workRights\": \"%s\"}";
        HttpResponse<String> response = match(id, profile.formatted("PERMANENT_RESIDENT"));
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(JsonMapper.shared().readTree(response.body())).isEqualTo(JsonMapper.shared().readTree("""
                {"results": [{"jobId": "1", "verdict": "ELIGIBLE",
                  "summary": "You meet every requirement we could check.", "checks": [
                    {"type": "EDUCATION", "result": "MET", "reason": "Your education meets this requirement.",
                     "missingInfo": null, "evidence": ["本科及以上"]},
                    {"type": "MAJOR", "result": "MET", "reason": "Your major meets this requirement.",
                     "missingInfo": null, "evidence": ["法学专业"]},
                    {"type": "GRADUATION_YEAR", "result": "NOT_STATED",
                     "reason": "The posting doesn't state a requirement for graduation year.",
                     "missingInfo": null, "evidence": []},
                    {"type": "WORK_RIGHTS", "result": "MET", "reason": "Your work rights meet this requirement.",
                     "missingInfo": null, "evidence": ["须为澳大利亚公民或永久居民"]}]}]}"""));

        assertThat(verdict(match(id, profile.formatted("FULL_WORK_RIGHTS")))).isEqualTo("NOT_ELIGIBLE");
        assertThat(verdict(match(id, "{}"))).isEqualTo("UNCLEAR");
        assertThat(verdict(match(id, "{\"education\": null, \"major\": null, \"graduationYear\": null, "
                + "\"workRights\": null}"))).isEqualTo("UNCLEAR");
    }

    @Test
    void unextractedWorkRightsAreNeverEligible() throws Exception {
        model.plans = List.of(PLAN_WITHOUT_NOTES);
        String id = submit("jobs.xlsx", workbook("须为澳大利亚公民"));
        JsonNode result = poll(id, null);
        assertThat(result.get("jobs").get(0).get("complete").asBoolean()).isFalse();
        assertThat(result.get("notices")).hasSize(1);
        assertThat(verdict(match(id, "{\"education\": \"DOCTOR\", \"workRights\": \"CITIZEN\"}")))
                .isEqualTo("UNCLEAR");
    }

    @Test
    void rejectsBadMatchRequests() throws Exception {
        String id = submit("jobs.xlsx", workbook(true, 1));
        poll(id, null);
        for (String body : List.of("", "null", "[]", "{", "{\"education\": \"HIGH_SCHOOL\"}", "{\"education\": 1}",
                "{\"workRights\": \"citizen\"}", "{\"workRights\": \"\"}", "{\"graduationYear\": 1949}",
                "{\"graduationYear\": 2101}", "{\"graduationYear\": 2027.5}", "{\"graduationYear\": \"abc\"}",
                "{\"major\": \"" + "a".repeat(101) + "\"}")) {
            assertError(match(id, body), 400, "INVALID_REQUEST");
        }
        for (String body : List.of("{\"graduationYear\": 1950}", "{\"graduationYear\": 2100}",
                "{\"major\": \"" + "a".repeat(100) + "\"}")) {
            assertThat(match(id, body).statusCode()).isEqualTo(200);
        }
        assertError(match("unknown", "{}"), 404, "ANALYSIS_NOT_FOUND");
    }

    @Test
    void matchesOnlyCompletedAnalyses() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        model.plans = List.of();
        model.afterPlans = () -> {
            try {
                release.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        };
        String id = submit("jobs.xlsx", workbook(true, 1));
        try {
            assertError(match(id, "{}"), 409, "ANALYSIS_NOT_READY");
        } finally {
            release.countDown();
        }
        assertThat(poll(id, null).get("status").asString()).isEqualTo("FAILED");
        assertError(match(id, "{}"), 409, "ANALYSIS_NOT_READY");
    }

    @Test
    void showsProgressAndLimitsRunningAnalyses() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        model.split = request -> {
            try {
                release.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            return splitYear(request);
        };
        List<String> ids = new ArrayList<>();
        try {
            for (int i = 0; i < 3; i++) {
                ids.add(submit("jobs.xlsx", workbook(true, 1)));
            }
            assertError(upload("jobs.xlsx", workbook(true, 1)), 429, "TOO_MANY_ANALYSES");

            JsonNode running = poll(ids.get(0), "READING_REQUIREMENTS");
            assertThat(running.get("status").asString()).isEqualTo("RUNNING");
            assertThat(running.get("jobs").isArray()).isTrue();
            assertThat(running.get("jobs").isEmpty()).isTrue();
            assertThat(running.get("notices").isEmpty()).isTrue();
        } finally {
            release.countDown();
        }
        for (String id : ids) {
            assertThat(poll(id, null).get("status").asString()).isEqualTo("COMPLETED");
        }
        assertThat(tempFiles()).isEmpty();
        assertThat(analyze("jobs.xlsx", workbook(true, 1)).get("status").asString()).isEqualTo("COMPLETED");
    }

    @Test
    void demoWorkbookIsReadable() throws Exception {
        try (ExcelReader reader = new ExcelReader(new File("demo/demo.xlsx"))) {
            assertThat(reader.listSheets()).hasSize(1);
        }
    }

    /** 一批最多 8 条文字，每条都返回相同的条件 */
    private static String split(String conditions) {
        return IntStream.rangeClosed(1, 8).mapToObj(id -> "{\"id\": " + id + ", \"conditions\": [" + conditions + "]}")
                .collect(Collectors.joining(",", "{\"items\": [", "]}"));
    }

    private static String splitYear(String request) {
        return request.contains("2027届") ? YEAR_2027 : NO_CONDITIONS;
    }

    private void assertFailed(String code) throws Exception {
        JsonNode result = analyze("jobs.xlsx", workbook(true, 1));
        assertThat(result.get("status").asString()).isEqualTo("FAILED");
        assertThat(fieldNames(result.get("error"))).containsExactly("code", "message");
        assertThat(result.get("error").get("code").asString()).isEqualTo(code);
        assertThat(result.toString()).doesNotContain("secret");
        assertThat(result.get("jobs").isEmpty()).isTrue();
    }

    private void assertError(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        JsonNode body = JsonMapper.shared().readTree(response.body());
        assertThat(fieldNames(body)).containsExactly("code", "message");
        assertThat(body.get("code").asString()).isEqualTo(code);
        assertThat(body.get("message").asString()).isNotBlank();
    }

    private JsonNode analyze(String name, byte[] content) throws Exception {
        return poll(submit(name, content), null);
    }

    private String submit(String name, byte[] content) throws Exception {
        HttpResponse<String> response = upload(name, content);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(202);
        JsonNode body = JsonMapper.shared().readTree(response.body());
        assertThat(fieldNames(body)).containsExactly("id");
        return body.get("id").asString();
    }

    /** 查询到指定阶段为止；stage 为 null 时查询到分析结束。 */
    private JsonNode poll(String id, String stage) throws Exception {
        for (int i = 0; i < 300; i++) {
            JsonNode body = JsonMapper.shared().readTree(get("/api/analyses/" + id).body());
            boolean running = "RUNNING".equals(body.get("status").asString());
            if (stage == null ? !running : stage.equals(body.get("stage").asString(null))) {
                return body;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("分析没有按时结束：" + id);
    }

    private HttpResponse<String> upload(String name, byte[] content) throws Exception {
        return send(multipart("file", name, content));
    }

    private HttpResponse<String> match(String id, String profile) throws Exception {
        return send(request("/api/analyses/" + id + "/matches").header("Content-Type", "application/json")
                .POST(BodyPublishers.ofString(profile)));
    }

    private static String verdict(HttpResponse<String> response) {
        return JsonMapper.shared().readTree(response.body()).get("results").get(0).get("verdict").asString();
    }

    private HttpResponse<String> get(String path) throws Exception {
        return send(request(path).GET());
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.build(), BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    private HttpRequest.Builder multipart(String field, String name, byte[] content) {
        String boundary = "test-boundary";
        String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + field + "\"; filename=\""
                + name + "\"\r\nContent-Type: application/octet-stream\r\n\r\n";
        return request("/api/analyses/excel").header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(BodyPublishers.concat(BodyPublishers.ofString(head), BodyPublishers.ofByteArray(content),
                        BodyPublishers.ofString("\r\n--" + boundary + "--\r\n")));
    }

    private static List<String> fieldNames(JsonNode node) {
        return List.copyOf(node.propertyNames());
    }

    private static List<String> texts(JsonNode array) {
        List<String> texts = new ArrayList<>();
        array.forEach(node -> texts.add(node.asString()));
        return texts;
    }

    private static List<String> tempFiles() {
        String[] names = new File(System.getProperty("java.io.tmpdir"))
                .list((dir, name) -> name.startsWith("job-analysis-"));
        return names == null ? List.of() : List.of(names);
    }

    private static byte[] workbook(boolean xlsx, int jobs) throws IOException {
        try (Workbook workbook = WorkbookFactory.create(xlsx); var out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("岗位");
            write(sheet, 0, "岗位名称", "单位", "地点", "学历", "要求");
            for (int i = 1; i <= jobs; i++) {
                write(sheet, i, "法务" + i, "虚构公司", "南京", "本科及以上", "法学专业，2027届，编号" + i);
            }
            write(workbook.createSheet("说明"), 0, "年龄35周岁以下。");
            workbook.write(out);
            return out.toByteArray();
        }
    }

    /** 只有一个岗位，要求为指定文字 */
    private static byte[] workbook(String requirements) throws IOException {
        try (Workbook workbook = WorkbookFactory.create(true); var out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("岗位");
            write(sheet, 0, "岗位名称", "单位", "地点", "学历", "要求");
            write(sheet, 1, "法务", "虚构公司", "悉尼", "本科及以上", requirements);
            write(workbook.createSheet("说明"), 0, "请如实填写");
            workbook.write(out);
            return out.toByteArray();
        }
    }

    private static void write(Sheet sheet, int rowIndex, String... values) {
        Row row = sheet.createRow(rowIndex);
        for (int i = 0; i < values.length; i++) {
            row.createCell(i).setCellValue(values[i]);
        }
    }

    private static byte[] encrypted(byte[] workbook) throws Exception {
        try (POIFSFileSystem fs = new POIFSFileSystem(); var out = new ByteArrayOutputStream()) {
            var encryptor = new EncryptionInfo(EncryptionMode.agile).getEncryptor();
            encryptor.confirmPassword("password");
            try (var data = encryptor.getDataStream(fs)) {
                data.write(workbook);
            }
            fs.writeFilesystem(out);
            return out.toByteArray();
        }
    }

    /** 按预设依次提交方案，然后执行 afterPlans 并结束；拆分请求由 split 回复。 */
    static class FakeModel implements ChatModel {

        private volatile List<String> plans;
        private volatile Runnable afterPlans;
        private volatile Function<String, String> split;

        @Override
        public ChatOptions getOptions() {
            return ToolCallingChatOptions.builder().build();
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            String request = prompt.getInstructions().getLast().getText();
            if (request != null && request.contains("<text id=")) {
                return response(new AssistantMessage(split.apply(request)));
            }
            int submitted = (int) prompt.getInstructions().stream()
                    .filter(ToolResponseMessage.class::isInstance).count();
            if (submitted < plans.size()) {
                return response(AssistantMessage.builder().content("").toolCalls(List.of(
                        new ToolCall("id-" + submitted, "function", "submit_plan", plans.get(submitted)))).build());
            }
            afterPlans.run();
            return response(new AssistantMessage("完成"));
        }

        private static ChatResponse response(AssistantMessage message) {
            return new ChatResponse(List.of(new Generation(message)),
                    ChatResponseMetadata.builder().model("fake").usage(new DefaultUsage(10, 5)).build());
        }
    }

    @TestConfiguration
    static class Config {

        @Bean
        @Primary
        FakeModel fakeModel() {
            return new FakeModel();
        }
    }
}
