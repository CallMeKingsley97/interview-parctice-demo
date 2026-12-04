package com.demo.interview.slice;

import com.demo.interview.support.HttpTestClient;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 截图接口 5.9：相机开关、IN_PROGRESS 状态、minuteMark 白名单、JPEG/PNG 魔数、
 * 重复 minuteMark 幂等（保留首次）、大小上限。
 */
class SnapshotApiTest extends IntegrationTestBase {

    private HttpTestClient http() {
        return new HttpTestClient(port);
    }

    private String insertSession(boolean cameraEnabled, String status) {
        String sessionId = "ses_" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        jdbcTemplate.update("""
                INSERT INTO interview_session
                    (id, job_title, jd_text, question_types, language, requested_speech_mode,
                     effective_speech_mode, speech_mode_reason, session_status, plan_status, report_status,
                     question_count, duration_ms, silence_ms, camera_enabled, config_snapshot, version,
                     created_at, updated_at)
                VALUES (?, 'Data Engineer', 'Responsibilities\nBuild pipelines\nOwn quality', 'TECHNICAL',
                        'en-US', 'B1', 'B1', 'requested', ?, 'READY', 'NONE', 4, 900000, 5000, ?, '{}', 0,
                        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, sessionId, status, cameraEnabled);
        return sessionId;
    }

    private static byte[] jpegBytes() {
        return new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10};
    }

    @Test
    void acceptsJpegAndIsIdempotentForSameMinuteMark() {
        String sessionId = insertSession(true, "IN_PROGRESS");

        HttpTestClient.Response first = http().postMultipart(
                "/api/v1/interview/sessions/" + sessionId + "/snapshots",
                "file", "shot.jpg", jpegBytes(), Map.of("minuteMark", "5"));
        assertThat(first.status()).isEqualTo(202);

        HttpTestClient.Response second = http().postMultipart(
                "/api/v1/interview/sessions/" + sessionId + "/snapshots",
                "file", "shot.jpg", jpegBytes(), Map.of("minuteMark", "5"));
        assertThat(second.status()).isEqualTo(202);

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM interview_snapshot WHERE session_id = ? AND minute_mark = 5",
                Integer.class, sessionId);
        assertThat(count).isEqualTo(1);
    }

    @Test
    void rejectsCameraDisabledSession() {
        String sessionId = insertSession(false, "IN_PROGRESS");
        HttpTestClient.Response response = http().postMultipart(
                "/api/v1/interview/sessions/" + sessionId + "/snapshots",
                "file", "shot.jpg", jpegBytes(), Map.of("minuteMark", "5"));
        assertThat(response.status()).isEqualTo(400);
        assertThat(response.json().path("error").path("code").asText()).isEqualTo("INVALID_ARGUMENT");
    }

    @Test
    void rejectsSessionNotInProgress() {
        String sessionId = insertSession(true, "CREATED");
        HttpTestClient.Response response = http().postMultipart(
                "/api/v1/interview/sessions/" + sessionId + "/snapshots",
                "file", "shot.jpg", jpegBytes(), Map.of("minuteMark", "5"));
        assertThat(response.status()).isEqualTo(409);
        assertThat(response.json().path("error").path("code").asText()).isEqualTo("SESSION_NOT_ACTIVE");
    }

    @Test
    void rejectsUnsupportedMinuteMark() {
        String sessionId = insertSession(true, "IN_PROGRESS");
        HttpTestClient.Response response = http().postMultipart(
                "/api/v1/interview/sessions/" + sessionId + "/snapshots",
                "file", "shot.jpg", jpegBytes(), Map.of("minuteMark", "7"));
        assertThat(response.status()).isEqualTo(400);
        assertThat(response.json().path("error").path("code").asText()).isEqualTo("INVALID_ARGUMENT");
    }

    @Test
    void rejectsNonImageContent() {
        String sessionId = insertSession(true, "IN_PROGRESS");
        HttpTestClient.Response response = http().postMultipart(
                "/api/v1/interview/sessions/" + sessionId + "/snapshots",
                "file", "shot.jpg", new byte[]{0x00, 0x01, 0x02, 0x03},
                Map.of("minuteMark", "5"));
        assertThat(response.status()).isEqualTo(400);
        assertThat(response.json().path("error").path("code").asText())
                .isEqualTo("UNSUPPORTED_FILE_TYPE");
    }

    @Test
    void rejectsUnknownSession() {
        HttpTestClient.Response response = http().postMultipart(
                "/api/v1/interview/sessions/ses_missing/snapshots",
                "file", "shot.jpg", jpegBytes(), Map.of("minuteMark", "5"));
        assertThat(response.status()).isEqualTo(404);
        assertThat(response.json().path("error").path("code").asText()).isEqualTo("SESSION_NOT_FOUND");
    }
}
