package com.demo.interview.slice;

import com.demo.interview.support.HttpTestClient;
import com.demo.interview.support.SharedAgent;
import com.demo.interview.support.StubAgent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 容量上限（3.11.3）：max-active-sessions=0 时创建会话返回 503 INTERNAL_ERROR。
 *
 * <p>独立上下文（不同 property），与主集成测试不共享缓存。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "interview.capacity.max-active-sessions=0")
@ActiveProfiles("test")
class CapacityLimitTest {

    @DynamicPropertySource
    static void agentProperties(DynamicPropertyRegistry registry) {
        registry.add("interview.agent.base-url", () -> "http://localhost:" + SharedAgent.port());
    }

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void resetState() {
        StubAgent.stubAllSuccess(SharedAgent.server());
        jdbcTemplate.update("DELETE FROM interview_session");
    }

    @Test
    void createSessionReturns503WhenCapacityExhausted() {
        HttpTestClient.Response response = new HttpTestClient(port).postJson(
                "/api/v1/interview/sessions", """
                        {"jobTitle": "Data Engineer",
                         "jdText": "Responsibilities\\nBuild pipelines\\nOwn quality",
                         "questionTypes": ["TECHNICAL"]}""");

        assertThat(response.status()).isEqualTo(503);
        assertThat(response.json().path("error").path("code").asText()).isEqualTo("INTERNAL_ERROR");
        assertThat(response.json().path("error").path("retryable").asBoolean()).isTrue();
    }
}
