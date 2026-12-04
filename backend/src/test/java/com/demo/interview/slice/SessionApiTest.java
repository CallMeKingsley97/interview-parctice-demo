package com.demo.interview.slice;

import com.demo.interview.support.HttpTestClient;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 会话接口 5.3/5.4/5.6/5.7：创建（含自动排程 CR-001 回归）、查询字段、start/end 幂等、错误码与 requestId。
 */
class SessionApiTest extends IntegrationTestBase {

    private static final String CREATE_BODY = """
            {
              "jobTitle": "Data Engineer",
              "company": "ACME",
              "jdText": "Responsibilities\\nBuild reliable pipelines\\nOwn data quality\\nSkills\\nAzure, Python, SQL",
              "resumeText": "",
              "questionTypes": ["BEHAVIOURAL", "TECHNICAL"],
              "language": "en-US",
              "speechMode": "B1",
              "cameraEnabled": false
            }""";

    private HttpTestClient http() {
        return new HttpTestClient(port);
    }

    private JsonNode createSession() {
        HttpTestClient.Response response = http().postJson(
                "/api/v1/interview/sessions", CREATE_BODY);
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        return response.json();
    }

    private String waitForPlanReady(String sessionId) {
        awaitStatus(sessionId, "READY");
        return sessionId;
    }

    @Test
    void createSessionSchedulesPlanAndBecomesReady() {
        // CR-001 回归：创建后计划必须自动排程并最终离开 GENERATING。
        JsonNode created = createSession();
        String sessionId = created.path("sessionId").asText();
        assertThat(sessionId).startsWith("ses_");
        assertThat(created.path("planStatus").asText()).isEqualTo("GENERATING");
        assertThat(created.path("sessionStatus").asText()).isEqualTo("CREATED");
        assertThat(created.path("speechMode").asText()).isEqualTo("B1");
        assertThat(created.path("speechModeReason").asText()).isEqualTo("requested");
        assertThat(created.path("connections").path("eventsUrl").asText())
                .endsWith("/ws/v1/interview/sessions/" + sessionId + "/events");
        assertThat(created.path("tickets").path("eventsTicket").asText()).isNotBlank();
        assertThat(created.path("tickets").path("audioTicket").asText()).isNotBlank();

        waitForPlanReady(sessionId);
        Integer slots = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM interview_plan_slot WHERE session_id = ?", Integer.class, sessionId);
        assertThat(slots).isEqualTo(10);
    }

    @Test
    void getSessionReturnsContractFieldsWithoutJdOrResume() {
        JsonNode created = createSession();
        String sessionId = created.path("sessionId").asText();

        HttpTestClient.Response response = http().get("/api/v1/interview/sessions/" + sessionId);
        assertThat(response.status()).isEqualTo(200);
        JsonNode view = response.json();
        assertThat(view.path("sessionId").asText()).isEqualTo(sessionId);
        assertThat(view.path("jobTitle").asText()).isEqualTo("Data Engineer");
        assertThat(view.path("company").asText()).isEqualTo("ACME");
        assertThat(view.path("questionCount").asInt()).isEqualTo(10);
        assertThat(view.has("jdText")).isFalse();
        assertThat(view.has("resumeText")).isFalse();
    }

    @Test
    void unknownSessionReturns404WithRequestId() {
        HttpTestClient.Response response = http().get("/api/v1/interview/sessions/ses_missing");
        assertThat(response.status()).isEqualTo(404);
        JsonNode body = response.json();
        assertThat(body.path("error").path("code").asText()).isEqualTo("SESSION_NOT_FOUND");
        assertThat(body.path("requestId").asText()).isEqualTo(response.header("X-Request-Id"));
    }

    @Test
    void createSessionValidatesRequiredFields() {
        HttpTestClient.Response response = http().postJson("/api/v1/interview/sessions", """
                {"jobTitle": "", "jdText": "", "questionTypes": []}""");
        assertThat(response.status()).isEqualTo(400);
        assertThat(response.json().path("error").path("code").asText()).isEqualTo("INVALID_ARGUMENT");
        assertThat(response.json().path("error").path("details").isObject()).isTrue();
    }

    @Test
    void invalidSpeechModeReturns400() {
        HttpTestClient.Response response = http().postJson("/api/v1/interview/sessions", """
                {"jobTitle": "Data Engineer", "jdText": "Responsibilities\\nBuild pipelines\\nOwn quality",
                 "questionTypes": ["TECHNICAL"], "speechMode": "B3"}""");
        assertThat(response.status()).isEqualTo(400);
        assertThat(response.json().path("error").path("code").asText()).isEqualTo("INVALID_ARGUMENT");
    }

    @Test
    void startReturns409BeforePlanIsReady() {
        // 把 plan 状态改为 GENERATING 后立即 start，应 409 PLAN_NOT_READY。
        JsonNode created = createSession();
        String sessionId = created.path("sessionId").asText();
        waitForPlanReady(sessionId);
        jdbcTemplate.update("UPDATE interview_plan SET status = 'GENERATING' WHERE session_id = ?", sessionId);
        jdbcTemplate.update("UPDATE interview_session SET plan_status = 'GENERATING' WHERE id = ?", sessionId);

        HttpTestClient.Response response = http().postEmpty(
                "/api/v1/interview/sessions/" + sessionId + "/start");
        assertThat(response.status()).isEqualTo(409);
        assertThat(response.json().path("error").path("code").asText()).isEqualTo("PLAN_NOT_READY");
    }

    @Test
    void startReturns409WhenPlanFailed() {
        JsonNode created = createSession();
        String sessionId = created.path("sessionId").asText();
        waitForPlanReady(sessionId);
        jdbcTemplate.update("UPDATE interview_session SET plan_status = 'FAILED' WHERE id = ?", sessionId);

        HttpTestClient.Response response = http().postEmpty(
                "/api/v1/interview/sessions/" + sessionId + "/start");
        assertThat(response.status()).isEqualTo(409);
        assertThat(response.json().path("error").path("code").asText()).isEqualTo("PLAN_FAILED");
    }

    @Test
    void endBeforeStartReturns409() {
        JsonNode created = createSession();
        String sessionId = created.path("sessionId").asText();

        HttpTestClient.Response response = http().postEmpty(
                "/api/v1/interview/sessions/" + sessionId + "/end");
        assertThat(response.status()).isEqualTo(409);
        assertThat(response.json().path("error").path("code").asText()).isEqualTo("SESSION_NOT_ACTIVE");
    }

    @Test
    void retryPlanOnReadyReturns409() {
        JsonNode created = createSession();
        String sessionId = waitForPlanReady(created.path("sessionId").asText());

        HttpTestClient.Response response = http().postEmpty(
                "/api/v1/interview/sessions/" + sessionId + "/plan/retry");
        assertThat(response.status()).isEqualTo(409);
        assertThat(response.json().path("error").path("code").asText()).isEqualTo("PLAN_NOT_READY");
    }

    @Test
    void retryPlanWhileGeneratingIsIdempotent202() {
        JsonNode created = createSession();
        String sessionId = created.path("sessionId").asText();
        // 强制回到 GENERATING（等价于生成仍在进行），retry 应幂等返回 202。
        jdbcTemplate.update("UPDATE interview_plan SET status = 'GENERATING' WHERE session_id = ?", sessionId);
        jdbcTemplate.update("UPDATE interview_session SET plan_status = 'GENERATING' WHERE id = ?", sessionId);

        HttpTestClient.Response response = http().postEmpty(
                "/api/v1/interview/sessions/" + sessionId + "/plan/retry");
        assertThat(response.status()).isEqualTo(202);
        assertThat(response.json().path("planStatus").asText()).isEqualTo("GENERATING");
    }

    @Test
    void retryPlanWhenInvalidJobReturns400() {
        JsonNode created = createSession();
        String sessionId = created.path("sessionId").asText();
        waitForPlanReady(sessionId);
        jdbcTemplate.update("UPDATE interview_session SET plan_status = 'INVALID_JOB' WHERE id = ?", sessionId);

        HttpTestClient.Response response = http().postEmpty(
                "/api/v1/interview/sessions/" + sessionId + "/plan/retry");
        assertThat(response.status()).isEqualTo(400);
        assertThat(response.json().path("error").path("code").asText()).isEqualTo("INVALID_JOB");
    }
}
