package com.demo.interview.speech.audio;

import java.util.ArrayList;
import java.util.List;

/**
 * PcmUtils 16kHz/24kHz PCM16 mono 音频工具：帧校验、16k↔24k 双向线性重采样、100ms 切块。
 */
public final class PcmUtils {

    /** 上行帧字节数：40ms、16kHz、16bit、mono。 */
    public static final int FRAME_BYTES = 1280;

    /** 上行帧时长（毫秒）。 */
    public static final int FRAME_DURATION_MS = 40;

    /** 下行块字节数：100ms、16kHz、16bit、mono。 */
    public static final int CHUNK_BYTES = 3200;

    /** 下行块时长（毫秒）。 */
    public static final int CHUNK_DURATION_MS = 100;

    /** 输入采样率。 */
    public static final int INPUT_SAMPLE_RATE = 24000;

    /** 输出采样率。 */
    public static final int OUTPUT_SAMPLE_RATE = 16000;

    private PcmUtils() {
    }

    /**
     * 校验是否为合法的 16kHz PCM16 mono 帧。
     *
     * @param pcm 音频
     * @return 合法返回 true
     */
    public static boolean isValidFrame(byte[] pcm) {
        return pcm != null && pcm.length == FRAME_BYTES;
    }

    /**
     * 校验字节数组是否可按 PCM16 采样处理。
     *
     * @param pcm 音频
     * @return 合法返回 true
     */
    public static boolean isPcm16(byte[] pcm) {
        return pcm != null && pcm.length > 0 && pcm.length % 2 == 0;
    }

    /**
     * 24kHz PCM16 mono 线性重采样为 16kHz（3 个输入样本映射为 2 个输出样本）。
     *
     * @param input 24kHz PCM16 小端字节
     * @return 16kHz PCM16 小端字节
     */
    public static byte[] resample24kTo16k(byte[] input) {
        if (input == null || input.length < 2) {
            return new byte[0];
        }
        int inputSamples = input.length / 2;
        int outputSamples = (int) Math.round(inputSamples * (double) OUTPUT_SAMPLE_RATE / INPUT_SAMPLE_RATE);
        byte[] output = new byte[outputSamples * 2];
        for (int i = 0; i < outputSamples; i++) {
            double sourcePosition = i * (double) INPUT_SAMPLE_RATE / OUTPUT_SAMPLE_RATE;
            int leftIndex = (int) Math.floor(sourcePosition);
            int rightIndex = Math.min(leftIndex + 1, inputSamples - 1);
            double fraction = sourcePosition - leftIndex;
            short left = readShort(input, leftIndex);
            short right = readShort(input, rightIndex);
            short value = (short) Math.round(left + (right - left) * fraction);
            output[i * 2] = (byte) (value & 0xFF);
            output[i * 2 + 1] = (byte) ((value >> 8) & 0xFF);
        }
        return output;
    }

    /**
     * 16kHz PCM16 mono 线性重采样为 24kHz（GA Realtime 的 whisper-1 输入要求 24k）。
     *
     * @param input 16kHz PCM16 小端字节
     * @return 24kHz PCM16 小端字节
     */
    public static byte[] resample16kTo24k(byte[] input) {
        if (input == null || input.length < 2) {
            return new byte[0];
        }
        int inputSamples = input.length / 2;
        int outputSamples = (int) Math.round(inputSamples
                * (double) INPUT_SAMPLE_RATE / OUTPUT_SAMPLE_RATE);
        byte[] output = new byte[outputSamples * 2];
        for (int i = 0; i < outputSamples; i++) {
            double sourcePosition = i * (double) OUTPUT_SAMPLE_RATE / INPUT_SAMPLE_RATE;
            int leftIndex = (int) Math.floor(sourcePosition);
            int rightIndex = Math.min(leftIndex + 1, inputSamples - 1);
            double fraction = sourcePosition - leftIndex;
            short left = readShort(input, leftIndex);
            short right = readShort(input, rightIndex);
            short value = (short) Math.round(left + (right - left) * fraction);
            output[i * 2] = (byte) (value & 0xFF);
            output[i * 2 + 1] = (byte) ((value >> 8) & 0xFF);
        }
        return output;
    }

    /**
     * 按固定字节数切块，最后一块可以不足。
     *
     * @param pcm       音频
     * @param chunkSize 块大小
     * @return 块列表
     */
    public static List<byte[]> chunk(byte[] pcm, int chunkSize) {
        List<byte[]> chunks = new ArrayList<>();
        if (pcm == null || pcm.length == 0 || chunkSize <= 0) {
            return chunks;
        }
        for (int offset = 0; offset < pcm.length; offset += chunkSize) {
            int length = Math.min(chunkSize, pcm.length - offset);
            byte[] chunk = new byte[length];
            System.arraycopy(pcm, offset, chunk, 0, length);
            chunks.add(chunk);
        }
        return chunks;
    }

    /**
     * 判定是否为 JPEG/PNG 图片魔数。
     *
     * @param data 文件字节
     * @return JPEG 或 PNG 返回 true
     */
    public static boolean isJpegOrPng(byte[] data) {
        return isJpeg(data) || isPng(data);
    }

    /**
     * JPEG 魔数判定。
     *
     * @param data 文件字节
     * @return 是 JPEG 返回 true
     */
    public static boolean isJpeg(byte[] data) {
        return data != null && data.length >= 3
                && (data[0] & 0xFF) == 0xFF
                && (data[1] & 0xFF) == 0xD8
                && (data[2] & 0xFF) == 0xFF;
    }

    /**
     * PNG 魔数判定。
     *
     * @param data 文件字节
     * @return 是 PNG 返回 true
     */
    public static boolean isPng(byte[] data) {
        if (data == null || data.length < 8) {
            return false;
        }
        byte[] magic = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        for (int i = 0; i < magic.length; i++) {
            if (data[i] != magic[i]) {
                return false;
            }
        }
        return true;
    }

    private static short readShort(byte[] data, int sampleIndex) {
        int low = data[sampleIndex * 2] & 0xFF;
        int high = data[sampleIndex * 2 + 1] & 0xFF;
        return (short) ((high << 8) | low);
    }
}
