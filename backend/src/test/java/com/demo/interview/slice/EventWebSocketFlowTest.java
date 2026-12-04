package com.demo.interview.slice;

import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.speech.SpeechChannel;
import com.demo.interview.speech.SpeechChannelFactory;
import com.demo.interview.speech.SpeechChannelListener;
import com.demo.interview.support.HttpTestClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 真实 WebSocket 帧顺序集成测试（合同 6.1–6.3）：内嵌 Tomcat 真实 WS 端点 +
 * JDK HttpClient WebSocket 客户端，语音通道用假实现，不依赖 Azure 凭据。
 *
 * <p>覆盖：事件连接首帧 SPEECH_MODE 且 serverSeq 从 1 递增；PING→PONG 回显 clientSeq；
 * TTS_BEGIN→TTS_END→QUESTION 顺序；TTS_CHUNK 走音频连接；BARGE_IN 重复发送只取消一次。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class EventWebSocketFlowTest extends IntegrationTestBase {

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

    @MockitoBean
    private SpeechChannelFactory speechChannelFactory;

    private SpeechChannel fakeChannel;
    private SpeechChannelListener capturedListener;
    private final List<WsClient> clients = new ArrayList<>();

    /** 每个用例前替换语音通道并记录编排器注册的监听器。 */
    @BeforeEach
    void stubSpeechChannel() {
        fakeChannel = mock(SpeechChannel.class);
        capturedListener = null;
        when(speechChannelFactory.open(any(), any())).thenAnswer(invocation -> {
            capturedListener = invocation.getArgument(1);
            return new SpeechChannelFactory.SpeechChannelSession(fakeChannel, SpeechMode.B1, "requested");
        });
    }

    /** 关闭所有打开的 WebSocket，避免连接泄漏到后续用例。 */
    @AfterEach
    void closeClients() {
        for (WsClient client : clients) {
            client.closeQuietly();
        }
        clients.clear();
    }

    @Test
    void eventsChannelFirstFrameIsSpeechModeWithServerSeqOne() {
        JsonNode created = createReadySession();
        WsClient events = connect(created, "events");

        JsonNode speechMode = events.awaitType("SPEECH_MODE");
        assertThat(speechMode.path("payload").path("mode").asText()).isEqualTo("B1");
        assertThat(speechMode.path("payload").path("reason").asText()).isEqualTo("requested");
        assertThat(speechMode.path("payload").path("requestedMode").asText()).isEqualTo("B1");
        assertThat(events.snapshot().get(0).path("type").asText()).isEqualTo("SPEECH_MODE");
        assertThat(events.snapshot().get(0).path("serverSeq").asLong()).isEqualTo(1);

        JsonNode planStatus = events.awaitType("PLAN_STATUS");
        assertThat(planStatus.path("payload").path("status").asText()).isEqualTo("READY");

        List<JsonNode> frames = events.snapshot();
        long previous = 0;
        for (JsonNode frame : frames) {
            long seq = frame.path("serverSeq").asLong();
            assertThat(seq).as("serverSeq strictly increasing: %s", frames).isGreaterThan(previous);
            previous = seq;
        }
    }

    @Test
    void pingReturnsPongEchoingClientSeq() {
        JsonNode created = createReadySession();
        WsClient events = connect(created, "events");
        events.awaitType("SPEECH_MODE");

        events.send("{\"type\":\"PING\",\"clientSeq\":7,\"payload\":{\"at\":\"2026-12-03T08:00:00Z\"}}");

        JsonNode pong = events.awaitType("PONG");
        assertThat(pong.path("payload").path("clientSeq").asLong()).isEqualTo(7);
    }

    @Test
    void openingTtsEndPrecedesQuestionAndRepeatedBargeInCancelsOnce() {
        JsonNode created = createReadySession();
        String sessionId = created.path("sessionId").asText();
        WsClient events = connect(created, "events");
        WsClient audio = connect(created, "audio");
        events.awaitType("SPEECH_MODE");

        HttpTestClient.Response start = new HttpTestClient(port)
                .postEmpty("/api/v1/interview/sessions/" + sessionId + "/start");
        assertThat(start.status()).as(start.body()).isEqualTo(200);

        JsonNode openingText = events.awaitType("AI_TEXT");
        assertThat(openingText.path("payload").path("kind").asText()).isEqualTo("OPENING");
        String openingTurnId = openingText.path("turnId").asText();
        assertThat(capturedListener).as("listener captured from beginInterview").isNotNull();

        // 假通道按真实 B1 回调顺序驱动：TTS_BEGIN → TTS_CHUNK(音频连接) → TTS_END。
        capturedListener.onTtsBegin(openingTurnId, 2);
        capturedListener.onTtsChunk(openingTurnId, 0, new byte[3200]);
        capturedListener.onTtsChunk(openingTurnId, 1, new byte[3200]);
        capturedListener.onTtsEnd(openingTurnId, false);

        JsonNode ttsBegin = events.awaitType("TTS_BEGIN");
        JsonNode ttsEnd = events.awaitType("TTS_END");
        events.send("{\"type\":\"PLAYBACK_DONE\",\"clientSeq\":8,\"payload\":{\"turnId\":\""
                + openingTurnId + "\"}}");
        JsonNode question = events.awaitType("QUESTION");
        assertThat(ttsBegin.path("turnId").asText()).isEqualTo(openingTurnId);
        assertThat(ttsEnd.path("turnId").asText()).isEqualTo(openingTurnId);
        assertThat(ttsEnd.path("payload").path("cancelled").asBoolean()).isFalse();
        assertThat(question.path("payload").path("kind").asText()).isEqualTo("QUESTION");
        assertThat(question.path("payload").path("slotNo").asInt()).isEqualTo(1);
        assertThat(question.path("payload").path("totalSlots").asInt()).isEqualTo(10);

        List<JsonNode> frames = events.snapshot();
        int beginIndex = indexOfType(frames, "TTS_BEGIN");
        int endIndex = indexOfType(frames, "TTS_END");
        int questionIndex = indexOfType(frames, "QUESTION");
        assertThat(beginIndex).isGreaterThanOrEqualTo(0);
        assertThat(endIndex).isGreaterThan(beginIndex);
        assertThat(questionIndex).isGreaterThan(endIndex);

        // 音频连接下行 TTS_CHUNK 是裸 payload（非 ServerEvent 包装），字段在顶层。
        JsonNode chunk = audio.awaitType("TTS_CHUNK");
        assertThat(chunk.path("turnId").asText()).isEqualTo(openingTurnId);
        assertThat(chunk.path("seq").asInt()).isEqualTo(0);
        assertThat(chunk.path("sampleRate").asInt()).isEqualTo(16000);
        assertThat(chunk.path("encoding").asText()).isEqualTo("PCM_S16LE");
        assertThat(chunk.path("dataBase64").asText()).isNotBlank();

        // BARGE_IN 重复发送必须幂等：只触发一次 cancelTurn，连接保持打开。
        String questionTurnId = question.path("turnId").asText();
        String bargeIn = "{\"type\":\"BARGE_IN\",\"clientSeq\":20,\"payload\":{\"turnId\":\""
                + questionTurnId + "\",\"lastPlayedAudioSeq\":1}}";
        events.send(bargeIn);
        events.send(bargeIn);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                verify(fakeChannel, times(1)).cancelTurn(questionTurnId));
        assertThat(events.isOpen()).isTrue();
    }

    private JsonNode createReadySession() {
        HttpTestClient.Response response = new HttpTestClient(port)
                .postJson("/api/v1/interview/sessions", CREATE_BODY);
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        JsonNode created = response.json();
        awaitStatus(created.path("sessionId").asText(), "READY");
        return created;
    }

    private WsClient connect(JsonNode created, String channel) {
        String sessionId = created.path("sessionId").asText();
        String ticket = created.path("tickets").path(channel.equals("events")
                ? "eventsTicket" : "audioTicket").asText();
        assertThat(ticket).isNotBlank();
        String url = "ws://localhost:" + port + "/ws/v1/interview/sessions/" + sessionId
                + "/" + channel + "?ticket=" + ticket;
        WsClient client = new WsClient();
        client.open(url);
        clients.add(client);
        return client;
    }

    private static int indexOfType(List<JsonNode> frames, String type) {
        for (int i = 0; i < frames.size(); i++) {
            if (type.equals(frames.get(i).path("type").asText())) {
                return i;
            }
        }
        return -1;
    }

    /** 最小 JDK WebSocket 客户端：按到达顺序收集 JSON 文本帧。 */
    private final class WsClient implements WebSocket.Listener {

        private final List<JsonNode> frames = Collections.synchronizedList(new ArrayList<>());
        private final StringBuilder partial = new StringBuilder();
        private WebSocket socket;

        void open(String url) {
            this.socket = HttpClient.newHttpClient()
                    .newWebSocketBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .buildAsync(URI.create(url), this)
                    .orTimeout(10, TimeUnit.SECONDS)
                    .join();
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                try {
                    frames.add(JSON.readTree(partial.toString()));
                } catch (RuntimeException ignored) {
                    // 非 JSON 文本帧不应出现在服务端下行；忽略以保持收集器继续工作。
                }
                partial.setLength(0);
            }
            webSocket.request(1);
            return null;
        }

        void send(String text) {
            socket.sendText(text, true).orTimeout(5, TimeUnit.SECONDS).join();
        }

        JsonNode awaitType(String type) {
            await().atMost(Duration.ofSeconds(10)).until(() ->
                    indexOfType(snapshot(), type) >= 0);
            List<JsonNode> current;
            synchronized (frames) {
                current = new ArrayList<>(frames);
            }
            return current.get(indexOfType(current, type));
        }

        List<JsonNode> snapshot() {
            synchronized (frames) {
                return new ArrayList<>(frames);
            }
        }

        boolean isOpen() {
            return !socket.isInputClosed() && !socket.isOutputClosed();
        }

        void closeQuietly() {
            try {
                if (socket != null && !socket.isOutputClosed()) {
                    socket.sendClose(WebSocket.NORMAL_CLOSURE, "done")
                            .orTimeout(3, TimeUnit.SECONDS)
                            .join();
                }
            } catch (RuntimeException ignored) {
                // best-effort close
            }
        }
    }
}
