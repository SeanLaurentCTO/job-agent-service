package com.jobagent.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.parsing.SampleExtractionTest.Expected;
import com.jobagent.parsing.model.ExtractionResult;
import com.jobagent.parsing.model.JobRequirements;
import com.jobagent.parsing.model.RequirementOutcome;
import com.jobagent.parsing.service.RequirementService;
import com.jobagent.parsing.service.impl.RequirementServiceImpl;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.json.JsonMapper;

/**
 * 用真实通义千问拆分样本的任职要求，结果写入 target/requirements 供人工核对。
 * 会产生费用，默认不运行；用 -Dqwen.requirements 指定样本编号，如 A-01,D-03。
 *
 * @author Sean
 * @date 2026/12/25
 */
@EnabledIfSystemProperty(named = "qwen.requirements", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = "spring.autoconfigure.exclude="
        + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration")
class QwenRequirementTest {

    @Autowired
    RequirementService service;

    @Test
    void splitsSampleRequirements() throws Exception {
        String[] samples = System.getProperty("qwen.requirements").split(",");
        File[] files = new File(SampleExtractionTest.SAMPLES, "expected")
                .listFiles((dir, name) -> Stream.of(samples).anyMatch(name::startsWith));
        assertThat(files).as("匹配的样本").isNotEmpty();
        Path output = Files.createDirectories(Path.of("target/requirements"));

        for (File file : files) {
            Expected expected = JsonMapper.shared().readValue(file, Expected.class);
            ExtractionResult extracted;
            try (ExcelReader reader = new ExcelReader(SampleExtractionTest.workbook(expected))) {
                extracted = new PlanExtractor().extract(reader, SampleExtractionTest.toPlan(expected, reader));
            }
            long start = System.nanoTime();
            RequirementOutcome outcome = service.split(extracted.jobs());

            // 相同的要求文字只保留一份，便于核对
            Map<String, JobRequirements> distinct = new LinkedHashMap<>();
            outcome.jobs().forEach(job -> distinct.putIfAbsent(RequirementTexts.of(job.job()), job));
            List<Map<String, Object>> review = distinct.entrySet().stream().map(entry -> Map.<String, Object>of(
                    "row", entry.getValue().job().rowNo(), "text", entry.getKey(),
                    "conditions", entry.getValue().conditions(), "problems", entry.getValue().problems())).toList();
            JsonMapper.shared().writerWithDefaultPrettyPrinter().writeValue(
                    output.resolve(file.getName()), review);
            System.out.printf("[拆分] %s 岗位 %d 文字 %d 条件 %d 有问题 %d | token %d+%d | %d 秒%n", expected.file(),
                    outcome.jobs().size(), distinct.size(),
                    distinct.values().stream().mapToInt(job -> job.conditions().size()).sum(),
                    distinct.values().stream().filter(job -> !job.problems().isEmpty()).count(),
                    outcome.promptTokens(), outcome.completionTokens(), (System.nanoTime() - start) / 1_000_000_000);
        }
    }

    @Configuration
    @EnableAutoConfiguration
    @Import(RequirementServiceImpl.class)
    static class Config {
    }
}
