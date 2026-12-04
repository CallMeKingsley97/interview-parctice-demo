package com.demo.interview.speech.audio;

/**
 * TtsAudioChunk 一块下行 TTS 音频。
 *
 * @param turnId 轮次
 * @param seq    从 0 开始的块序号
 * @param pcm16  16kHz PCM16 mono 音频
 */
public record TtsAudioChunk(String turnId, int seq, byte[] pcm16) {
}
