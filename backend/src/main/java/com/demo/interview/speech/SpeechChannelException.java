package com.demo.interview.speech;

/**
 * SpeechChannelException 语音通道创建或运行失败。
 */
public class SpeechChannelException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient SpeechError error;

    public SpeechChannelException(SpeechError error) {
        super(error.message());
        this.error = error;
    }

    public SpeechChannelException(SpeechError error, Throwable cause) {
        super(error.message(), cause);
        this.error = error;
    }

    public SpeechError error() {
        return error;
    }
}
