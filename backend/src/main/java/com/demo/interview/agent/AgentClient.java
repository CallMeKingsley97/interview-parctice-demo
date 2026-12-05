package com.demo.interview.agent;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.json.JsonCodec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * AgentClient 后端调用 Python Agent 的唯一出口：固定 /internal/v1/*、按任务读超时、重试与错误映射。
 */
@Component
public class AgentClient {

    private static final Logger log = LoggerFactory.getLogger(AgentClient.class);

    private static final String PLAN_PATH = "/internal/v1/plan";
    private static final String CLASSIFY_PATH = "/internal/v1/classify";
    private static final String CLARIFY_PATH = "/internal/v1/clarify";
    private static final String FOLLOW_UP_PATH = "/internal/v1/follow-up";
    private static final String SECTION_SUMMARY_PATH = "/internal/v1/section-summary";
    private static final String SNAPSHOT_ANALYSIS_PATH = "/internal/v1/snapshot-analysis";
    private static final String SECTION_ROLLUP_PATH = "/internal/v1/section-rollup";
    private static final String REPORT_PATH = "/internal/v1/report";
    private static final String MODEL_OPTIONS_PATH = "/internal/v1/model-options";

    private static final long PERMIT_TIMEOUT_SECONDS = 3;

    private final InterviewProperties properties;
    private final JsonCodec jsonCodec;
    private final HttpClient httpClient;
    private final ConcurrentHashMap<Long, RestClient> clientsByReadTimeout = new ConcurrentHashMap<>();
    private final Semaphore permits;
    private final AgentRetryPolicy retryPolicy;

    public AgentClient(InterviewProperties properties, JsonCodec jsonCodec, AgentRetryPolicy retryPolicy) {
        this.properties = properties;
        this.jsonCodec = jsonCodec;
        this.retryPolicy = retryPolicy;
        // uvicorn 不接受 h2c Upgrade。固定 HTTP/1.1，避免每次调用先打出升级失败日志。
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofMillis(properties.agent().connectTimeoutMs()))
                .build();
        this.permits = new Semaphore(properties.agent().maxConcurrentCalls());
    }

    /**
     * 写计划：读超时取合同 {@code interview.plan.timeout-ms}；重试由
     * {@code PlanGenerationService} 统一执行「首次+3」，此处单次调用。
     */
    public AgentDtos.PlanResponse plan(AgentDtos.PlanRequest request) {
        return plan(request, "local");
    }

    /**
     * @param textModel local 或 remote
     */
    public AgentDtos.PlanResponse plan(AgentDtos.PlanRequest request, String textModel) {
        return post("plan", PLAN_PATH, request, AgentDtos.PlanResponse.class,
                properties.plan().timeoutMs(), 0, textModel);
    }

    public AgentDtos.ClassifyResponse classify(AgentDtos.ClassifyRequest request) {
        return classify(request, "local");
    }

    public AgentDtos.ClassifyResponse classify(AgentDtos.ClassifyRequest request, String textModel) {
        return post("classify", CLASSIFY_PATH, request, AgentDtos.ClassifyResponse.class,
                properties.agent().dialogueReadTimeoutMs(), properties.agent().dialogueMaxRetries(), textModel);
    }

    public AgentDtos.TextResponse clarify(AgentDtos.ClarifyRequest request) {
        return clarify(request, "local");
    }

    public AgentDtos.TextResponse clarify(AgentDtos.ClarifyRequest request, String textModel) {
        return post("clarify", CLARIFY_PATH, request, AgentDtos.TextResponse.class,
                properties.agent().dialogueReadTimeoutMs(), properties.agent().dialogueMaxRetries(), textModel);
    }

    public AgentDtos.TextResponse followUp(AgentDtos.FollowUpRequest request) {
        return followUp(request, "local");
    }

    public AgentDtos.TextResponse followUp(AgentDtos.FollowUpRequest request, String textModel) {
        return post("follow-up", FOLLOW_UP_PATH, request, AgentDtos.TextResponse.class,
                properties.agent().dialogueReadTimeoutMs(), properties.agent().dialogueMaxRetries(), textModel);
    }

    public AgentDtos.SectionResponse sectionSummary(AgentDtos.SectionRequest request) {
        return sectionSummary(request, "local");
    }

    public AgentDtos.SectionResponse sectionSummary(AgentDtos.SectionRequest request, String textModel) {
        return post("section-summary", SECTION_SUMMARY_PATH, request, AgentDtos.SectionResponse.class,
                properties.agent().summaryReadTimeoutMs(), properties.agent().dialogueMaxRetries(), textModel);
    }

    public AgentDtos.SnapshotResponse analyzeSnapshot(AgentDtos.SnapshotRequest request) {
        return analyzeSnapshot(request, "local");
    }

    public AgentDtos.SnapshotResponse analyzeSnapshot(AgentDtos.SnapshotRequest request, String textModel) {
        return post("snapshot-analysis", SNAPSHOT_ANALYSIS_PATH, request, AgentDtos.SnapshotResponse.class,
                properties.agent().summaryReadTimeoutMs(), 0, textModel);
    }

    public AgentDtos.RollupResponse rollup(AgentDtos.RollupRequest request) {
        return rollup(request, "local");
    }

    public AgentDtos.RollupResponse rollup(AgentDtos.RollupRequest request, String textModel) {
        return post("section-rollup", SECTION_ROLLUP_PATH, request, AgentDtos.RollupResponse.class,
                properties.agent().summaryReadTimeoutMs(), properties.agent().dialogueMaxRetries(), textModel);
    }

    public AgentDtos.ScoreResponse score(AgentDtos.ScoreRequest request) {
        return score(request, "local");
    }

    public AgentDtos.ScoreResponse score(AgentDtos.ScoreRequest request, String textModel) {
        return post("report", REPORT_PATH, request, AgentDtos.ScoreResponse.class,
                properties.agent().reportReadTimeoutMs(), properties.agent().dialogueMaxRetries(), textModel);
    }

    /**
     * 询问 Agent 文字模型两端是否已配置。Agent 没有应答时，远端视为不可用，本地保持可选。
     *
     * @return 两端是否可用
     */
    public TextModelAvailability textModels() {
        try {
            String body = clientFor(1000).get()
                    .uri(MODEL_OPTIONS_PATH)
                    .retrieve()
                    .body(String.class);
            if (body == null || body.isBlank()) {
                return new TextModelAvailability(true, false);
            }
            JsonNode node = jsonCodec.fromJson(body, JsonNode.class);
            boolean local = !node.has("local") || node.path("local").asBoolean();
            boolean remote = node.has("remote") && node.path("remote").asBoolean();
            return new TextModelAvailability(local, remote);
        } catch (RuntimeException ex) {
            log.debug("Text model options unavailable: {}", ex.getMessage());
            return new TextModelAvailability(true, false);
        }
    }

    private <T> T post(String task, String path, Object request, Class<T> responseType,
                       long readTimeoutMs, int retries, String textModel) {
        int attempts = Math.max(1, retries + 1);
        return retryPolicy.execute(attempts,
                () -> doPost(task, path, request, responseType, readTimeoutMs, textModel));
    }

    private <T> T doPost(String task, String path, Object request, Class<T> responseType,
                         long readTimeoutMs, String textModel) {
        boolean acquired = false;
        try {
            acquired = permits.tryAcquire(PERMIT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!acquired) {
                throw new AgentException(task, "Agent concurrency limit reached", true, true);
            }
            String body = clientFor(readTimeoutMs).post()
                    .uri(path)
                    .header("X-Model-Profile", profileHeader(textModel))
                    .body(jsonCodec.toJson(request))
                    .retrieve()
                    .body(String.class);
            if (body == null || body.isBlank()) {
                throw new AgentException(task, "Agent returned an empty body", true, false);
            }
            return jsonCodec.fromJson(body, responseType);
        } catch (AgentException ex) {
            throw ex;
        } catch (RestClientResponseException ex) {
            boolean retryable = ex.getStatusCode().is5xxServerError();
            throw new AgentException(task, httpFailureMessage(ex), retryable, false, ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AgentException(task, "Interrupted while waiting for Agent permit", false, true, ex);
        } catch (RuntimeException ex) {
            throw new AgentException(task, "Agent call failed: " + ex.getMessage(), true, true, ex);
        } finally {
            if (acquired) {
                permits.release();
            }
        }
    }

    /**
     * 按读超时获取（或创建）RestClient；同一超时值复用同一实例，RestClient 线程安全。
     */
    private RestClient clientFor(long readTimeoutMs) {
        return clientsByReadTimeout.computeIfAbsent(readTimeoutMs, timeout -> {
            JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
            requestFactory.setReadTimeout(Duration.ofMillis(timeout));
            RestClient.Builder builder = RestClient.builder()
                    .baseUrl(properties.agent().baseUrl())
                    .requestFactory(requestFactory)
                    .defaultHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE);
            if (properties.agent().internalToken() != null && !properties.agent().internalToken().isBlank()) {
                builder.defaultHeader("X-Internal-Token", properties.agent().internalToken());
            }
            return builder.build();
        });
    }

    private String httpFailureMessage(RestClientResponseException ex) {
        int status = ex.getStatusCode().value();
        String fallback = "Agent returned HTTP " + status;
        String body = ex.getResponseBodyAsString();
        if (body == null || body.isBlank()) {
            return fallback;
        }
        try {
            JsonNode message = jsonCodec.fromJson(body, JsonNode.class).path("error").path("message");
            if (message.isTextual() && !message.asText().isBlank()) {
                return message.asText().trim() + " (HTTP " + status + ")";
            }
        } catch (RuntimeException ignored) {
            // 非 JSON 错误体仍用状态码。
        }
        return fallback;
    }

    private static String profileHeader(String textModel) {
        return textModel != null && textModel.equalsIgnoreCase("remote") ? "remote" : "local";
    }

    /**
     * Agent 上文字模型两端是否已配置。
     *
     * @param local  本地模型已配置
     * @param remote 远端模型已配置
     */
    public record TextModelAvailability(boolean local, boolean remote) {
    }
}
