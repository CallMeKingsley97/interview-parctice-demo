package com.demo.interview.support;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;

/**
 * StubAgent 为集成测试提供 Agent 合同响应（/internal/v1/*），配合 WireMock 使用。
 *
 * <p>所有响应遵循合同第 7 节；测试可按需 patch 某个端点制造失败。</p>
 */
public final class StubAgent {

    private StubAgent() {
    }

    /** 启动一个动态端口的 WireMock，并把静态 DSL 指向该实例。 */
    public static WireMockServer start() {
        WireMockServer server = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        server.start();
        com.github.tomakehurst.wiremock.client.WireMock.configureFor("localhost", server.port());
        return server;
    }

    /** 注册全部成功响应。 */
    public static void stubAllSuccess(WireMockServer server) {
        server.resetAll();
        server.stubFor(any(urlEqualTo("/internal/v1/plan"))
                .willReturn(ok(planJson())));
        server.stubFor(any(urlEqualTo("/internal/v1/classify"))
                .willReturn(ok("{\"classification\":\"ANSWER\",\"followDecision\":\"NEXT\","
                        + "\"gap\":null,\"quote\":null}")));
        server.stubFor(any(urlEqualTo("/internal/v1/clarify"))
                .willReturn(ok("{\"text\":\"Could you clarify what you mean by the scope?\"}")));
        server.stubFor(any(urlEqualTo("/internal/v1/follow-up"))
                .willReturn(ok("{\"text\":\"What was the measurable outcome of that action?\"}")));
        server.stubFor(any(urlEqualTo("/internal/v1/section-summary"))
                .willReturn(ok("{\"slotNo\":1,\"text\":\"Summarised answer for the slot.\"}")));
        server.stubFor(any(urlEqualTo("/internal/v1/snapshot-analysis"))
                .willReturn(ok("{\"minuteMark\":5,\"text\":\"Candidate is engaged.\"}")));
        server.stubFor(any(urlEqualTo("/internal/v1/section-rollup"))
                .willReturn(ok("{\"sectionRollup\":\"Strong ownership across sections.\","
                        + "\"cameraSummary\":\"Engaged throughout.\"}")));
        server.stubFor(any(urlEqualTo("/internal/v1/report"))
                .willReturn(ok(scoreJson())));
    }

    /**
     * 用更高优先级覆盖计划响应，让槽数和本次请求一致。
     *
     * @param server    WireMock
     * @param slotCount 返回的槽数，1 到 10
     */
    public static void stubPlan(WireMockServer server, int slotCount) {
        server.stubFor(any(urlEqualTo("/internal/v1/plan"))
                .atPriority(1)
                .willReturn(ok(planJson(slotCount))));
    }

    /** 合法 plan 响应：15 分钟初始 10 槽、问句、无 hook（测试简历为空）。 */
    public static String planJson() {
        return planJson(10);
    }

    /**
     * @param slotCount 槽数，1 到内置问句条数
     * @return 计划 JSON
     */
    public static String planJson(int slotCount) {
        String[] questions = {
                "Tell me about your background?",
                "How do you handle conflict in a team?",
                "Describe a project you owned?",
                "What trade-offs did you make in your last design?",
                "How did you decide what to do first?",
                "What would you check when a number arrives late?",
                "How do you keep a pipeline from drifting?",
                "Could you walk through a data quality failure?",
                "What would you measure after a schema change?",
                "How do you explain a trade-off to the team?"
        };
        int count = Math.min(slotCount, questions.length);
        StringBuilder slots = new StringBuilder();
        for (int index = 0; index < count; index++) {
            if (index > 0) {
                slots.append(',');
            }
            slots.append("{\"slotNo\":").append(index + 1)
                    .append(",\"question\":\"").append(questions[index])
                    .append("\",\"profileHook\":null}");
        }
        return "{\"seniority\":\"Senior\",\"candidateBrief\":\"Backend engineer with platform experience.\","
                + "\"roleSummary\":\"Data platform ownership.\","
                + "\"fitSummary\":{\"strengths\":[\"Azure\"],\"gaps\":[\"Streaming\"]},"
                + "\"slots\":[" + slots + "]}";
    }

    /** 合法 score 响应：三维、来源 seq 由测试数据决定（seq=1）。 */
    public static String scoreJson() {
        return "{\"headline\":\"Solid interview\",\"summary\":\"Clear examples with measurable impact.\","
                + "\"dimensions\":["
                + "{\"key\":\"answer_relevance\",\"score\":8,\"reason\":\"Relevant\",\"sourceSeqs\":[1]},"
                + "{\"key\":\"answer_structure\",\"score\":7,\"reason\":\"Structured\",\"sourceSeqs\":[1]},"
                + "{\"key\":\"specific_examples\",\"score\":9,\"reason\":\"Specific\",\"sourceSeqs\":[1]}],"
                + "\"moves\":[{\"text\":\"Quantify outcomes\",\"dimensionKey\":\"answer_relevance\","
                + "\"sourceSeqs\":[1]}],"
                + "\"reframes\":[{\"problem\":\"Vague opening\",\"sayItLikeThis\":\"I led...\","
                + "\"sourceSeqs\":[1]}],"
                + "\"workedWell\":{\"summary\":\"Clear ownership\",\"sourceSeqs\":[1]}}";
    }

    /** 带简体中文的 score 响应。英文说法和引用仍由后端接地，不从这里取原话。 */
    public static String scoreJsonWithZh() {
        return "{\"headline\":\"Solid interview\",\"headlineZh\":\"一场扎实的面试\","
                + "\"summary\":\"Clear examples with measurable impact.\","
                + "\"summaryZh\":\"例子清楚，并且有可衡量的影响。\","
                + "\"dimensions\":["
                + "{\"key\":\"answer_relevance\",\"score\":8,\"reason\":\"Relevant\",\"reasonZh\":\"扣题\","
                + "\"sourceSeqs\":[1]},"
                + "{\"key\":\"answer_structure\",\"score\":7,\"reason\":\"Structured\",\"reasonZh\":\"有结构\","
                + "\"sourceSeqs\":[1]},"
                + "{\"key\":\"specific_examples\",\"score\":9,\"reason\":\"Specific\",\"reasonZh\":\"具体\","
                + "\"sourceSeqs\":[1]}],"
                + "\"moves\":[{\"text\":\"Quantify outcomes\",\"textZh\":\"把结果量化\","
                + "\"dimensionKey\":\"answer_relevance\",\"sourceSeqs\":[1]}],"
                + "\"reframes\":[{\"problem\":\"Vague opening\",\"problemZh\":\"开头含糊\","
                + "\"sayItLikeThis\":\"I led...\",\"sayItLikeThisZh\":\"我主导了……\","
                + "\"sourceSeqs\":[1]}],"
                + "\"workedWell\":{\"summary\":\"Clear ownership\",\"summaryZh\":\"所有权清楚\",\"sourceSeqs\":[1]}}";
    }

    private static com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder ok(String body) {
        return aResponse().withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(body);
    }
}
