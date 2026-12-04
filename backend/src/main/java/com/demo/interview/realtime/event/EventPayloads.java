package com.demo.interview.realtime.event;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Base64;

/**
 * EventPayloads 合同 6.3 / 6.4 的服务端事件负载与客户端帧结构。
 */
public final class EventPayloads {

    /** 下行音频固定采样率。 */
    public static final int AUDIO_SAMPLE_RATE = 16000;

    /** 下行音频编码。 */
    public static final String AUDIO_ENCODING = "PCM_S16LE";

    /** 下行音频声道数。 */
    public static final int AUDIO_CHANNELS = 1;

    private EventPayloads() {
    }

    /** SPEECH_MODE：连接后首个业务帧；降级时再次发送。 */
    public record SpeechMode(String mode, String reason, String requestedMode) {
    }

    /** PLAN_STATUS：计划状态。 */
    public record PlanStatus(String status, String message) {
    }

    /** AI_STATE：面试官状态。 */
    public record AiState(String state, String turnId) {
    }

    /**
     * AI_TEXT：面试官当前文字；kind 为 TurnKind。referenceZh 只用于显示。
     * slotNo 与 totalSlots 可选，收尾时用来把进度收成已经问到的槽数。
     */
    public record AiText(String kind, String text, @JsonProperty("final") boolean finalText,
                         @JsonInclude(JsonInclude.Include.NON_NULL) String referenceZh,
                         @JsonInclude(JsonInclude.Include.NON_NULL) Integer slotNo,
                         @JsonInclude(JsonInclude.Include.NON_NULL) Integer totalSlots) {

        public AiText(String kind, String text, boolean finalText) {
            this(kind, text, finalText, null, null, null);
        }

        public AiText(String kind, String text, boolean finalText, String referenceZh) {
            this(kind, text, finalText, referenceZh, null, null);
        }
    }

    /** QUESTION：主问题、追问或澄清文字与进度。referenceZh 只用于显示，text 与口播相同。 */
    public record Question(int slotNo, int totalSlots, String questionType, String kind,
                           String text, int followUpCount,
                           @JsonInclude(JsonInclude.Include.NON_NULL) String referenceZh) {

        public Question(int slotNo, int totalSlots, String questionType, String kind,
                        String text, int followUpCount) {
            this(slotNo, totalSlots, questionType, kind, text, followUpCount, null);
        }
    }

    /** USER_TRANSCRIPT：候选人转写。 */
    public record UserTranscript(String text, @JsonProperty("final") boolean finalText,
                                 String source, String classification) {
    }

    /** TTS_BEGIN：一轮下行音频开始。 */
    public record TtsBegin(String turnId, int sampleRate, String encoding, int totalChunks) {
    }

    /** TTS_END：一轮下行音频结束或被打断。 */
    public record TtsEnd(String turnId, int lastSeq, boolean cancelled) {
    }

    /** TURN_END：本轮 AI 输出结束。 */
    public record TurnEnd(String turnId, String nextAction) {
    }

    /** REPORT_STATUS：报告状态。 */
    public record ReportStatus(String status) {
    }

    /** ERROR：错误帧；fatal 时关闭连接。 */
    public record Error(String code, String message, boolean fatal, boolean retryable) {
    }

    /** PONG：心跳响应。 */
    public record Pong(long clientSeq, String serverTime) {
    }

    /** TTS_CHUNK：音频连接下行 JSON 音频块。 */
    public record TtsChunk(String type, String turnId, int seq, int sampleRate,
                           String encoding, int channels, String dataBase64) {

        /**
         * 构造一块 PCM16 音频。
         *
         * @param turnId 轮次
         * @param seq    从 0 开始的块序号
         * @param pcm16  16kHz PCM16 mono 音频
         * @return 音频块
         */
        public static TtsChunk of(String turnId, int seq, byte[] pcm16) {
            return new TtsChunk(ServerEvent.TYPE_TTS_CHUNK, turnId, seq, AUDIO_SAMPLE_RATE,
                    AUDIO_ENCODING, AUDIO_CHANNELS, Base64.getEncoder().encodeToString(pcm16));
        }
    }

    /** 客户端事件帧；未知字段由 Jackson 忽略。 */
    public record ClientFrame(String type, Long clientSeq, ClientPayload payload) {
    }

    /** 客户端帧负载。 */
    public record ClientPayload(String at, String turnId, Long lastPlayedAudioSeq, String clientVersion) {
    }
}
