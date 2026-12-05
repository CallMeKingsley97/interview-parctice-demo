package com.demo.interview.speech.b2;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.json.JsonCodec;
import com.demo.interview.speech.SpeechChannelException;
import com.demo.interview.support.TestProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * glm-tts 地址、分段和 HTTP 请求体。不访问智谱。
 */
class GlmTtsClientTest {

    private HttpServer server;
    private final List<byte[]> bodies = new ArrayList<>();
    private final AtomicInteger calls = new AtomicInteger();

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/paas/v4/audio/speech", exchange -> {
            calls.incrementAndGet();
            bodies.add(exchange.getRequestBody().readAllBytes());
            byte[] audio = new byte[]{1, 0, 2, 0};
            exchange.sendResponseHeaders(200, audio.length);
            exchange.getResponseBody().write(audio);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void speechUriReplacesRealtimePath() {
        URI uri = GlmTtsClient.speechUri("wss://open.bigmodel.cn/api/paas/v4/realtime");
        assertThat(uri.toString()).isEqualTo("https://open.bigmodel.cn/api/paas/v4/audio/speech");
    }

    @Test
    void splitInputKeepsShortTextAndBreaksLongText() {
        assertThat(GlmTtsClient.splitInput("Hello.")).containsExactly("Hello.");
        String longText = "A".repeat(1000) + ". " + "B".repeat(1000);
        List<String> parts = GlmTtsClient.splitInput(longText);
        assertThat(parts).hasSize(2);
        assertThat(parts).allMatch(part -> part.length() <= GlmTtsClient.MAX_INPUT_CHARS);
    }

    @Test
    void synthesizePostsPcmRequestAndConcatenatesChunks() throws Exception {
        int port = server.getAddress().getPort();
        InterviewProperties properties = TestProperties.withAzure(TestProperties.defaults(),
                new InterviewProperties.Azure(
                        new InterviewProperties.Azure.Speech("", ""),
                        new InterviewProperties.Azure.Realtime(
                                "http://127.0.0.1:" + port + "/api/paas/v4/realtime",
                                "test-key", "glm-realtime-flash", ""),
                        new InterviewProperties.Azure.Realtime("", "", "", "")));
        GlmTtsClient client = new GlmTtsClient(properties, new JsonCodec(JsonMapper.builder().build()));
        String longText = "A".repeat(1000) + ". " + "B".repeat(100);

        byte[] audio = client.synthesize(longText);

        assertThat(calls.get()).isEqualTo(2);
        assertThat(audio).containsExactly(1, 0, 2, 0, 1, 0, 2, 0);
        JsonNode body = JsonMapper.builder().build().readTree(new String(bodies.get(0), StandardCharsets.UTF_8));
        assertThat(body.path("model").asText()).isEqualTo("glm-tts");
        assertThat(body.path("voice").asText()).isEqualTo("tongtong");
        assertThat(body.path("response_format").asText()).isEqualTo("pcm");
        assertThat(body.path("stream").asBoolean()).isFalse();
        assertThat(body.path("input").asText()).hasSizeLessThanOrEqualTo(GlmTtsClient.MAX_INPUT_CHARS);
    }

    @Test
    void httpErrorDoesNotIncludeTheKey() {
        server.removeContext("/api/paas/v4/audio/speech");
        server.createContext("/api/paas/v4/audio/speech", exchange -> {
            byte[] error = "{\"error\":{\"message\":\"no\"}}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(400, error.length);
            exchange.getResponseBody().write(error);
            exchange.close();
        });
        int port = server.getAddress().getPort();
        InterviewProperties properties = TestProperties.withAzure(TestProperties.defaults(),
                new InterviewProperties.Azure(
                        new InterviewProperties.Azure.Speech("", ""),
                        new InterviewProperties.Azure.Realtime(
                                "http://127.0.0.1:" + port + "/api/paas/v4/realtime",
                                "secret-key", "", ""),
                        new InterviewProperties.Azure.Realtime("", "", "", "")));
        GlmTtsClient client = new GlmTtsClient(properties, new JsonCodec(JsonMapper.builder().build()));

        assertThatThrownBy(() -> client.synthesize("Hello."))
                .isInstanceOf(SpeechChannelException.class)
                .hasMessageContaining("HTTP 400")
                .hasMessageNotContaining("secret-key");
    }
}
