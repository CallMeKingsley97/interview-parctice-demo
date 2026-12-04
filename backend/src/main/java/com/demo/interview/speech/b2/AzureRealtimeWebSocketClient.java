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
        return httpClient.newWebSocketBuilder()
                .header("api-key", realtime.apiKey())
                .connectTimeout(CONNECT_TIMEOUT)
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
        if (!containsQueryParam(builder.toString(), "deployment") && !isBlank(realtime.deployment())) {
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

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
