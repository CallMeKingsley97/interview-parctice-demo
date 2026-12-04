package com.demo.interview.speech;

/**
 * SpeechError 语音通道错误描述。
 *
 * @param code      错误码
 * @param message   可读信息
 * @param fatal     是否致命
 * @param retryable 是否可重试
 */
public record SpeechError(String code, String message, boolean fatal, boolean retryable) {

    public static final String SPEECH_CHANNEL_UNAVAILABLE = "SPEECH_CHANNEL_UNAVAILABLE";
    public static final String SPEECH_RECOGNITION_FAILED = "SPEECH_RECOGNITION_FAILED";
    public static final String SPEECH_SYNTHESIS_FAILED = "SPEECH_SYNTHESIS_FAILED";
    public static final String SPEECH_PROTOCOL_ERROR = "SPEECH_PROTOCOL_ERROR";
}
