package com.demo.interview.slice;

import com.demo.interview.common.type.SessionStatus;
import com.demo.interview.session.domain.SessionEntity;
import com.demo.interview.session.service.SessionService;
import com.demo.interview.speech.SpeechChannel;
import com.demo.interview.speech.SpeechChannelFactory;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * start/end 状态机幂等（合同 5.6/5.7）：直接调用 SessionService 验证 CAS 语义。
 *
 * <p>用假 {@link SpeechChannelFactory} 替换真实 Azure 通道，避免 start 后的异步开场
 * 因缺少凭据把会话置为 FAILED；本测试只关心状态机本身。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class SessionLifecycleIdempotencyTest {

    @DynamicPropertySource
    static void agentProperties(DynamicPropertyRegistry registry) {
        registry.add("interview.agent.base-url", () -> "http://localhost:" + SharedAgent.port());
    }

    @MockitoBean
    private SpeechChannelFactory speechChannelFactory;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SessionService sessionService;

    private static final JsonMapper JSON = JsonMapper.shared();

    @BeforeEach
    void resetState() {
        StubAgent.stubAllSuccess(SharedAgent.server());
        SpeechChannel fakeChannel = mock(SpeechChannel.class);
        when(speechChannelFactory.open(any(), any())).thenAnswer(invocation ->
                new SpeechChannelFactory.SpeechChannelSession(fakeChannel,
                        com.demo.interview.common.type.SpeechMode.B1, "requested"));
        jdbcTemplate.update("DELETE FROM transcript_segment");
        jdbcTemplate.update("DELETE FROM interview_snapshot");
        jdbcTemplate.update("DELETE FROM interview_section_summary");
        jdbcTemplate.update("DELETE FROM interview_report");
        jdbcTemplate.update("DELETE FROM interview_plan_slot");
        jdbcTemplate.update("DELETE FROM interview_plan");
        jdbcTemplate.update("DELETE FROM interview_session");
    }

    private String insertReadySession(String sessionStatus) {
        String sessionId = "ses_" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        jdbcTemplate.update("""
                INSERT INTO interview_session
                    (id, job_title, jd_text, question_types, language, requested_speech_mode,
                     effective_speech_mode, speech_mode_reason, session_status, plan_status, report_status,
                     question_count, duration_ms, silence_ms, camera_enabled, config_snapshot, version,
                     created_at, updated_at)
                VALUES (?, 'Data Engineer', 'Responsibilities\nBuild pipelines\nOwn quality',
                        'BEHAVIOURAL,TECHNICAL', 'en-US', 'B1', 'B1', 'requested', ?, 'READY', 'NONE',
                        4, 900000, 5000, FALSE, '{}', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, sessionId, sessionStatus);
        jdbcTemplate.update("""
                INSERT INTO interview_plan (session_id, plan_version, question_count, status, created_at, updated_at)
                VALUES (?, 1, 4, 'READY', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, sessionId);
        for (int slotNo = 1; slotNo <= 4; slotNo++) {
            jdbcTemplate.update("""
                    INSERT INTO interview_plan_slot
                        (session_id, plan_version, slot_no, question_type, focus, competency, question,
                         follow_up_count, completed, created_at, updated_at)
                    VALUES (?, 1, ?, ?, 'focus', 'competency', ?, 0, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    """, sessionId, slotNo, slotNo <= 2 ? "BEHAVIOURAL" : "TECHNICAL",
                    "Question " + slotNo + "?");
        }
        return sessionId;
    }

    @Test
    void startFromCreatedTransitionsToInProgress() {
        String sessionId = insertReadySession("CREATED");
        var response = sessionService.start(sessionId);
        assertThat(response.sessionStatus()).isEqualTo("IN_PROGRESS");
        assertThat(sessionStatusOf(sessionId)).isEqualTo("IN_PROGRESS");
    }

    @Test
    void repeatedStartIsIdempotentAndDoesNotChangeStartedAt() {
        String sessionId = insertReadySession("CREATED");
        var first = sessionService.start(sessionId);
        var second = sessionService.start(sessionId);
        assertThat(second.sessionStatus()).isEqualTo("IN_PROGRESS");
        assertThat(second.startedAt()).isEqualTo(first.startedAt());
        Integer version = jdbcTemplate.queryForObject(
                "SELECT version FROM interview_session WHERE id = ?", Integer.class, sessionId);
        // 第一次 CAS +1，第二次幂等返回不再写库。
        assertThat(version).isEqualTo(1);
    }

    @Test
    void startFromEndingReturnsCurrentState() {
        String sessionId = insertReadySession("ENDING");
        var response = sessionService.start(sessionId);
        assertThat(response.sessionStatus()).isEqualTo("ENDING");
    }

    @Test
    void endFromInProgressMovesToEndingOnce() {
        String sessionId = insertReadySession("IN_PROGRESS");
        var first = sessionService.end(sessionId);
        assertThat(first.sessionStatus()).isEqualTo("ENDING");
        assertThat(first.reportStatus()).isEqualTo("GENERATING");
        assertThat(reportStatusOf(sessionId)).isEqualTo("GENERATING");

        var second = sessionService.end(sessionId);
        assertThat(second.sessionStatus()).isEqualTo("ENDING");
        assertThat(second.reportStatus()).isEqualTo("GENERATING");
    }

    @Test
    void endFromFailedMovesToEndingAndGeneratesReport() {
        String sessionId = insertReadySession("FAILED");
        var response = sessionService.end(sessionId);
        assertThat(response.sessionStatus()).isEqualTo("ENDING");
        assertThat(response.reportStatus()).isEqualTo("GENERATING");
        assertThat(sessionStatusOf(sessionId)).isEqualTo("ENDING");
        assertThat(reportStatusOf(sessionId)).isEqualTo("GENERATING");
    }

    @Test
    void markEndingIsIdempotent() {
        String sessionId = insertReadySession("IN_PROGRESS");
        sessionService.markEnding(sessionId);
        sessionService.markEnding(sessionId);
        assertThat(sessionStatusOf(sessionId)).isEqualTo("ENDING");
    }

    @Test
    void completeMovesEndingToCompletedOnly() {
        String sessionId = insertReadySession("ENDING");
        sessionService.complete(sessionId);
        sessionService.complete(sessionId);
        assertThat(sessionStatusOf(sessionId)).isEqualTo("COMPLETED");
    }

    private String sessionStatusOf(String sessionId) {
        return jdbcTemplate.queryForObject(
                "SELECT session_status FROM interview_session WHERE id = ?", String.class, sessionId);
    }

    private String reportStatusOf(String sessionId) {
        return jdbcTemplate.queryForObject(
                "SELECT report_status FROM interview_session WHERE id = ?", String.class, sessionId);
    }
}
