package com.demo.interview.agent;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.json.JsonCodec;
import com.demo.interview.common.type.QuestionType;
import com.demo.interview.common.type.TranscriptClassification;
import com.demo.interview.support.TestProperties;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * AgentClient / AgentRetryPolicy 契约测试（WireMock）：
 * 固定 /internal/v1/* 路径、按任务读超时、调用次数（plan=1 由上层重试、dialogue=首次+1、snapshot=1）、
 * 5xx/超时/非法 JSON 映射为 AgentException。
 */
class AgentClientContractTest {

    private static WireMockServer server;
    private static JsonCodec jsonCodec;

    private AgentClient client;
    private AgentClient fastTimeoutClient;

    @BeforeAll
    static void startServer() {
        server = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        server.start();
        jsonCodec = new JsonCodec(JsonMapper.builder().build());
    }

    @AfterAll
    static void stopServer() {
        server.stop();
    }

    @BeforeEach
    void reset() {
        server.resetAll();
        client = newClient(TestProperties.defaults());
        // 对话 500ms / 小节 800ms / 报告 1000ms，用于验证按任务超时。
        InterviewProperties fast = TestProperties.withAgent(TestProperties.defaults(),
                new InterviewProperties.Agent("http://localhost:" + server.port(), 500,
                        500, 800, 1000, 1, 8, ""));
        fastTimeoutClient = new AgentClient(fast, jsonCodec, new AgentRetryPolicy());
    }

    private static AgentClient newClient(InterviewProperties props) {
        InterviewProperties withUrl = TestProperties.withAgent(props,
                new InterviewProperties.Agent("http://localhost:" + server.port(),
                        props.agent().connectTimeoutMs(), props.agent().dialogueReadTimeoutMs(),
                        props.agent().summaryReadTimeoutMs(), props.agent().reportReadTimeoutMs(),
                        props.agent().dialogueMaxRetries(), props.agent().maxConcurrentCalls(),
                        props.agent().internalToken()));
        return new AgentClient(withUrl, jsonCodec, new AgentRetryPolicy());
    }

    private static final String PLAN_JSON = "{\"seniority\":\"Senior\",\"candidateBrief\":\"Brief\","
            + "\"roleSummary\":\"Role\",\"fitSummary\":{\"strengths\":[],\"gaps\":[]},"
            + "\"slots\":[{\"slotNo\":1,\"question\":\"Tell me about yourself?\",\"profileHook\":null}]}";

    private static final String CLASSIFY_JSON = "{\"classification\":\"ANSWER\","
            + "\"followDecision\":\"NEXT\",\"gap\":null,\"quote\":null}";

    private static AgentDtos.PlanRequest planRequest() {
        return new AgentDtos.PlanRequest("Engineer", "ACME", "Build things", "Resume", "en-US",
                List.of(new AgentDtos.SlotInput(1, QuestionType.INTRODUCTORY, "focus", "competency")));
    }

    @Test
    void planUsesInternalV1PathAndSendsContractShapedBody() {
        server.stubFor(any(urlEqualTo("/internal/v1/plan"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(PLAN_JSON)));

        AgentDtos.PlanResponse response = client.plan(planRequest());

        assertThat(response.seniority()).isEqualTo("Senior");
        assertThat(response.slots()).hasSize(1);
        server.verify(1, postRequestedFor(urlEqualTo("/internal/v1/plan"))
                .withHeader("X-Model-Profile", equalTo("local"))
                .withRequestBody(matchingJsonPath("$.jobTitle", equalTo("Engineer")))
                .withRequestBody(matchingJsonPath("$.slots[0].type", equalTo("INTRODUCTORY"))));
    }

    @Test
    void planSendsRemoteProfileHeader() {
        server.stubFor(any(urlEqualTo("/internal/v1/plan"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(PLAN_JSON)));

        client.plan(planRequest(), "remote");

        server.verify(1, postRequestedFor(urlEqualTo("/internal/v1/plan"))
                .withHeader("X-Model-Profile", equalTo("remote")));
    }

    @Test
    void planIsSingleCallSoUpperLayerOwnsTotalAttempts() {
        // CR-003 回归：AgentClient.plan 不再内层重试；总尝试数由 PlanGenerationService 首次+3 控制。
        server.stubFor(any(urlEqualTo("/internal/v1/plan"))
                .willReturn(aResponse().withStatus(500)));

        assertThatThrownBy(() -> client.plan(planRequest()))
                .isInstanceOf(AgentException.class)
                .hasMessage("Agent returned HTTP 500");
        server.verify(1, postRequestedFor(urlEqualTo("/internal/v1/plan")));
    }

    @Test
    void httpErrorKeepsAgentMessage() {
        server.stubFor(any(urlEqualTo("/internal/v1/plan"))
                .willReturn(aResponse().withStatus(504).withHeader("Content-Type", "application/json")
                        .withBody("{\"error\":{\"code\":\"MODEL_TIMEOUT\",\"message\":\"Model call timed out\"}}")));

        assertThatThrownBy(() -> client.plan(planRequest()))
                .isInstanceOf(AgentException.class)
                .hasMessage("Model call timed out (HTTP 504)");
    }

    @Test
    void classifyRetriesOnceOnRetryable5xx() {
        server.stubFor(any(urlEqualTo("/internal/v1/classify"))
                .inScenario("retry")
                .whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(503))
                .willSetStateTo("ok"));
        server.stubFor(any(urlEqualTo("/internal/v1/classify"))
                .inScenario("retry")
                .whenScenarioStateIs("ok")
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(CLASSIFY_JSON)));

        AgentDtos.ClassifyResponse response = client.classify(
                new AgentDtos.ClassifyRequest("Question?", "Answer text", 1, 0, null));

        assertThat(response.classification()).isEqualTo(TranscriptClassification.ANSWER);
        // dialogue 首次 + 1 次重试 = 2 次。
        server.verify(2, postRequestedFor(urlEqualTo("/internal/v1/classify")));
    }

    @Test
    void snapshotDoesNotRetry() {
        server.stubFor(any(urlEqualTo("/internal/v1/snapshot-analysis"))
                .willReturn(aResponse().withStatus(500)));

        assertThatThrownBy(() -> client.analyzeSnapshot(
                new AgentDtos.SnapshotRequest(5, "image/png", "abc")))
                .isInstanceOf(AgentException.class)
                .satisfies(ex -> {
                    AgentException agent = (AgentException) ex;
                    assertThat(agent.task()).isEqualTo("snapshot-analysis");
                    assertThat(agent.retryable()).isTrue();
                });
        server.verify(1, postRequestedFor(urlEqualTo("/internal/v1/snapshot-analysis")));
    }

    @Test
    void illegalJsonMapsToAgentException() {
        server.stubFor(any(urlEqualTo("/internal/v1/classify"))
                .willReturn(aResponse().withStatus(200).withBody("{not-json")));

        assertThatThrownBy(() -> client.classify(new AgentDtos.ClassifyRequest("Q", "A", 1, 0, null)))
                .isInstanceOf(AgentException.class);
    }

    @Test
    void fiveHundredMapsToAgentExceptionWithTask() {
        server.stubFor(any(urlEqualTo("/internal/v1/follow-up"))
                .willReturn(aResponse().withStatus(503).withBody("busy")));

        assertThatThrownBy(() -> client.followUp(
                new AgentDtos.FollowUpRequest("Q", "A", "quote", null, 0)))
                .isInstanceOf(AgentException.class)
                .satisfies(ex -> {
                    AgentException agent = (AgentException) ex;
                    assertThat(agent.task()).isEqualTo("follow-up");
                    assertThat(agent.retryable()).isTrue();
                });
    }

    @Test
    void emptyBodyMapsToAgentException() {
        server.stubFor(any(urlEqualTo("/internal/v1/report"))
                .willReturn(aResponse().withStatus(200).withBody(" ")));

        assertThatThrownBy(() -> client.score(new AgentDtos.ScoreRequest(null, List.of())))
                .isInstanceOf(AgentException.class);
    }

    @Test
    void dialogueReadTimeoutIsApplied() {
        // 对话超时 500ms，响应延迟 1500ms：首次+1 次重试应在约 1s 内失败，而不是等满 1.5s。
        server.stubFor(any(urlEqualTo("/internal/v1/classify"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withFixedDelay(1500).withBody(CLASSIFY_JSON)));

        long start = System.nanoTime();
        assertThatThrownBy(() -> fastTimeoutClient.classify(
                new AgentDtos.ClassifyRequest("Q", "A", 1, 0, null)))
                .isInstanceOf(AgentException.class);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertThat(elapsedMs).isLessThan(1500);
    }

    @Test
    void planTimeoutUsesPlanTimeoutNotDialogueTimeout() {
        // 计划超时 10000ms、对话 500ms：延迟 800ms 的计划应成功。
        server.stubFor(any(urlEqualTo("/internal/v1/plan"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withFixedDelay(800).withBody(PLAN_JSON)));

        assertThat(fastTimeoutClient.plan(planRequest()).seniority()).isEqualTo("Senior");
    }

    @Test
    void reportTimeoutUsesReportTimeout() {
        // 报告超时 1000ms、对话 500ms：延迟 800ms 的评分应成功。
        server.stubFor(any(urlEqualTo("/internal/v1/report"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withFixedDelay(800)
                        .withBody("{\"headline\":\"H\",\"summary\":\"S\",\"dimensions\":[],"
                                + "\"moves\":[],\"reframes\":[],\"workedWell\":null}")));

        AgentDtos.ScoreResponse score = fastTimeoutClient.score(
                new AgentDtos.ScoreRequest(null, List.of()));
        assertThat(score.headline()).isEqualTo("H");
    }
}
