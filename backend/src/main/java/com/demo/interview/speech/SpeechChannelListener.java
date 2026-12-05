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
     * 候选人这一小段已经停住（B2 本地静音提交，或服务端 speech_stopped）。
     * 开口期间被推迟的交卷从这里重新计时。B1 不发这个事件。
     */
    default void onSpeechPaused() {
        // 默认无操作。只有需要把交卷让给开口的通道才覆盖。
    }

    /**
     * 已经开过口，本地又听到人声。智谱同一轮里不会再发 speech_started，交卷要继续让开。
     * 不打断正在播放的面试官音频，打断仍走 {@link #onSpeechStarted()} 或页面的 BARGE_IN。
     */
    default void onUserContinued() {
        // 默认无操作。
    }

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
