package com.demo.interview.speech.b2;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.json.JsonCodec;
import com.demo.interview.speech.SpeechChannelException;
import com.demo.interview.speech.SpeechError;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * GlmTtsClient 调用智谱 glm-tts，把一句面试官文本合成 24000 Hz PCM16。
 */
public class GlmTtsClient {

    /** 官方非流式 PCM 采样率。 */
    static final int SAMPLE_RATE = 24000;

    /** 单次 input 的字数上限。 */
    static final int MAX_INPUT_CHARS = 1024;

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);

    private final InterviewProperties properties;
    private final JsonCodec jsonCodec;
    private final HttpClient httpClient;
    private final InterviewProperties.Azure.Realtime selected;

    public GlmTtsClient(InterviewProperties properties, JsonCodec jsonCodec) {
        this(properties, jsonCodec, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(), null);
    }

    /**
     * @param selected 这一场的 Realtime 配置；为空时读全局本地配置
     */
    public GlmTtsClient(InterviewProperties properties, JsonCodec jsonCodec,
                        InterviewProperties.Azure.Realtime selected) {
        this(properties, jsonCodec, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(), selected);
    }

    GlmTtsClient(InterviewProperties properties, JsonCodec jsonCodec, HttpClient httpClient) {
        this(properties, jsonCodec, httpClient, null);
    }

    GlmTtsClient(InterviewProperties properties, JsonCodec jsonCodec, HttpClient httpClient,
                 InterviewProperties.Azure.Realtime selected) {
        this.properties = properties;
        this.jsonCodec = jsonCodec;
        this.httpClient = httpClient;
        this.selected = selected;
    }

    /**
     * 合成一句文本。超过 1024 字时分段请求，再按顺序拼接 PCM。
     *
     * @param text 要朗读的文本
     * @return 24000 Hz、16 bit、单声道、小端 PCM
     */
    public byte[] synthesize(String text) {
        List<String> parts = splitInput(text);
        if (parts.isEmpty()) {
            throw unavailable("GLM TTS input is empty");
        }
        InterviewProperties.Azure.Realtime realtime = realtime();
        if (realtime == null || isBlank(realtime.endpoint()) || isBlank(realtime.apiKey())) {
            throw unavailable("GLM Realtime is not configured");
        }
        URI uri = speechUri(realtime.endpoint());
        ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        for (String part : parts) {
            byte[] chunk = post(uri, realtime.apiKey(), part);
            pcm.write(chunk, 0, chunk.length);
        }
        if (pcm.size() == 0) {
            throw unavailable("GLM TTS returned no audio");
        }
        return pcm.toByteArray();
    }

    private byte[] post(URI uri, String apiKey, String text) {
        String body = jsonCodec.toJson(Map.of(
                "model", "glm-tts",
                "input", text,
                "voice", "tongtong",
                "response_format", "pcm",
                "stream", false));
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(REQUEST_TIMEOUT)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw unavailable("GLM TTS returned HTTP " + response.statusCode());
            }
            byte[] audio = response.body();
            if (audio == null || audio.length == 0) {
                throw unavailable("GLM TTS returned no audio");
            }
            return audio;
        } catch (SpeechChannelException ex) {
            throw ex;
        } catch (Exception ex) {
            throw unavailable("GLM TTS request failed: " + ex.getMessage());
        }
    }

    /**
     * 由 Realtime WebSocket 地址得到 glm-tts 的 HTTPS 地址。查询参数不带过去。
     *
     * @param endpoint Realtime 端点
     * @return /audio/speech 地址
     */
    static URI speechUri(String endpoint) {
        String http = endpoint == null ? "" : endpoint.trim();
        if (http.startsWith("wss://")) {
            http = "https://" + http.substring("wss://".length());
        } else if (http.startsWith("ws://")) {
            http = "http://" + http.substring("ws://".length());
        }
        URI uri = URI.create(http);
        String path = uri.getPath() == null ? "" : uri.getPath();
        if (path.endsWith("/realtime")) {
            path = path.substring(0, path.length() - "/realtime".length()) + "/audio/speech";
        } else {
            path = "/api/paas/v4/audio/speech";
        }
        try {
            return new URI(uri.getScheme(), uri.getUserInfo(), uri.getHost(), uri.getPort(), path, null, null);
        } catch (URISyntaxException ex) {
            throw unavailable("Invalid GLM Realtime endpoint");
        }
    }

    /**
     * 按句号、问号、叹号或空格把文本切成不超过 1024 字的片段。
     *
     * @param text 原文
     * @return 片段，空文本返回空列表
     */
    static List<String> splitInput(String text) {
        String trimmed = text == null ? "" : text.trim();
        List<String> parts = new ArrayList<>();
        int start = 0;
        while (start < trimmed.length()) {
            int end = Math.min(start + MAX_INPUT_CHARS, trimmed.length());
            if (end < trimmed.length()) {
                int breakAt = lastBreak(trimmed, start, end);
                if (breakAt > start) {
                    end = breakAt;
                }
            }
            String part = trimmed.substring(start, end).trim();
            if (!part.isEmpty()) {
                parts.add(part);
            }
            start = end;
            while (start < trimmed.length() && Character.isWhitespace(trimmed.charAt(start))) {
                start++;
            }
        }
        return parts;
    }

    private static int lastBreak(String text, int start, int end) {
        for (int i = end - 1; i > start; i--) {
            char c = text.charAt(i);
            if (c == '.' || c == '!' || c == '?' || c == '\n' || c == '。' || c == '！' || c == '？') {
                return i + 1;
            }
        }
        int space = text.lastIndexOf(' ', end - 1);
        if (space > start) {
            return space;
        }
        return end;
    }

    private InterviewProperties.Azure.Realtime realtime() {
        if (selected != null) {
            return selected;
        }
        InterviewProperties.Azure azure = properties.azure();
        return azure == null ? null : azure.realtime();
    }

    private static SpeechChannelException unavailable(String message) {
        return new SpeechChannelException(new SpeechError(
                SpeechError.SPEECH_SYNTHESIS_FAILED, message, false, true));
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
