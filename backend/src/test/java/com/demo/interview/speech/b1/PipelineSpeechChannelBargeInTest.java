package com.demo.interview.speech.b1;

import com.demo.interview.speech.SpeechChannelListener;
import com.demo.interview.speech.SpeechError;
import com.demo.interview.common.type.TranscriptSource;
import com.microsoft.cognitiveservices.speech.SpeechSynthesizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BARGE_IN 回归：cancelTurn 调 StopSpeakingAsync 后，阻塞中的 SpeakText 返回 Canceled，
 * AzureTtsCollector 抛 SpeechChannelException；该异常属于取消路径，不应上报合成失败。
 * 非取消场景的真实失败仍必须上报 SPEECH_SYNTHESIS_FAILED。
 */
class PipelineSpeechChannelBargeInTest {

    private SpeechSynthesizer synthesizer;
    private RecordingListener listener;
    private PipelineSpeechChannel channel;

    @BeforeEach
    void setUp() {
        synthesizer = Mockito.mock(SpeechSynthesizer.class);
        listener = new RecordingListener();
        // 同步执行器：speak() 在当前线程直接跑 synthesize()，测试无需等待线程池。
        channel = new PipelineSpeechChannel(Mockito.mock(AzureSpeechSdkFactory.class), 5000, Runnable::run);
        ReflectionTestUtils.setField(channel, "listener", listener);
        ReflectionTestUtils.setField(channel, "synthesizer", synthesizer);
        ReflectionTestUtils.setField(channel, "open", true);
    }

    @Test
    void canceledSynthesisAfterBargeInDoesNotReportError() {
        // 模拟真实时序：SpeakText 阻塞期间端点检测触发 cancelTurn，随后 SpeakText 抛 Canceled。
        Mockito.when(synthesizer.SpeakText("hello")).thenAnswer(invocation -> {
            channel.cancelTurn("turn-1");
            throw new RuntimeException("Canceled");
        });

        channel.speak("turn-1", "hello");

        assertThat(listener.errors).isEmpty();
        assertThat(listener.endCancelled).containsEntry("turn-1", true);
    }

    @Test
    void synthesisFailureWithoutBargeInStillReportsError() {
        Mockito.when(synthesizer.SpeakText("hello")).thenThrow(new RuntimeException("network down"));

        channel.speak("turn-2", "hello");

        assertThat(listener.errors).extracting(SpeechError::code)
                .containsExactly(SpeechError.SPEECH_SYNTHESIS_FAILED);
        assertThat(listener.endCancelled).containsEntry("turn-2", false);
    }

    @Test
    void cancelTurnIsIdempotentAndEmitsEndOnce() {
        channel.cancelTurn("turn-3");
        channel.cancelTurn("turn-3");

        assertThat(listener.endCancelled).containsEntry("turn-3", true);
        assertThat(listener.endCounts).containsEntry("turn-3", 1);
    }

    private static final class RecordingListener implements SpeechChannelListener {

        private final List<SpeechError> errors = new ArrayList<>();
        private final Map<String, Boolean> endCancelled = new HashMap<>();
        private final Map<String, Integer> endCounts = new HashMap<>();

        @Override
        public void onPartialTranscript(String text) {
        }

        @Override
        public void onFinalTranscript(String text, TranscriptSource source) {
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
            endCancelled.put(turnId, cancelled);
            endCounts.merge(turnId, 1, Integer::sum);
        }

        @Override
        public void onError(SpeechError error) {
            errors.add(error);
        }
    }
}
