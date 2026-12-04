package com.demo.interview.speech;

import com.demo.interview.speech.audio.PcmUtils;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PcmUtils 上行 1280 字节帧校验、24k→16k 重采样、100ms 切块与图片魔数。
 */
class PcmUtilsTest {

    @Test
    void validFrameIsExactly1280Bytes() {
        assertThat(PcmUtils.FRAME_BYTES).isEqualTo(1280);
        assertThat(PcmUtils.isValidFrame(new byte[1280])).isTrue();
        assertThat(PcmUtils.isValidFrame(new byte[1279])).isFalse();
        assertThat(PcmUtils.isValidFrame(new byte[1281])).isFalse();
        assertThat(PcmUtils.isValidFrame(new byte[0])).isFalse();
        assertThat(PcmUtils.isValidFrame(null)).isFalse();
    }

    @Test
    void pcm16RequiresEvenNonZeroLength() {
        assertThat(PcmUtils.isPcm16(new byte[2])).isTrue();
        assertThat(PcmUtils.isPcm16(new byte[3])).isFalse();
        assertThat(PcmUtils.isPcm16(new byte[0])).isFalse();
        assertThat(PcmUtils.isPcm16(null)).isFalse();
    }

    @Test
    void resample24kTo16kProducesTwoThirdsSamples() {
        byte[] input = new byte[2400 * 2];
        byte[] output = PcmUtils.resample24kTo16k(input);
        assertThat(output.length).isEqualTo(1600 * 2);
    }

    @Test
    void resamplePreservesConstantSignal() {
        // 恒定采样值 1000：线性插值后仍为 1000。
        short value = 1000;
        byte[] input = new byte[300 * 2];
        for (int i = 0; i < 300; i++) {
            input[i * 2] = (byte) (value & 0xFF);
            input[i * 2 + 1] = (byte) ((value >> 8) & 0xFF);
        }
        byte[] output = PcmUtils.resample24kTo16k(input);
        assertThat(output.length).isEqualTo(200 * 2);
        for (int i = 0; i < 200; i++) {
            short actual = (short) ((output[i * 2] & 0xFF) | ((output[i * 2 + 1] & 0xFF) << 8));
            assertThat(actual).as("sample %d", i).isEqualTo(value);
        }
    }

    @Test
    void resampleHandlesTinyAndEmptyInput() {
        assertThat(PcmUtils.resample24kTo16k(null)).isEmpty();
        assertThat(PcmUtils.resample24kTo16k(new byte[1])).isEmpty();
        assertThat(PcmUtils.resample24kTo16k(new byte[0])).isEmpty();
    }

    @Test
    void chunkSplitsInto100msBlocksWithShortTail() {
        assertThat(PcmUtils.CHUNK_BYTES).isEqualTo(3200);
        byte[] pcm = new byte[3200 * 2 + 100];
        List<byte[]> chunks = PcmUtils.chunk(pcm, PcmUtils.CHUNK_BYTES);
        assertThat(chunks).hasSize(3);
        assertThat(chunks.get(0)).hasSize(3200);
        assertThat(chunks.get(1)).hasSize(3200);
        assertThat(chunks.get(2)).hasSize(100);
    }

    @Test
    void chunkRejectsEmptyInputAndNonPositiveSize() {
        assertThat(PcmUtils.chunk(null, 3200)).isEmpty();
        assertThat(PcmUtils.chunk(new byte[0], 3200)).isEmpty();
        assertThat(PcmUtils.chunk(new byte[10], 0)).isEmpty();
        assertThat(PcmUtils.chunk(new byte[10], -1)).isEmpty();
    }

    @Test
    void jpegAndPngMagicDetection() {
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00};
        byte[] png = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
        byte[] other = {0x00, 0x01, 0x02, 0x03};
        assertThat(PcmUtils.isJpeg(jpeg)).isTrue();
        assertThat(PcmUtils.isPng(png)).isTrue();
        assertThat(PcmUtils.isJpegOrPng(jpeg)).isTrue();
        assertThat(PcmUtils.isJpegOrPng(png)).isTrue();
        assertThat(PcmUtils.isJpegOrPng(other)).isFalse();
        assertThat(PcmUtils.isJpeg(null)).isFalse();
        assertThat(PcmUtils.isPng(null)).isFalse();
        assertThat(PcmUtils.isJpegOrPng(new byte[2])).isFalse();
    }
}
