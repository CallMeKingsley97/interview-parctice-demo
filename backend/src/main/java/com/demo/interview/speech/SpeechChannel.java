package com.demo.interview.speech;

/**
 * SpeechChannel 一场面试内语音识别与合成的统一抽象。B1/B2 实现必须满足同一契约。
 */
public interface SpeechChannel extends AutoCloseable {

    /**
     * 打开通道并注册监听器。
     *
     * @param listener 通道事件监听器
     */
    void open(SpeechChannelListener listener);

    /**
     * 推送一帧 16kHz PCM16 mono 音频，固定 1280 字节。
     *
     * @param pcm16 音频帧
     */
    void pushAudio(byte[] pcm16);

    /**
     * 朗读后端已经确定的句子。
     *
     * @param turnId 当前轮次
     * @param text   后端确定的文本
     */
    void speak(String turnId, String text);

    /**
     * 取消指定轮次尚未播完的音频，幂等。
     *
     * @param turnId 轮次
     */
    void cancelTurn(String turnId);

    /**
     * 关闭通道并释放底层资源。
     */
    @Override
    void close();
}
