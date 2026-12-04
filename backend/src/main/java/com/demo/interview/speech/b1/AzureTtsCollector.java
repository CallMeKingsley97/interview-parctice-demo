package com.demo.interview.speech.b1;

import com.demo.interview.speech.SpeechChannelException;
import com.demo.interview.speech.SpeechError;
import com.microsoft.cognitiveservices.speech.ResultReason;
import com.microsoft.cognitiveservices.speech.SpeechSynthesisResult;
import com.microsoft.cognitiveservices.speech.SpeechSynthesizer;

/**
 * AzureTtsCollector 负责整轮合成并把 Raw16k PCM16 收进内存。
 */
public final class AzureTtsCollector {

    private AzureTtsCollector() {
    }

    /**
     * 合成一句话并返回 Raw16kHz16BitMonoPcm 字节。
     *
     * @param synthesizer 合成器
     * @param text        后端已确定文本
     * @return PCM16 字节
     */
    public static byte[] synthesize(SpeechSynthesizer synthesizer, String text) {
        if (text == null || text.isBlank()) {
            return new byte[0];
        }
        try {
            SpeechSynthesisResult result = synthesizer.SpeakText(text);
            if (result == null) {
                throw new SpeechChannelException(new SpeechError(
                        SpeechError.SPEECH_SYNTHESIS_FAILED, "Empty speech synthesis result", false, true));
            }
            if (result.getReason() != ResultReason.SynthesizingAudioCompleted) {
                throw new SpeechChannelException(new SpeechError(
                        SpeechError.SPEECH_SYNTHESIS_FAILED,
                        "Speech synthesis failed: " + result.getReason(), false, true));
            }
            byte[] audio = result.getAudioData();
            return audio == null ? new byte[0] : audio;
        } catch (SpeechChannelException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new SpeechChannelException(new SpeechError(
                    SpeechError.SPEECH_SYNTHESIS_FAILED,
                    "Speech synthesis failed: " + ex.getMessage(), false, true), ex);
        }
    }
}
