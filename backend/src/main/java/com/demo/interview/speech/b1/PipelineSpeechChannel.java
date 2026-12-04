package com.demo.interview.speech.b1;

import com.demo.interview.common.type.TranscriptSource;
import com.demo.interview.speech.SpeechChannel;
import com.demo.interview.speech.SpeechChannelException;
import com.demo.interview.speech.SpeechChannelListener;
import com.demo.interview.speech.SpeechError;
import com.demo.interview.speech.audio.PcmUtils;
import com.microsoft.cognitiveservices.speech.CancellationReason;
import com.microsoft.cognitiveservices.speech.ResultReason;
import com.microsoft.cognitiveservices.speech.SpeechConfig;
import com.microsoft.cognitiveservices.speech.SpeechRecognitionResult;
import com.microsoft.cognitiveservices.speech.SpeechRecognizer;
import com.microsoft.cognitiveservices.speech.SpeechSynthesizer;
import com.microsoft.cognitiveservices.speech.audio.AudioConfig;
import com.microsoft.cognitiveservices.speech.audio.AudioInputStream;
import com.microsoft.cognitiveservices.speech.audio.PushAudioInputStream;
import com.microsoft.cognitiveservices.speech.audio.AudioStreamFormat;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.locks.ReentrantLock;

/**
 * PipelineSpeechChannel B1 通道：Azure Speech STT + Raw16k PCM TTS。
 */
public class PipelineSpeechChannel implements SpeechChannel {

    private final AzureSpeechSdkFactory sdkFactory;
    private final long silenceMs;
    private final Executor ttsExecutor;
    private final ReentrantLock synthesisLock = new ReentrantLock();
    private final Set<String> cancelledTurns = ConcurrentHashMap.newKeySet();
    private final Set<String> endedTurns = ConcurrentHashMap.newKeySet();

    private volatile SpeechChannelListener listener;
    private volatile SpeechRecognizer recognizer;
    private volatile SpeechSynthesizer synthesizer;
    private volatile PushAudioInputStream pushStream;
    private volatile AudioConfig audioConfig;
    private volatile boolean open;

    public PipelineSpeechChannel(AzureSpeechSdkFactory sdkFactory, long silenceMs, Executor ttsExecutor) {
        this.sdkFactory = sdkFactory;
        this.silenceMs = silenceMs;
        this.ttsExecutor = ttsExecutor;
    }

    @Override
    public void open(SpeechChannelListener channelListener) {
        this.listener = channelListener;
        try {
            SpeechConfig config = sdkFactory.createSpeechConfig(silenceMs);
            AudioStreamFormat format = AudioStreamFormat.getWaveFormatPCM(16000, (short) 16, (short) 1);
            PushAudioInputStream stream = PushAudioInputStream.create(format);
            AudioConfig audioConfig = AudioConfig.fromStreamInput(stream);
            SpeechRecognizer speechRecognizer = sdkFactory.createRecognizer(config, audioConfig);
            speechRecognizer.recognizing.addEventListener((sender, event) -> {
                SpeechRecognitionResult result = event.getResult();
                if (result != null && result.getText() != null && !result.getText().isBlank()) {
                    listener.onPartialTranscript(result.getText());
                }
            });
            speechRecognizer.recognized.addEventListener((sender, event) -> {
                SpeechRecognitionResult result = event.getResult();
                if (result != null && result.getReason() == ResultReason.RecognizedSpeech
                        && result.getText() != null && !result.getText().isBlank()) {
                    listener.onFinalTranscript(result.getText(), TranscriptSource.B1_ASR);
                }
            });
            speechRecognizer.canceled.addEventListener((sender, event) -> {
                if (event.getReason() == CancellationReason.Error) {
                    listener.onError(new SpeechError(
                            SpeechError.SPEECH_RECOGNITION_FAILED,
                            "Speech recognition error: " + event.getErrorDetails(), false, true));
                }
            });
            this.pushStream = stream;
            this.audioConfig = audioConfig;
            this.recognizer = speechRecognizer;
            this.synthesizer = sdkFactory.createSynthesizer(config);
            speechRecognizer.startContinuousRecognitionAsync();
            this.open = true;
        } catch (SpeechChannelException ex) {
            closeQuietly();
            throw ex;
        } catch (Exception ex) {
            closeQuietly();
            throw new SpeechChannelException(new SpeechError(
                    SpeechError.SPEECH_CHANNEL_UNAVAILABLE,
                    "Failed to open B1 speech channel: " + ex.getMessage(), true, true), ex);
        }
    }

    @Override
    public void pushAudio(byte[] pcm16) {
        if (!open || !PcmUtils.isValidFrame(pcm16)) {
            return;
        }
        try {
            pushStream.write(pcm16);
        } catch (Exception ex) {
            notifyError(new SpeechError(SpeechError.SPEECH_RECOGNITION_FAILED,
                    "Failed to push audio: " + ex.getMessage(), false, true));
        }
    }

    @Override
    public void speak(String turnId, String text) {
        if (!open) {
            return;
        }
        ttsExecutor.execute(() -> synthesize(turnId, text));
    }

    private void synthesize(String turnId, String text) {
        synthesisLock.lock();
        try {
            if (cancelledTurns.contains(turnId) || endedTurns.contains(turnId)) {
                emitEnd(turnId, true);
                return;
            }
            SpeechSynthesizer speechSynthesizer = this.synthesizer;
            if (speechSynthesizer == null) {
                notifyError(new SpeechError(SpeechError.SPEECH_CHANNEL_UNAVAILABLE,
                        "Speech synthesizer is not open", true, true));
                return;
            }
            byte[] audio = AzureTtsCollector.synthesize(speechSynthesizer, text);
            if (cancelledTurns.contains(turnId)) {
                emitEnd(turnId, true);
                return;
            }
            List<byte[]> chunks = PcmUtils.chunk(audio, PcmUtils.CHUNK_BYTES);
            listener.onTtsBegin(turnId, chunks.size());
            int seq = 0;
            for (byte[] chunk : chunks) {
                if (cancelledTurns.contains(turnId) || endedTurns.contains(turnId)) {
                    emitEnd(turnId, true);
                    return;
                }
                listener.onTtsChunk(turnId, seq++, chunk);
            }
            emitEnd(turnId, false);
        } catch (SpeechChannelException ex) {
            // A cancelled turn makes SpeakText return Canceled; that is expected
            // (BARGE_IN), not a synthesis failure. Stay silent like the normal
            // cancel path above so the client does not show an error banner.
            if (cancelledTurns.contains(turnId) || endedTurns.contains(turnId)) {
                emitEnd(turnId, true);
                return;
            }
            notifyError(ex.error());
            emitEnd(turnId, false);
        } catch (Exception ex) {
            if (cancelledTurns.contains(turnId) || endedTurns.contains(turnId)) {
                emitEnd(turnId, true);
                return;
            }
            notifyError(new SpeechError(SpeechError.SPEECH_SYNTHESIS_FAILED,
                    "Speech synthesis failed: " + ex.getMessage(), false, true));
            emitEnd(turnId, false);
        } finally {
            synthesisLock.unlock();
        }
    }

    @Override
    public void cancelTurn(String turnId) {
        if (turnId == null || endedTurns.contains(turnId) || !cancelledTurns.add(turnId)) {
            return;
        }
        try {
            SpeechSynthesizer speechSynthesizer = this.synthesizer;
            if (speechSynthesizer != null) {
                speechSynthesizer.StopSpeakingAsync();
            }
        } catch (Exception ignored) {
            // cancel is best-effort; the turn is already marked cancelled.
        }
        emitEnd(turnId, true);
    }

    private synchronized void emitEnd(String turnId, boolean cancelled) {
        if (endedTurns.add(turnId)) {
            SpeechChannelListener current = this.listener;
            if (current != null) {
                current.onTtsEnd(turnId, cancelled);
            }
        }
    }

    private void notifyError(SpeechError error) {
        SpeechChannelListener current = this.listener;
        if (current != null) {
            current.onError(error);
        }
    }

    @Override
    public void close() {
        closeQuietly();
    }

    private void closeQuietly() {
        open = false;
        try {
            if (recognizer != null) {
                recognizer.stopContinuousRecognitionAsync();
                recognizer.close();
            }
        } catch (Exception ignored) {
            // best-effort cleanup
        }
        try {
            if (pushStream != null) {
                pushStream.close();
            }
        } catch (Exception ignored) {
            // best-effort cleanup
        }
        try {
            if (audioConfig != null) {
                audioConfig.close();
            }
        } catch (Exception ignored) {
            // best-effort cleanup
        }
        try {
            if (synthesizer != null) {
                synthesizer.close();
            }
        } catch (Exception ignored) {
            // best-effort cleanup
        }
        recognizer = null;
        synthesizer = null;
        pushStream = null;
        audioConfig = null;
    }
}
