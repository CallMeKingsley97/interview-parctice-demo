package com.demo.interview.speech;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.json.JsonCodec;
import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.speech.b1.AzureSpeechSdkFactory;
import com.demo.interview.support.TestProperties;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 智谱建连失败不降到 B1。不访问智谱，也不依赖 Azure Speech 能连上。
 */
class SpeechChannelFactoryGlmTest {

    @Test
    void glmOpenFailureStaysOnB2EvenWhenSpeechIsConfigured() {
        SpeechChannelFactory factory = factory(
                "wss://bigmodel.cn:9/realtime",
                new InterviewProperties.Azure.Speech("local-key", "eastus"));
        SessionSpeechContext context = new SessionSpeechContext(
                "ses_test", SpeechMode.B2, SpeechMode.B2, "en", null, null, null);

        assertThatThrownBy(() -> factory.open(context, new RecordingListener()))
                .isInstanceOf(SpeechChannelException.class)
                .hasMessageContaining("Failed to open B2 realtime channel");
    }

    @Test
    void azureOpenFailureStillAttemptsB1() {
        SpeechChannelFactory factory = factory(
                "wss://127.0.0.1:9/realtime",
                new InterviewProperties.Azure.Speech("local-key", "eastus"));
        SessionSpeechContext context = new SessionSpeechContext(
                "ses_test", SpeechMode.B2, SpeechMode.B2, "en", null, null, null);

        SpeechChannelFactory.SpeechChannelSession session = factory.open(context, new RecordingListener());
        try {
            assertThat(session.effectiveMode()).isEqualTo(SpeechMode.B1);
            assertThat(session.reason()).isEqualTo(SpeechChannelFactory.REASON_FALLBACK);
        } finally {
            session.channel().close();
        }
    }

    @Test
    void remoteProfileUsesAzureLineWhenLocalEndpointIsGlm() {
        InterviewProperties properties = TestProperties.withAzure(TestProperties.defaults(),
                new InterviewProperties.Azure(
                        new InterviewProperties.Azure.Speech("local-key", "eastus"),
                        new InterviewProperties.Azure.Realtime(
                                "wss://open.bigmodel.cn/api/paas/v4/realtime", "local-key", "glm-realtime-flash", ""),
                        new InterviewProperties.Azure.Realtime(
                                "wss://127.0.0.1:9/realtime", "remote-key", "", "")));
        SpeechChannelFactory factory = new SpeechChannelFactory(properties,
                new JsonCodec(JsonMapper.builder().build()),
                new AzureSpeechSdkFactory(properties), Runnable::run);
        SessionSpeechContext context = new SessionSpeechContext(
                "ses_test", SpeechMode.B2, SpeechMode.B2, "en", null, null, null, "remote");

        SpeechChannelFactory.SpeechChannelSession session = factory.open(context, new RecordingListener());
        try {
            assertThat(session.effectiveMode()).isEqualTo(SpeechMode.B1);
            assertThat(session.reason()).isEqualTo(SpeechChannelFactory.REASON_FALLBACK);
        } finally {
            session.channel().close();
        }
    }

    private static SpeechChannelFactory factory(String endpoint, InterviewProperties.Azure.Speech speech) {
        InterviewProperties properties = TestProperties.withAzure(TestProperties.defaults(),
                new InterviewProperties.Azure(
                        speech,
                        new InterviewProperties.Azure.Realtime(endpoint, "test-key", "model", ""),
                        new InterviewProperties.Azure.Realtime("", "", "", "")));
        return new SpeechChannelFactory(properties, new JsonCodec(JsonMapper.builder().build()),
                new AzureSpeechSdkFactory(properties), Runnable::run);
    }

    private static final class RecordingListener implements SpeechChannelListener {
        @Override
        public void onPartialTranscript(String text) {
        }

        @Override
        public void onFinalTranscript(String text, com.demo.interview.common.type.TranscriptSource source) {
        }

        @Override
        public void onSpeechStarted() {
        }

        @Override
        public void onTtsBegin(String turnId, int totalChunks) {
        }

        @Override
        public void onTtsChunk(String turnId, int seq, byte[] pcm16) {
        }

        @Override
        public void onTtsEnd(String turnId, boolean cancelled) {
        }

        @Override
        public void onError(SpeechError error) {
        }
    }
}
