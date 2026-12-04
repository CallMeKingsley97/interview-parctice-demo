package com.demo.interview.slice;

import com.demo.interview.support.SharedAgent;
import com.demo.interview.support.StubAgent;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.awaitility.Awaitility.await;

/**
 * 集成测试基类：完整 Web 上下文 + H2(PG 模式) + 共享 WireMock Agent。
 *
 * <p>所有子类使用同一 Agent 地址与同一套注解，Spring 只创建一次上下文；
 * 每个用例前清空数据库并重置 Agent stub。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
abstract class IntegrationTestBase {

    @DynamicPropertySource
    static void agentProperties(DynamicPropertyRegistry registry) {
        // 固定为共享 WireMock 地址，保证上下文缓存键稳定。
        registry.add("interview.agent.base-url", () -> "http://localhost:" + SharedAgent.port());
    }

    @LocalServerPort
    protected int port;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    protected static final JsonMapper JSON = JsonMapper.shared();

    @BeforeEach
    void resetState() {
        StubAgent.stubAllSuccess(SharedAgent.server());
        jdbcTemplate.update("DELETE FROM transcript_segment");
        jdbcTemplate.update("DELETE FROM interview_snapshot");
        jdbcTemplate.update("DELETE FROM interview_section_summary");
        jdbcTemplate.update("DELETE FROM interview_report");
        jdbcTemplate.update("DELETE FROM interview_plan_slot");
        jdbcTemplate.update("DELETE FROM interview_plan");
        jdbcTemplate.update("DELETE FROM interview_session");
    }

    /** 轮询真实数据库直到计划状态满足。 */
    protected void awaitStatus(String sessionId, String planStatus) {
        await().atMost(java.time.Duration.ofSeconds(15)).until(() -> {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM interview_session WHERE id = ? AND plan_status = ?",
                    Integer.class, sessionId, planStatus);
            return count != null && count > 0;
        });
    }

    protected String planStatusOf(String sessionId) {
        return jdbcTemplate.queryForObject(
                "SELECT plan_status FROM interview_session WHERE id = ?", String.class, sessionId);
    }

    protected String sessionStatusOf(String sessionId) {
        return jdbcTemplate.queryForObject(
                "SELECT session_status FROM interview_session WHERE id = ?", String.class, sessionId);
    }

    protected String reportStatusOf(String sessionId) {
        return jdbcTemplate.queryForObject(
                "SELECT report_status FROM interview_session WHERE id = ?", String.class, sessionId);
    }

    protected JsonNode parse(String body) {
        try {
            return body == null || body.isBlank() ? JSON.readTree("null") : JSON.readTree(body);
        } catch (RuntimeException ex) {
            throw new IllegalStateException("Invalid JSON: " + body, ex);
        }
    }
}
