package com.demo.interview.speech.b2;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.json.JsonCodec;
import com.demo.interview.speech.SpeechChannelException;
import com.demo.interview.speech.SpeechError;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;

/**
 * AzureRealtimeWebSocketClient 用 JDK HttpClient 维护一条 Azure Realtime WebSocket 连接。
 */
public class AzureRealtimeWebSocketClient {

    // 与 RealtimeSpeechChannel 等待 WebSocket 建连的 5s 对齐；不复用 agent 的短连接超时。
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    private final InterviewProperties properties;
    private final JsonCodec jsonCodec;
    private final HttpClient httpClient;
    private volatile WebSocket webSocket;

    public AzureRealtimeWebSocketClient(InterviewProperties properties, JsonCodec jsonCodec) {
        this.properties = properties;
        this.jsonCodec = jsonCodec;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
    }

    /**
     * 建立连接，等待 onOpen。
     *
     * @param listener WebSocket 监听器
     * @return 连接完成 future
     */
    public CompletableFuture<WebSocket> connect(WebSocket.Listener listener) {
        InterviewProperties.Azure azure = properties.azure();
        InterviewProperties.Azure.Realtime realtime = azure == null ? null : azure.realtime();
        if (realtime == null || isBlank(realtime.endpoint()) || isBlank(realtime.apiKey())) {
            return CompletableFuture.failedFuture(unavailable("Azure Realtime is not configured"));
        }
        URI uri = buildUri(realtime);
        // thenApply 保证调用方 future.get() 成功返回时 webSocket 一定已赋值。
        // Azure / OpenAI 继续用 api-key；智谱 GLM 只接受 Authorization: Bearer。
        WebSocket.Builder builder = httpClient.newWebSocketBuilder()
                .connectTimeout(CONNECT_TIMEOUT);
        if (isGlmHost(realtime.endpoint())) {
            builder.header("Authorization", "Bearer " + realtime.apiKey());
        } else {
            builder.header("api-key", realtime.apiKey());
        }
        return builder
                .buildAsync(uri, listener)
                .thenApply(socket -> {
                    this.webSocket = socket;
                    return socket;
                });
    }

    /**
     * 发送 JSON 事件并等待发送完成。
     *
     * @param event 事件
     */
    public void send(Map<String, Object> event) {
        WebSocket socket = this.webSocket;
        if (socket == null) {
            throw unavailable("Azure Realtime WebSocket is not connected");
        }
        try {
            socket.sendText(jsonCodec.toJson(event), true).get(3, TimeUnit.SECONDS);
        } catch (Exception ex) {
            throw new SpeechChannelException(new SpeechError(
                    SpeechError.SPEECH_CHANNEL_UNAVAILABLE,
                    "Failed to send Realtime event: " + ex.getMessage(), true, true), ex);
        }
    }

    /**
     * 关闭连接。
     */
    public void close() {
        WebSocket socket = this.webSocket;
        this.webSocket = null;
        if (socket != null) {
            try {
                socket.sendClose(WebSocket.NORMAL_CLOSURE, "closed");
            } catch (Exception ignored) {
                // best-effort close
            }
            socket.abort();
        }
    }

    public boolean isOpen() {
        return webSocket != null && !webSocket.isOutputClosed();
    }

    /**
     * 当前配置的 Realtime 地址是否指向智谱 GLM。
     *
     * @return 主机为 bigmodel.cn 时返回 true
     */
    public boolean usesGlm() {
        InterviewProperties.Azure azure = properties.azure();
        InterviewProperties.Azure.Realtime realtime = azure == null ? null : azure.realtime();
        return realtime != null && isGlmHost(realtime.endpoint());
    }

    /**
     * GLM 的模型名放在 deployment 配置里，随 session.update 发送，不进 URL。
     *
     * @return 模型名，未配置时用 glm-realtime-flash
     */
    public String glmModel() {
        InterviewProperties.Azure azure = properties.azure();
        InterviewProperties.Azure.Realtime realtime = azure == null ? null : azure.realtime();
        if (realtime == null || isBlank(realtime.deployment())) {
            return "glm-realtime-flash";
        }
        return realtime.deployment();
    }

    private URI buildUri(InterviewProperties.Azure.Realtime realtime) {
        String endpoint = realtime.endpoint();
        if (endpoint.startsWith("https://")) {
            endpoint = "wss://" + endpoint.substring("https://".length());
        } else if (endpoint.startsWith("http://")) {
            endpoint = "ws://" + endpoint.substring("http://".length());
        }
        if (!endpoint.startsWith("ws://") && !endpoint.startsWith("wss://")) {
            throw unavailable("Azure Realtime endpoint must be a ws(s) or http(s) URL");
        }
        String normalized = stripTrailingSlash(endpoint);
        StringBuilder builder = new StringBuilder(normalized);
        boolean hasQuery = normalized.contains("?");
        // Azure 门户给出的 endpoint 只到主机名时，补官方 Realtime 路径与查询参数。
        if (!hasQuery && normalized.endsWith(".openai.azure.com")) {
            builder.append("/openai/realtime");
        }
        char separator = builder.indexOf("?") >= 0 ? '&' : '?';
        if (!containsQueryParam(builder.toString(), "api-version") && !isBlank(realtime.apiVersion())) {
            builder.append(separator).append("api-version=").append(realtime.apiVersion());
            separator = '&';
        }
        // GLM 把模型名放在 session.update，URL 上再带 deployment 会被拒绝。
        if (!isGlmHost(realtime.endpoint())
                && !containsQueryParam(builder.toString(), "deployment")
                && !isBlank(realtime.deployment())) {
            builder.append(separator).append("deployment=").append(realtime.deployment());
        }
        try {
            return URI.create(builder.toString());
        } catch (Exception ex) {
            throw unavailable("Invalid Azure Realtime endpoint");
        }
    }

    private static String stripTrailingSlash(String value) {
        String result = value;
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private static boolean containsQueryParam(String uri, String name) {
        int question = uri.indexOf('?');
        if (question < 0) {
            return false;
        }
        String query = uri.substring(question + 1);
        for (String part : query.split("&")) {
            if (part.equals(name) || part.startsWith(name + "=")) {
                return true;
            }
        }
        return false;
    }

    private SpeechChannelException unavailable(String message) {
        return new SpeechChannelException(new SpeechError(
                SpeechError.SPEECH_CHANNEL_UNAVAILABLE, message, true, true));
    }

    private static boolean isGlmHost(String endpoint) {
        if (endpoint == null || endpoint.isBlank()) {
            return false;
        }
        String http = endpoint;
        if (http.startsWith("wss://")) {
            http = "https://" + http.substring("wss://".length());
        } else if (http.startsWith("ws://")) {
            http = "http://" + http.substring("ws://".length());
        }
        try {
            String host = URI.create(http).getHost();
            return host != null && (host.equals("bigmodel.cn") || host.endsWith(".bigmodel.cn"));
        } catch (Exception ex) {
            return false;
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
