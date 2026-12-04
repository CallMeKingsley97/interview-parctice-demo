package com.demo.interview.slice;

import com.demo.interview.common.type.TranscriptClassification;
import com.demo.interview.common.type.TranscriptSource;
import com.demo.interview.conversation.service.TranscriptService;
import com.demo.interview.report.service.ReportGenerationService;
import com.demo.interview.support.HttpTestClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * 报告接口 5.8：READY 形状与接地引用、EMPTY={"emptyReason":"NO_ANSWERS"}、FAILED 可重试、NONE 时 report=null。
 */
class ReportApiTest extends IntegrationTestBase {

    @Autowired
    private TranscriptService transcriptService;

    @Autowired
    private ReportGenerationService reportGenerationService;

    private HttpTestClient http() {
        return new HttpTestClient(port);
    }

    private String insertSession(String status, String reportStatus) {
        String sessionId = "ses_" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        jdbcTemplate.update("""
                INSERT INTO interview_session
                    (id, job_title, jd_text, question_types, language, requested_speech_mode,
                     effective_speech_mode, speech_mode_reason, session_status, plan_status, report_status,
                     question_count, duration_ms, silence_ms, camera_enabled, config_snapshot, version,
                     created_at, updated_at)
                VALUES (?, 'Data Engineer', 'Responsibilities\nBuild pipelines\nOwn quality', 'TECHNICAL',
                        'en-US', 'B1', 'B1', 'requested', ?, 'READY', ?, 4, 900000, 5000, FALSE, '{}', 0,
                        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, sessionId, status, reportStatus);
        return sessionId;
    }

    @Test
    void emptyReportReturnsNoAnswersReason() {
        String sessionId = insertSession("ENDING", "GENERATING");
        reportMapperInsertGenerating(sessionId);

        // 无 ANSWER → EMPTY，不调用评分 Agent。start() 对 GENERATING 行幂等跳过，
        // 这里直接走生成入口验证 EMPTY 分支。
        reportGenerationService.generate(sessionId);
        await().atMost(Duration.ofSeconds(5)).until(() -> "EMPTY".equals(reportStatusOf(sessionId)));

        HttpTestClient.Response response = http().get(
                "/api/v1/interview/sessions/" + sessionId + "/report");
        assertThat(response.status()).isEqualTo(200);
        JsonNode body = response.json();
        assertThat(body.path("reportStatus").asText()).isEqualTo("EMPTY");
        assertThat(body.path("report").path("emptyReason").asText()).isEqualTo("NO_ANSWERS");
        assertThat(body.path("report").has("overallScore")).isFalse();
        assertThat(com.github.tomakehurst.wiremock.client.WireMock.findAll(
                com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor(
                        com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo("/internal/v1/report"))))
                .isEmpty();
    }

    @Test
    void readyReportContainsDimensionsAndGroundedQuotes() {
        String sessionId = insertSession("ENDING", "GENERATING");
        transcriptService.appendFinal(sessionId, "turn_1", 1, 1,
                "I led the billing migration to Azure and cut latency by forty percent.",
                TranscriptSource.B1_ASR);
        transcriptService.updateClassification(sessionId, 1, TranscriptClassification.ANSWER);
        reportMapperInsertGenerating(sessionId);

        reportGenerationService.generate(sessionId);
        await().atMost(Duration.ofSeconds(10)).until(() -> "READY".equals(reportStatusOf(sessionId)));

        HttpTestClient.Response response = http().get(
                "/api/v1/interview/sessions/" + sessionId + "/report");
        assertThat(response.status()).isEqualTo(200);
        JsonNode report = response.json().path("report");
        assertThat(response.json().path("reportStatus").asText()).isEqualTo("READY");
        assertThat(report.path("overallScore").asDouble()).isEqualTo(8.0);
        assertThat(report.path("maxScore").asInt()).isEqualTo(10);
        assertThat(report.path("dimensions")).hasSize(3);
        assertThat(report.path("dimensions").get(0).path("key").asText()).isEqualTo("answer_relevance");
        assertThat(report.path("moves")).hasSize(1);
        assertThat(report.path("reframes")).hasSize(1);
        // 引用必须来自本场 ANSWER 原文。
        assertThat(report.path("reframes").get(0).path("whatYouSaid").asText())
                .isEqualTo("I led the billing migration to Azure and cut latency by forty percent.");
        assertThat(report.path("workedWell").path("quote").asText())
                .isEqualTo("I led the billing migration to Azure and cut latency by forty percent.");
        assertThat(report.path("workedWell").path("quoteSourceSeq").asLong()).isEqualTo(1L);
        assertThat(report.path("speechMode").asText()).isEqualTo("B1");
        assertThat(report.path("transcriptSource").asText()).isEqualTo("B1_ASR");
        assertThat(report.path("headline").asText()).isEqualTo("Solid interview");
        assertThat(report.path("headlineZh").isNull()).isTrue();
        assertThat(report.path("sectionRollup").asText()).isEqualTo("Strong ownership across sections.");
        assertThat(report.path("sectionRollupZh").isNull()).isTrue();
    }

    @Test
    void readyReportKeepsChineseBesideTheEnglishAnswer() {
        com.demo.interview.support.SharedAgent.server().stubFor(
                com.github.tomakehurst.wiremock.client.WireMock.post(
                        com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo("/internal/v1/report"))
                        .atPriority(1)
                        .willReturn(com.github.tomakehurst.wiremock.client.WireMock.aResponse()
                                .withStatus(200)
                                .withHeader("Content-Type", "application/json")
                                .withBody(com.demo.interview.support.StubAgent.scoreJsonWithZh())));
        com.demo.interview.support.SharedAgent.server().stubFor(
                com.github.tomakehurst.wiremock.client.WireMock.post(
                        com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo("/internal/v1/section-rollup"))
                        .atPriority(1)
                        .willReturn(com.github.tomakehurst.wiremock.client.WireMock.aResponse()
                                .withStatus(200)
                                .withHeader("Content-Type", "application/json")
                                .withBody("{\"sectionRollup\":\"Strong ownership across sections.\","
                                        + "\"sectionRollupZh\":\"各题都看得出所有权。\","
                                        + "\"cameraSummary\":\"Engaged throughout.\","
                                        + "\"cameraSummaryZh\":\"全程投入。\"}")));

        String sessionId = insertSession("ENDING", "GENERATING");
        transcriptService.appendFinal(sessionId, "turn_1", 1, 1,
                "I led the billing migration to Azure and cut latency by forty percent.",
                TranscriptSource.B1_ASR);
        transcriptService.updateClassification(sessionId, 1, TranscriptClassification.ANSWER);
        reportMapperInsertGenerating(sessionId);

        reportGenerationService.generate(sessionId);
        await().atMost(Duration.ofSeconds(10)).until(() -> "READY".equals(reportStatusOf(sessionId)));

        JsonNode report = http().get("/api/v1/interview/sessions/" + sessionId + "/report").json().path("report");
        assertThat(report.path("headline").asText()).isEqualTo("Solid interview");
        assertThat(report.path("headlineZh").asText()).isEqualTo("一场扎实的面试");
        assertThat(report.path("summaryZh").asText()).isEqualTo("例子清楚，并且有可衡量的影响。");
        assertThat(report.path("dimensions").get(0).path("reasonZh").asText()).isEqualTo("扣题");
        assertThat(report.path("moves").get(0).path("textZh").asText()).isEqualTo("把结果量化");
        assertThat(report.path("reframes").get(0).path("problemZh").asText()).isEqualTo("开头含糊");
        assertThat(report.path("reframes").get(0).path("sayItLikeThis").asText()).isEqualTo("I led...");
        assertThat(report.path("reframes").get(0).path("sayItLikeThisZh").asText()).isEqualTo("我主导了……");
        assertThat(report.path("reframes").get(0).path("whatYouSaid").asText())
                .isEqualTo("I led the billing migration to Azure and cut latency by forty percent.");
        assertThat(report.path("workedWell").path("summaryZh").asText()).isEqualTo("所有权清楚");
        assertThat(report.path("workedWell").path("quote").asText())
                .isEqualTo("I led the billing migration to Azure and cut latency by forty percent.");
        assertThat(report.path("sectionRollupZh").asText()).isEqualTo("各题都看得出所有权。");
        assertThat(report.path("cameraSummaryZh").asText()).isEqualTo("全程投入。");
    }

    @Test
    void failedReportReturnsRetryableFailure() {
        String sessionId = insertSession("ENDING", "FAILED");
        jdbcTemplate.update("""
                INSERT INTO interview_report (session_id, status, error_message, created_at, updated_at)
                VALUES (?, 'FAILED', 'Report generation timed out', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, sessionId);

        HttpTestClient.Response response = http().get(
                "/api/v1/interview/sessions/" + sessionId + "/report");
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.json().path("reportStatus").asText()).isEqualTo("FAILED");
        assertThat(response.json().path("report").path("message").asText())
                .isEqualTo("Report generation timed out");
        assertThat(response.json().path("report").path("retryable").asBoolean()).isTrue();
    }

    @Test
    void reportBeforeEndIsNull() {
        String sessionId = insertSession("IN_PROGRESS", "NONE");

        HttpTestClient.Response response = http().get(
                "/api/v1/interview/sessions/" + sessionId + "/report");
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.json().path("reportStatus").asText()).isEqualTo("NONE");
        assertThat(response.json().path("report").isNull()).isTrue();
    }

    @Test
    void unknownSessionReturns404() {
        HttpTestClient.Response response = http().get("/api/v1/interview/sessions/ses_missing/report");
        assertThat(response.status()).isEqualTo(404);
        assertThat(response.json().path("error").path("code").asText()).isEqualTo("SESSION_NOT_FOUND");
    }

    private void reportMapperInsertGenerating(String sessionId) {
        jdbcTemplate.update("""
                INSERT INTO interview_report (session_id, status, created_at, updated_at)
                VALUES (?, 'GENERATING', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, sessionId);
    }
}
