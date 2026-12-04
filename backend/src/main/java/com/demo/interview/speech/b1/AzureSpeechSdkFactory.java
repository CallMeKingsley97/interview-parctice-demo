package com.demo.interview.speech.b1;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.speech.SpeechChannelException;
import com.demo.interview.speech.SpeechError;
import com.microsoft.cognitiveservices.speech.PropertyId;
import com.microsoft.cognitiveservices.speech.SpeechConfig;
import com.microsoft.cognitiveservices.speech.SpeechRecognizer;
import com.microsoft.cognitiveservices.speech.SpeechSynthesisOutputFormat;
import com.microsoft.cognitiveservices.speech.SpeechSynthesizer;
import com.microsoft.cognitiveservices.speech.audio.AudioConfig;
import org.springframework.stereotype.Component;

/**
 * AzureSpeechSdkFactory 懒创建 Azure Speech SDK 对象，凭据缺失或 native 库不可用时只在建通道阶段失败。
 */
@Component
public class AzureSpeechSdkFactory {

    private final InterviewProperties properties;

    public AzureSpeechSdkFactory(InterviewProperties properties) {
        this.properties = properties;
    }

    /**
     * 是否配置了 Azure Speech 凭据。
     *
     * @return 配置完整返回 true
     */
    public boolean isConfigured() {
        InterviewProperties.Azure azure = properties.azure();
        InterviewProperties.Azure.Speech speech = azure == null ? null : azure.speech();
        return speech != null && notBlank(speech.key()) && notBlank(speech.region());
    }

    /**
     * 创建 SpeechConfig，并应用本场静音分段时长。
     *
     * @param silenceMs 静音分段毫秒
     * @return SDK 配置
     */
    public SpeechConfig createSpeechConfig(long silenceMs) {
        if (!isConfigured()) {
            throw unavailable("Azure Speech credentials are not configured");
        }
        try {
            InterviewProperties.Azure.Speech speech = properties.azure().speech();
            SpeechConfig config = SpeechConfig.fromSubscription(speech.key(), speech.region());
            config.setSpeechSynthesisOutputFormat(SpeechSynthesisOutputFormat.Raw16Khz16BitMonoPcm);
            config.setProperty(PropertyId.Speech_SegmentationSilenceTimeoutMs,
                    String.valueOf(silenceMs));
            return config;
        } catch (Exception | LinkageError ex) {
            // Missing native library surfaces as LinkageError during SDK class initialization.
            throw unavailable("Azure Speech SDK is unavailable: " + ex.getMessage());
        }
    }

    /**
     * 创建连续识别器。
     *
     * @param config     SDK 配置
     * @param audioInput 推流输入
     * @return 识别器
     */
    public SpeechRecognizer createRecognizer(SpeechConfig config, AudioConfig audioConfig) {
        try {
            return new SpeechRecognizer(config, audioConfig);
        } catch (Exception | LinkageError ex) {
            throw unavailable("Azure Speech recognizer is unavailable: " + ex.getMessage());
        }
    }

    /**
     * 创建语音合成器。
     *
     * @param config SDK 配置
     * @return 合成器
     */
    public SpeechSynthesizer createSynthesizer(SpeechConfig config) {
        try {
            return new SpeechSynthesizer(config, null);
        } catch (Exception | LinkageError ex) {
            throw unavailable("Azure Speech synthesizer is unavailable: " + ex.getMessage());
        }
    }

    private SpeechChannelException unavailable(String message) {
        return new SpeechChannelException(new SpeechError(
                SpeechError.SPEECH_CHANNEL_UNAVAILABLE, message, true, true));
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
