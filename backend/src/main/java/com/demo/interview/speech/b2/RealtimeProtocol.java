package com.demo.interview.speech.b2;

import java.util.Map;
import java.util.Set;

/**
 * RealtimeProtocol Azure Realtime WebSocket 事件名与字段读取。
 */
public final class RealtimeProtocol {

    public static final String SESSION_UPDATE = "session.update";
    public static final String INPUT_AUDIO_BUFFER_APPEND = "input_audio_buffer.append";
    /** 客户端提交当前音频缓冲区。智谱 server VAD 不收尾时由本地静音触发。 */
    public static final String INPUT_AUDIO_BUFFER_COMMIT = "input_audio_buffer.commit";
    /** 清掉还没提交的音频。空闲时不让缓冲区堆到下一次开口。 */
    public static final String INPUT_AUDIO_BUFFER_CLEAR = "input_audio_buffer.clear";
    public static final String INPUT_AUDIO_BUFFER_SPEECH_STARTED = "input_audio_buffer.speech_started";
    public static final String INPUT_AUDIO_BUFFER_SPEECH_STOPPED = "input_audio_buffer.speech_stopped";
    public static final String INPUT_AUDIO_BUFFER_COMMITTED = "input_audio_buffer.committed";
    public static final String TRANSCRIPTION_COMPLETED =
            "conversation.item.input_audio_transcription.completed";
    public static final String TRANSCRIPTION_FAILED =
            "conversation.item.input_audio_transcription.failed";
    // Azure GA 协议事件名（Preview 的 response.audio.delta 系列已在 2026-04-30 废弃）；
    // GLM 仍用 Preview 风格事件名，两套都接受。
    public static final String RESPONSE_AUDIO_DELTA = "response.output_audio.delta";
    public static final String RESPONSE_AUDIO_DONE = "response.output_audio.done";
    public static final String RESPONSE_AUDIO_DELTA_LEGACY = "response.audio.delta";
    public static final String RESPONSE_AUDIO_DONE_LEGACY = "response.audio.done";
    public static final String RESPONSE_CREATE = "response.create";
    public static final String RESPONSE_CREATED = "response.created";
    public static final String RESPONSE_CANCEL = "response.cancel";
    public static final String RESPONSE_DONE = "response.done";
    public static final String ERROR = "error";
    /** 智谱在通话结束时下发，随后 WebSocket 关闭。 */
    public static final String CALL_HANGUP = "call.hangup";
    public static final String CONVERSATION_ITEM_CREATE = "conversation.item.create";

    private static final Set<String> KNOWN = Set.of(
            SESSION_UPDATE,
            INPUT_AUDIO_BUFFER_SPEECH_STARTED,
            INPUT_AUDIO_BUFFER_SPEECH_STOPPED,
            INPUT_AUDIO_BUFFER_COMMITTED,
            TRANSCRIPTION_COMPLETED,
            TRANSCRIPTION_FAILED,
            RESPONSE_AUDIO_DELTA,
            RESPONSE_AUDIO_DONE,
            RESPONSE_AUDIO_DELTA_LEGACY,
            RESPONSE_AUDIO_DONE_LEGACY,
            RESPONSE_CANCEL,
            RESPONSE_DONE,
            ERROR,
            CALL_HANGUP,
            CONVERSATION_ITEM_CREATE);

    private RealtimeProtocol() {
    }

    public static String type(Map<String, Object> event) {
        return asString(event.get("type"));
    }

    public static String delta(Map<String, Object> event) {
        return asString(event.get("delta"));
    }

    public static String transcript(Map<String, Object> event) {
        return asString(event.get("transcript"));
    }

    public static String itemId(Map<String, Object> event) {
        return asString(event.get("item_id"));
    }

    public static String errorMessage(Map<String, Object> event) {
        Object error = event.get("error");
        if (error instanceof Map<?, ?> map) {
            Object message = map.get("message");
            return message == null ? "Realtime error" : message.toString();
        }
        return asString(error);
    }

    /**
     * 读取 response.done 中 response.status（completed / cancelled / failed）。
     *
     * @param event response.done 事件
     * @return 状态字符串，缺失时返回 null
     */
    public static String responseStatus(Map<String, Object> event) {
        Object response = event.get("response");
        if (response instanceof Map<?, ?> map) {
            return asString(map.get("status"));
        }
        return null;
    }

    public static boolean isKnown(String type) {
        return type != null && KNOWN.contains(type);
    }

    private static String asString(Object value) {
        return value == null ? null : value.toString();
    }
}
