package com.demo.interview.speech.b2;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.json.JsonCodec;
import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.common.type.TranscriptSource;
import com.demo.interview.speech.SessionSpeechContext;
import com.demo.interview.speech.SpeechChannelException;
import com.demo.interview.speech.SpeechChannelListener;
import com.demo.interview.speech.SpeechError;
import com.demo.interview.speech.audio.PcmUtils;
import com.demo.interview.speech.b1.AzureSpeechSdkFactory;
import com.demo.interview.support.TestProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.WebSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 智谱念稿把原句写回会话。对端按时长挂断会再连，刚连上就断则停。不访问智谱。
 */
class RealtimeSpeechChannelTest {

    private static final Executor DIRECT = Runnable::run;

    private JsonCodec jsonCodec;
    private RecordingListener listener;

    @BeforeEach
    void setUp() {
        jsonCodec = new JsonCodec(JsonMapper.builder().build());
        listener = new RecordingListener();
    }

    @Test
    void glmSpeakWritesAssistantTextWithoutCreatingAResponse() {
        Harness harness = harness(glmProperties());

        harness.channel.speak("turn-1", "Please introduce yourself.");

        assertThat(assistantTexts(harness.client.sent)).containsExactly("Please introduce yourself.");
        assertThat(eventTypes(harness.client.sent)).doesNotContain(RealtimeProtocol.RESPONSE_CREATE);
        assertThat(harness.tts.texts).containsExactly("Please introduce yourself.");
        Map<String, Object> item = itemOf(harness.client.sent.get(1));
        assertThat(item.get("role")).isEqualTo("assistant");
        assertThat(item.get("type")).isEqualTo("message");
        assertThat(contentType(item)).isEqualTo("text");
    }

    @Test
    void glmSpeakContinuesWhenWritingTheItemFails() {
        Harness harness = harness(glmProperties());
        harness.client.failSend = true;

        harness.channel.speak("turn-1", "Please introduce yourself.");

        assertThat(assistantTexts(harness.client.sent)).isEmpty();
        assertThat(harness.tts.texts).containsExactly("Please introduce yourself.");
        assertThat(listener.errors).isEmpty();
        assertThat(listener.modes).isEmpty();
    }

    @Test
    void blankTextIsNotWrittenOrSynthesized() {
        Harness harness = harness(glmProperties());

        harness.channel.speak("turn-1", null);
        harness.channel.speak("turn-1", "");
        harness.channel.speak("turn-1", "   ");

        assertThat(assistantTexts(harness.client.sent)).isEmpty();
        assertThat(harness.tts.texts).isEmpty();
    }

    @Test
    void glmModelAudioDoesNotStartAnotherPlayback() {
        Harness harness = harness(glmProperties());
        harness.tts.during = () -> {
            deliver(harness, Map.of("type", RealtimeProtocol.RESPONSE_AUDIO_DELTA_LEGACY, "delta", "AAAA"));
            deliver(harness, Map.of(
                    "type", RealtimeProtocol.RESPONSE_DONE,
                    "response", Map.of("status", "completed")));
        };

        harness.channel.speak("turn-1", "Please introduce yourself.");

        assertThat(listener.ttsBegins).isEqualTo(1);
        assertThat(listener.errors).isEmpty();
        assertThat(listener.modes).isEmpty();
        assertThat(harness.client.open).isTrue();
    }

    @Test
    void azureSpeakStillUsesResponseCreate() {
        Harness harness = harness(azureProperties());

        harness.channel.speak("turn-1", "Please introduce yourself.");

        assertThat(assistantTexts(harness.client.sent)).isEmpty();
        assertThat(eventTypes(harness.client.sent)).contains(RealtimeProtocol.RESPONSE_CREATE);
        assertThat(harness.tts.texts).isEmpty();
        String instructions = responseInstructions(harness.client.sent);
        assertThat(instructions).contains("Please introduce yourself.");
    }

    @Test
    void glmHangupReconnectsOnceAndRewritesSpokenText() {
        Harness harness = harness(glmProperties());
        harness.channel.speak("turn-1", "Please introduce yourself.");
        harness.channel.speak("turn-2", "Tell me about a project.");

        deliver(harness, Map.of("type", RealtimeProtocol.CALL_HANGUP));

        assertThat(harness.client.connectCount).isEqualTo(2);
        assertThat(count(harness.client.sent, RealtimeProtocol.SESSION_UPDATE)).isEqualTo(2);
        assertThat(assistantTexts(harness.client.sent)).containsExactly(
                "Please introduce yourself.",
                "Tell me about a project.",
                "Please introduce yourself.",
                "Tell me about a project.");
        assertThat(harness.tts.texts).containsExactly(
                "Please introduce yourself.",
                "Tell me about a project.");
        assertThat(eventTypes(harness.client.sent)).doesNotContain(RealtimeProtocol.RESPONSE_CREATE);
        assertThat(listener.errors).isEmpty();
        assertThat(listener.modes).isEmpty();
        assertThat(harness.client.open).isTrue();
    }

    @Test
    void glmHangupAfterAStableConnectionReconnectsAgain() {
        Harness harness = harness(glmProperties());
        harness.channel.speak("turn-1", "Please introduce yourself.");

        harness.channel.markConnectionStable();
        deliver(harness, Map.of("type", RealtimeProtocol.CALL_HANGUP));
        harness.channel.markConnectionStable();
        deliver(harness, Map.of("type", RealtimeProtocol.CALL_HANGUP));

        assertThat(harness.client.connectCount).isEqualTo(3);
        assertThat(listener.errors).isEmpty();
        assertThat(assistantTexts(harness.client.sent)).containsExactly(
                "Please introduce yourself.",
                "Please introduce yourself.",
                "Please introduce yourself.");
    }

    @Test
    void glmRapidHangupStopsAfterOneReconnect() {
        Harness harness = harness(glmProperties());

        deliver(harness, Map.of("type", RealtimeProtocol.CALL_HANGUP));
        deliver(harness, Map.of("type", RealtimeProtocol.CALL_HANGUP));

        assertThat(harness.client.connectCount).isEqualTo(2);
        assertThat(listener.errors).hasSize(1);
        assertThat(listener.errors.get(0).code()).isEqualTo(SpeechError.SPEECH_CHANNEL_UNAVAILABLE);
    }

    @Test
    void glmStopsAfterTheReconnectBudget() {
        Harness harness = harness(glmProperties());

        for (int i = 0; i < 8; i++) {
            harness.channel.markConnectionStable();
            deliver(harness, Map.of("type", RealtimeProtocol.CALL_HANGUP));
        }
        assertThat(harness.client.connectCount).isEqualTo(9);
        assertThat(listener.errors).isEmpty();

        harness.channel.markConnectionStable();
        deliver(harness, Map.of("type", RealtimeProtocol.CALL_HANGUP));

        assertThat(harness.client.connectCount).isEqualTo(9);
        assertThat(listener.errors).hasSize(1);
        assertThat(listener.errors.get(0).code()).isEqualTo(SpeechError.SPEECH_CHANNEL_UNAVAILABLE);
    }

    @Test
    void glmSpeechStartedCancelsLocalPlaybackWithoutResponseCancel() {
        Harness harness = harness(glmPropertiesWithSpeech());
        harness.tts.during = () -> deliver(harness, Map.of(
                "type", RealtimeProtocol.INPUT_AUDIO_BUFFER_SPEECH_STARTED));

        harness.channel.speak("turn-1", "Please introduce yourself.");

        assertThat(eventTypes(harness.client.sent)).doesNotContain(RealtimeProtocol.RESPONSE_CANCEL);
        assertThat(listener.cancelledEnds).isEqualTo(1);
        assertThat(listener.modes).isEmpty();
    }

    @Test
    void glmCommitsUserAudioAfterSilenceWithoutCreatingAResponse() {
        Harness harness = harness(glmProperties());
        Map<String, Object> session = sessionOf(harness.client.sent.get(0));
        @SuppressWarnings("unchecked")
        Map<String, Object> transcription = (Map<String, Object>) session.get("input_audio_transcription");

        assertThat(transcription).containsEntry("enabled", true);
        @SuppressWarnings("unchecked")
        Map<String, Object> turnDetection = (Map<String, Object>) session.get("turn_detection");
        assertThat(turnDetection).containsEntry("interrupt_response", false);
        assertThat(eventTypes(harness.client.sent)).doesNotContain(RealtimeProtocol.RESPONSE_CREATE);

        pushSilence(harness, 13);
        assertThat(eventTypes(harness.client.sent)).doesNotContain(RealtimeProtocol.INPUT_AUDIO_BUFFER_COMMIT);

        deliver(harness, Map.of("type", RealtimeProtocol.INPUT_AUDIO_BUFFER_SPEECH_STARTED));
        pushSilence(harness, 12);
        assertThat(count(harness.client.sent, RealtimeProtocol.INPUT_AUDIO_BUFFER_COMMIT)).isZero();
        pushSilence(harness, 1);
        assertThat(count(harness.client.sent, RealtimeProtocol.INPUT_AUDIO_BUFFER_COMMIT)).isEqualTo(1);
        pushSilence(harness, 13);
        assertThat(count(harness.client.sent, RealtimeProtocol.INPUT_AUDIO_BUFFER_COMMIT)).isEqualTo(1);
        assertThat(eventTypes(harness.client.sent)).doesNotContain(RealtimeProtocol.RESPONSE_CREATE);

        deliver(harness, Map.of("type", RealtimeProtocol.INPUT_AUDIO_BUFFER_SPEECH_STARTED));
        pushSilence(harness, 13);
        assertThat(count(harness.client.sent, RealtimeProtocol.INPUT_AUDIO_BUFFER_COMMIT)).isEqualTo(2);
        assertThat(listener.pauses).isEqualTo(2);
    }

    @Test
    void glmRearmsCommitWhenTheUserKeepsTalkingWithoutAnotherSpeechStarted() {
        Harness harness = harness(glmProperties());
        deliver(harness, Map.of("type", RealtimeProtocol.INPUT_AUDIO_BUFFER_SPEECH_STARTED));
        pushSilence(harness, 13);
        assertThat(count(harness.client.sent, RealtimeProtocol.INPUT_AUDIO_BUFFER_COMMIT)).isEqualTo(1);

        pushVoice(harness, 2);
        pushSilence(harness, 13);

        assertThat(count(harness.client.sent, RealtimeProtocol.INPUT_AUDIO_BUFFER_COMMIT)).isEqualTo(2);
        assertThat(listener.continued).isEqualTo(1);
        assertThat(count(harness.client.sent, RealtimeProtocol.INPUT_AUDIO_BUFFER_CLEAR)).isZero();
    }

    @Test
    void glmClearsTheBufferWhenTranscriptionFails() {
        Harness harness = harness(glmProperties());

        pushSilence(harness, 60);
        assertThat(count(harness.client.sent, RealtimeProtocol.INPUT_AUDIO_BUFFER_CLEAR)).isZero();

        deliver(harness, Map.of(
                "type", RealtimeProtocol.TRANSCRIPTION_FAILED,
                "error", Map.of("message", "asr.DoStreamAsrOnceV2 fail, err: <nil>")));
        assertThat(count(harness.client.sent, RealtimeProtocol.INPUT_AUDIO_BUFFER_CLEAR)).isEqualTo(1);
    }

    @Test
    void transcriptComesOnlyFromInputAudioTranscription() {
        Harness harness = harness(glmProperties());

        deliver(harness, Map.of("type", RealtimeProtocol.INPUT_AUDIO_BUFFER_SPEECH_STOPPED));
        deliver(harness, Map.of("type", RealtimeProtocol.INPUT_AUDIO_BUFFER_COMMITTED));
        deliver(harness, Map.of(
                "type", RealtimeProtocol.TRANSCRIPTION_COMPLETED,
                "transcript", "I build retrieval pipelines."));
        deliver(harness, Map.of(
                "type", RealtimeProtocol.TRANSCRIPTION_FAILED,
                "error", Map.of("message", "asr empty")));
        deliver(harness, Map.of(
                "type", "response.audio_transcript.done",
                "transcript", "model said this"));
        deliver(harness, Map.of("type", "response.text.done", "text", "model text"));

        assertThat(listener.finals).containsExactly("I build retrieval pipelines.");
        assertThat(listener.ttsBegins).isZero();
    }

    @Test
    void glmErrorAndTtsFailureStayOffB1EvenWhenSpeechIsConfigured() {
        Harness harness = harness(glmPropertiesWithSpeech());
        harness.tts.fail = true;
        harness.channel.speak("turn-1", "Please introduce yourself.");

        assertThat(listener.errors).hasSize(1);
        assertThat(listener.errors.get(0).code()).isEqualTo(SpeechError.SPEECH_SYNTHESIS_FAILED);
        assertThat(listener.modes).isEmpty();
        assertThat(harness.client.connectCount).isEqualTo(1);

        listener.errors.clear();
        deliver(harness, Map.of(
                "type", RealtimeProtocol.ERROR,
                "error", Map.of("message", "upstream closed")));

        assertThat(harness.client.connectCount).isEqualTo(2);
        assertThat(listener.modes).isEmpty();
        assertThat(eventTypes(harness.client.sent)).doesNotContain(RealtimeProtocol.RESPONSE_CREATE);
    }

    @Test
    void glmIdleResponseErrorDoesNotReconnect() {
        Harness harness = harness(glmProperties());

        deliver(harness, Map.of(
                "type", RealtimeProtocol.ERROR,
                "error", Map.of("message", "no running task found")));

        assertThat(harness.client.connectCount).isEqualTo(1);
        assertThat(listener.errors).isEmpty();
        assertThat(listener.modes).isEmpty();
    }

    @Test
    void glmReconnectFailureIsReportedOnce() {
        Harness harness = harness(glmProperties());
        harness.channel.speak("turn-1", "Please introduce yourself.");
        harness.client.failConnect = true;

        deliver(harness, Map.of("type", RealtimeProtocol.CALL_HANGUP));
        deliver(harness, Map.of("type", RealtimeProtocol.CALL_HANGUP));

        assertThat(harness.client.connectCount).isEqualTo(2);
        assertThat(listener.errors).hasSize(1);
        assertThat(listener.errors.get(0).code()).isEqualTo(SpeechError.SPEECH_CHANNEL_UNAVAILABLE);
        assertThat(listener.errors.get(0).fatal()).isFalse();
        assertThat(listener.modes).isEmpty();
        assertThat(harness.tts.texts).containsExactly("Please introduce yourself.");
    }

    private Harness harness(InterviewProperties properties) {
        FakeRealtime client = new FakeRealtime(properties, jsonCodec);
        FakeTts tts = new FakeTts(properties, jsonCodec);
        RealtimeSpeechChannel channel = new RealtimeSpeechChannel(
                properties, jsonCodec, new AzureSpeechSdkFactory(properties), 5000, DIRECT, client, tts);
        channel.setContext(new SessionSpeechContext(
                "ses_test", SpeechMode.B2, SpeechMode.B2, "en", null, null, null));
        channel.open(listener);
        return new Harness(channel, client, tts);
    }

    private void deliver(Harness harness, Map<String, Object> event) {
        WebSocket socket = harness.client.current == null ? mock(WebSocket.class) : harness.client.current;
        harness.client.listener.onText(socket, jsonCodec.toJson(event), true);
    }

    private static InterviewProperties glmProperties() {
        return glmProperties(new InterviewProperties.Azure.Speech("", ""));
    }

    private static InterviewProperties glmPropertiesWithSpeech() {
        return glmProperties(new InterviewProperties.Azure.Speech("local-key", "eastus"));
    }

    private static InterviewProperties glmProperties(InterviewProperties.Azure.Speech speech) {
        return TestProperties.withAzure(TestProperties.defaults(), new InterviewProperties.Azure(
                speech,
                new InterviewProperties.Azure.Realtime(
                        "wss://open.bigmodel.cn/api/paas/v4/realtime",
                        "test-key", "glm-realtime-flash", ""),
                new InterviewProperties.Azure.Realtime("", "", "", "")));
    }

    private static InterviewProperties azureProperties() {
        return TestProperties.withAzure(TestProperties.defaults(), new InterviewProperties.Azure(
                new InterviewProperties.Azure.Speech("", ""),
                new InterviewProperties.Azure.Realtime(
                        "wss://contoso.openai.azure.com/openai/v1/realtime",
                        "test-key", "gpt-realtime", ""),
                new InterviewProperties.Azure.Realtime("", "", "", "")));
    }

    private static List<String> eventTypes(List<Map<String, Object>> sent) {
        return sent.stream().map(event -> String.valueOf(event.get("type"))).toList();
    }

    private static long count(List<Map<String, Object>> sent, String type) {
        return sent.stream().filter(event -> type.equals(event.get("type"))).count();
    }

    @SuppressWarnings("unchecked")
    private static List<String> assistantTexts(List<Map<String, Object>> sent) {
        List<String> texts = new ArrayList<>();
        for (Map<String, Object> event : sent) {
            if (!RealtimeProtocol.CONVERSATION_ITEM_CREATE.equals(event.get("type"))) {
                continue;
            }
            texts.add(String.valueOf(content(itemOf(event)).get("text")));
        }
        return texts;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> sessionOf(Map<String, Object> event) {
        return (Map<String, Object>) event.get("session");
    }

    private static void pushVoice(Harness harness, int frames) {
        byte[] loud = new byte[PcmUtils.FRAME_BYTES];
        for (int i = 0; i < loud.length; i += 2) {
            loud[i] = 0x40;
            loud[i + 1] = 0x1F;
        }
        for (int i = 0; i < frames; i++) {
            harness.channel.pushAudio(loud);
        }
    }

    private static void pushSilence(Harness harness, int frames) {
        byte[] silent = new byte[PcmUtils.FRAME_BYTES];
        for (int i = 0; i < frames; i++) {
            harness.channel.pushAudio(silent);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> itemOf(Map<String, Object> event) {
        return (Map<String, Object>) event.get("item");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> content(Map<String, Object> item) {
        List<Map<String, Object>> content = (List<Map<String, Object>>) item.get("content");
        return content.get(0);
    }

    private static String contentType(Map<String, Object> item) {
        return String.valueOf(content(item).get("type"));
    }

    @SuppressWarnings("unchecked")
    private static String responseInstructions(List<Map<String, Object>> sent) {
        for (Map<String, Object> event : sent) {
            if (RealtimeProtocol.RESPONSE_CREATE.equals(event.get("type"))) {
                Map<String, Object> response = (Map<String, Object>) event.get("response");
                return String.valueOf(response.get("instructions"));
            }
        }
        return "";
    }

    private record Harness(RealtimeSpeechChannel channel, FakeRealtime client, FakeTts tts) {
    }

    private static final class FakeRealtime extends AzureRealtimeWebSocketClient {

        private final List<Map<String, Object>> sent = new ArrayList<>();
        private WebSocket.Listener listener;
        private WebSocket current;
        private boolean open;
        private int connectCount;
        private boolean failSend;
        private boolean failConnect;

        private FakeRealtime(InterviewProperties properties, JsonCodec jsonCodec) {
            super(properties, jsonCodec);
        }

        @Override
        public CompletableFuture<WebSocket> connect(WebSocket.Listener socketListener) {
            connectCount++;
            this.listener = socketListener;
            if (failConnect) {
                return CompletableFuture.failedFuture(new IllegalStateException("down"));
            }
            this.current = mock(WebSocket.class);
            this.open = true;
            return CompletableFuture.completedFuture(current);
        }

        @Override
        public void send(Map<String, Object> event) {
            if (failSend) {
                throw new SpeechChannelException(new SpeechError(
                        SpeechError.SPEECH_CHANNEL_UNAVAILABLE, "send failed", true, true));
            }
            sent.add(event);
        }

        @Override
        public void close() {
            WebSocket closing = current;
            current = null;
            open = false;
            if (closing != null && listener != null) {
                listener.onClose(closing, WebSocket.NORMAL_CLOSURE, "");
            }
        }

        @Override
        public boolean isOpen() {
            return open && current != null;
        }

        @Override
        public boolean owns(WebSocket socket) {
            return socket != null && socket == current;
        }
    }

    private static final class FakeTts extends GlmTtsClient {

        private final List<String> texts = new ArrayList<>();
        private Runnable during;
        private boolean fail;

        private FakeTts(InterviewProperties properties, JsonCodec jsonCodec) {
            super(properties, jsonCodec);
        }

        @Override
        public byte[] synthesize(String text) {
            texts.add(text);
            if (fail) {
                throw new IllegalStateException("tts down");
            }
            if (during != null) {
                during.run();
            }
            return new byte[]{0, 0, 0, 0};
        }
    }

    private static final class RecordingListener implements SpeechChannelListener {

        private final List<SpeechError> errors = new ArrayList<>();
        private final List<SpeechMode> modes = new ArrayList<>();
        private final List<String> finals = new ArrayList<>();
        private int ttsBegins;
        private int cancelledEnds;
        private int pauses;
        private int continued;

        @Override
        public void onSpeechPaused() {
            pauses++;
        }

        @Override
        public void onUserContinued() {
            continued++;
        }

        @Override
        public void onModeChanged(SpeechMode mode, String reason) {
            modes.add(mode);
        }

        @Override
        public void onPartialTranscript(String text) {
        }

        @Override
        public void onFinalTranscript(String text, TranscriptSource source) {
            finals.add(text);
        }

        @Override
        public void onSpeechStarted() {
        }

        @Override
        public void onTtsBegin(String turnId, int totalChunks) {
            ttsBegins++;
        }

        @Override
        public void onTtsChunk(String turnId, int seq, byte[] pcm16) {
        }

        @Override
        public void onTtsEnd(String turnId, boolean cancelled) {
            if (cancelled) {
                cancelledEnds++;
            }
        }

        @Override
        public void onError(SpeechError error) {
            errors.add(error);
        }
    }
}
