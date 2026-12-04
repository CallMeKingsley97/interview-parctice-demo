package com.demo.interview.speech;

import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.common.type.TranscriptSource;

/**
 * SpeechChannelListener 语音通道事件回调。编排器只依赖此接口，不感知 B1/B2 差异。
 */
public interface SpeechChannelListener {

    /**
     * 会话内语音通道发生模式变化（典型场景：B2 断线降级为 B1）。
     *
     * @param mode   新的生效模式
     * @param reason 变化原因，与 SPEECH_MODE.reason 取值一致
     */
    default void onModeChanged(SpeechMode mode, String reason) {
        // 默认无操作，由需要感知模式的编排器覆盖。
    }

    /**
     * 临时转写。
     *
     * @param text 临时文本
     */
    void onPartialTranscript(String text);

    /**
     * 定稿转写。
     *
     * @param text   定稿文本
     * @param source 转写来源
     */
    void onFinalTranscript(String text, TranscriptSource source);

    /**
     * 检测到候选人开始说话（B2 server VAD；B1 可选）。
     */
    void onSpeechStarted();

    /**
     * 一轮 TTS 开始。
     *
     * @param turnId      轮次
     * @param totalChunks 总块数
     */
    void onTtsBegin(String turnId, int totalChunks);

    /**
     * 一块 TTS 音频。
     *
     * @param turnId 轮次
     * @param seq    从 0 开始的序号
     * @param pcm16  3200 字节 PCM
     */
    void onTtsChunk(String turnId, int seq, byte[] pcm16);

    /**
     * 一轮 TTS 结束。
     *
     * @param turnId    轮次
     * @param cancelled 是否被取消
     */
    void onTtsEnd(String turnId, boolean cancelled);

    /**
     * 通道错误。
     *
     * @param error 错误信息
     */
    void onError(SpeechError error);
}
