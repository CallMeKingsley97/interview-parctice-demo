package com.demo.interview.speech.b2;

import java.util.Map;
import java.util.Set;

/**
 * RealtimeProtocol Azure Realtime WebSocket 事件名与字段读取。
 */
public final class RealtimeProtocol {

    public static final String SESSION_UPDATE = "session.update";
    public static final String INPUT_AUDIO_BUFFER_APPEND = "input_audio_buffer.append";
    public static final String INPUT_AUDIO_BUFFER_SPEECH_STARTED = "input_audio_buffer.speech_started";
    public static final String TRANSCRIPTION_COMPLETED =
            "conversation.item.input_audio_transcription.completed";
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

    private static final Set<String> KNOWN = Set.of(
            SESSION_UPDATE,
            INPUT_AUDIO_BUFFER_SPEECH_STARTED,
            TRANSCRIPTION_COMPLETED,
            RESPONSE_AUDIO_DELTA,
            RESPONSE_AUDIO_DONE,
            RESPONSE_AUDIO_DELTA_LEGACY,
            RESPONSE_AUDIO_DONE_LEGACY,
            RESPONSE_CANCEL,
            RESPONSE_DONE,
            ERROR);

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
