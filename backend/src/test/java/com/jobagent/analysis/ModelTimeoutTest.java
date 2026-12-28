package com.jobagent.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.analysis.model.AnalysisStatus;
import com.jobagent.analysis.model.AnalysisVO;
import com.jobagent.analysis.service.AnalysisService;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 用只接受连接、从不回复的本机端口代替模型服务，验证真实客户端的超时能被识别。不产生费用。
 *
 * @author Sean
 * @date 2026/12/28
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
    "spring.ai.dashscope.api-key=not-used", "spring.ai.dashscope.read-timeout=1", "spring.ai.retry.max-attempts=0"})
class ModelTimeoutTest {

    private static final ServerSocket SILENT_SERVER = open();

    @Autowired
    AnalysisService service;

    @DynamicPropertySource
    static void modelAddress(DynamicPropertyRegistry registry) {
        registry.add("spring.ai.dashscope.base-url", () -> "http://127.0.0.1:" + SILENT_SERVER.getLocalPort());
    }

    @AfterAll
    static void close() throws IOException {
        SILENT_SERVER.close();
    }

    @Test
    void reportsRealClientTimeout() throws Exception {
        String id = service.submitExcel(new MockMultipartFile("file", "demo.xlsx", null,
                Files.readAllBytes(Path.of("demo/demo.xlsx"))));

        AnalysisVO analysis = service.getAnalysis(id);
        for (int i = 0; i < 200 && analysis.status() == AnalysisStatus.RUNNING; i++) {
            Thread.sleep(50);
            analysis = service.getAnalysis(id);
        }
        assertThat(analysis.status()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(analysis.error().code()).isEqualTo("MODEL_TIMEOUT");
    }

    private static ServerSocket open() {
        try {
            return new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
