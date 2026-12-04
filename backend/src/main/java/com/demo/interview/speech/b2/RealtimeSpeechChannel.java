package com.demo.interview.speech.b2;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.json.JsonCodec;
import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.common.type.TranscriptSource;
import com.demo.interview.speech.SessionSpeechContext;
import com.demo.interview.speech.SpeechChannel;
import com.demo.interview.speech.SpeechChannelException;
import com.demo.interview.speech.SpeechChannelListener;
import com.demo.interview.speech.SpeechError;
import com.demo.interview.speech.audio.PcmUtils;
import com.demo.interview.speech.b1.AzureSpeechSdkFactory;
import com.demo.interview.speech.b1.PipelineSpeechChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.net.http.WebSocket;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * RealtimeSpeechChannel B2 通道：Azure Realtime WebSocket，server VAD + 模型转写 + 24k 音频下转 16k。
 */
public class RealtimeSpeechChannel implements SpeechChannel {

    private static final Logger log = LoggerFactory.getLogger(RealtimeSpeechChannel.class);

    /** Azure Realtime 转写模型固定值，不属于对外配置项。 */
    private static final String TRANSCRIPTION_MODEL = "whisper-1";

    private static final int MAX_TURN_AUDIO_BYTES = 4 * 1024 * 1024;
    // 需 >= AzureRealtimeWebSocketClient.CONNECT_TIMEOUT：跨区域握手峰值可超 5s。
    private static final long CONNECT_TIMEOUT_SECONDS = 10;
    private static final String REASON_FALLBACK = "fallback";

    private final InterviewProperties properties;
    private final JsonCodec jsonCodec;
    private final AzureSpeechSdkFactory sdkFactory;
    private final long silenceMs;
    private final Executor ttsExecutor;
    private final AzureRealtimeWebSocketClient client;
    private final Set<String> cancelledTurns = ConcurrentHashMap.newKeySet();
    private final Set<String> endedTurns = ConcurrentHashMap.newKeySet();

    private volatile SpeechChannelListener listener;
    private volatile SessionSpeechContext context;
    private volatile String currentTurnId;
    private volatile String lastSpokenTurnId;
    private volatile String lastSpokenText;
    private volatile ByteArrayOutputStream audioBuffer = new ByteArrayOutputStream();
    private volatile boolean audioReceived;
    private volatile boolean speakingTurnActive;
    private volatile boolean open;
    private volatile boolean closed;
    private volatile boolean degraded;
    /** 服务端是否有生成中的 response；无活跃 response 时发 cancel 会被 GA 拒绝并回 error。 */
    private volatile boolean responseActive;
    private volatile SpeechChannel fallbackChannel;

    public RealtimeSpeechChannel(InterviewProperties properties, JsonCodec jsonCodec,
                                 AzureSpeechSdkFactory sdkFactory, long silenceMs, Executor ttsExecutor) {
        this.properties = properties;
        this.jsonCodec = jsonCodec;
        this.sdkFactory = sdkFactory;
        this.silenceMs = silenceMs;
        this.ttsExecutor = ttsExecutor;
        this.client = new AzureRealtimeWebSocketClient(properties, jsonCodec);
    }

    @Override
    public void open(SpeechChannelListener channelListener) {
        this.listener = channelListener;
        try {
            CompletableFuture<WebSocket> future = client.connect(new Listener());
            future.get(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            sendSessionUpdate();
            this.open = true;
        } catch (SpeechChannelException ex) {
            // Factory owns the open-time fallback; suppress runtime degradation for this instance.
            this.degraded = true;
            closeQuietly();
            throw ex;
        } catch (Exception ex) {
            this.degraded = true;
            closeQuietly();
            throw new SpeechChannelException(new SpeechError(
                    SpeechError.SPEECH_CHANNEL_UNAVAILABLE,
                    "Failed to open B2 realtime channel: " + ex.getMessage(), true, true), ex);
        }
    }

    private void sendSessionUpdate() {
        if (client.usesGlm()) {
            sendGlmSessionUpdate();
            return;
        }
        // Azure Realtime GA 协议（Preview 于 2026-04-30 下线）：采样率/转写/VAD 移入 audio.input/output 嵌套结构。
        // 服务端输入固定 24k（16k 仅 MAI 转写模型可用）；create_response/interrupt_response 关闭，
        // 转写仍由 VAD 提交音频段产生，但回答内容完全由后端 speak() 驱动，模型不得自选问题。
        Map<String, Object> input = Map.of(
                "format", Map.of("type", "audio/pcm", "rate", PcmUtils.INPUT_SAMPLE_RATE),
                "transcription", Map.of("model", TRANSCRIPTION_MODEL),
                "turn_detection", Map.of(
                        "type", "server_vad",
                        "silence_duration_ms", (int) properties.answer().silenceMs(),
                        "create_response", false,
                        "interrupt_response", false));
        Map<String, Object> output = Map.of(
                "format", Map.of("type", "audio/pcm", "rate", PcmUtils.INPUT_SAMPLE_RATE));
        Map<String, Object> session = Map.of(
                "type", "realtime",
                "instructions", RealtimeInstructions.build(context),
                "audio", Map.of("input", input, "output", output));
        client.send(Map.of("type", RealtimeProtocol.SESSION_UPDATE, "session", session));
    }

    /**
     * 智谱 GLM 的会话字段。Azure / OpenAI 仍走 {@link #sendSessionUpdate()} 的原分支。
     */
    private void sendGlmSessionUpdate() {
        Map<String, Object> session = Map.of(
                "model", client.glmModel(),
                "modalities", List.of("text", "audio"),
                "instructions", RealtimeInstructions.build(context),
                "voice", "tongtong",
                "input_audio_format", "pcm16",
                "output_audio_format", "pcm",
                "turn_detection", Map.of(
                        "type", "server_vad",
                        "create_response", false,
                        "interrupt_response", true,
                        "silence_duration_ms", (int) properties.answer().silenceMs()),
                "beta_fields", Map.of(
                        "chat_mode", "audio",
                        "greeting_config", Map.of("enable", false)));
        client.send(Map.of("type", RealtimeProtocol.SESSION_UPDATE, "session", session));
    }

    /**
     * 设置当前会话上下文，必须在 open 之前调用。
     *
     * @param speechContext 会话上下文
     */
    public void setContext(SessionSpeechContext speechContext) {
        this.context = speechContext;
    }

    @Override
    public void pushAudio(byte[] pcm16) {
        SpeechChannel fallback = this.fallbackChannel;
        if (fallback != null) {
            fallback.pushAudio(pcm16);
            return;
        }
        if (!open || !PcmUtils.isValidFrame(pcm16)) {
            return;
        }
        // Azure GA 输入固定 24k，需上采样；GLM 收 16k pcm16，原样发送。
        byte[] upstream = client.usesGlm() ? pcm16 : PcmUtils.resample16kTo24k(pcm16);
        String base64 = Base64.getEncoder().encodeToString(upstream);
        try {
            client.send(Map.of(
                    "type", RealtimeProtocol.INPUT_AUDIO_BUFFER_APPEND,
                    "audio", base64));
        } catch (SpeechChannelException ex) {
            degradeToB1("failed to append audio: " + ex.getMessage());
        }
    }

    @Override
    public void speak(String turnId, String text) {
        SpeechChannel fallback = this.fallbackChannel;
        if (fallback != null) {
            fallback.speak(turnId, text);
            return;
        }
        if (!open || text == null || text.isBlank()) {
            return;
        }
        // speak 标志一轮新的 TTS 生命周期；同一 turnId 复播时重置缓冲与结束标记。
        this.currentTurnId = turnId;
        this.lastSpokenTurnId = turnId;
        this.lastSpokenText = text;
        this.audioBuffer = new ByteArrayOutputStream();
        this.audioReceived = false;
        this.speakingTurnActive = true;
        this.endedTurns.remove(turnId);
        try {
            if (client.usesGlm()) {
                // GLM 走 Preview 风格：assistant 消息 + response.create 引用朗读。
                Map<String, Object> item = Map.of(
                        "type", "conversation.item.create",
                        "item", Map.of(
                                "type", "message",
                                "role", "assistant",
                                "content", List.of(Map.of("type", "input_text", "text", text))));
                client.send(item);
                client.send(Map.of(
                        "type", RealtimeProtocol.RESPONSE_CREATE,
                        "response", Map.of(
                                "modalities", List.of("audio"),
                                "instructions", "Read the provided assistant message verbatim. Do not add anything.")));
            } else {
                // Azure GA 实测：response.create 引用会话内 assistant 消息不可靠（模型报 "No assistant
                // message was provided"）；把句子直接嵌进 response.instructions 可稳定逐字朗读。
                // 句子内的换行压成空格、双引号换成单引号，避免破坏指令边界。
                String safeText = text.replace('"', '\'').replaceAll("\\s+", " ").trim();
                Map<String, Object> response = Map.of(
                        "instructions", "Say exactly the following sentence, adding and changing nothing: \""
                                + safeText + "\"");
                client.send(Map.of(
                        "type", RealtimeProtocol.RESPONSE_CREATE,
                        "response", response));
            }
        } catch (SpeechChannelException ex) {
            log.warn("Failed to send realtime speak commands; degrading. turnId={}", turnId, ex);
            degradeToB1("failed to speak: " + ex.getMessage());
        }
    }

    @Override
    public void cancelTurn(String turnId) {
        SpeechChannel fallback = this.fallbackChannel;
        if (fallback != null) {
            fallback.cancelTurn(turnId);
            return;
        }
        if (turnId == null || endedTurns.contains(turnId) || !cancelledTurns.add(turnId)) {
            return;
        }
        try {
            // GA 下无活跃 response 时发 response.cancel 会回 error 事件（此前会误触发整场降级）；
            // Azure 只在服务端生成中时取消（responseActive 精确跟踪）。GLM 无此限制，保持原样。
            if (client.isOpen() && (client.usesGlm() || responseActive)) {
                client.send(Map.of("type", RealtimeProtocol.RESPONSE_CANCEL));
            }
        } catch (Exception ignored) {
            // cancel is best-effort; the turn is already marked cancelled.
        }
        emitEnd(turnId, true);
    }

    private void handleEvent(Map<String, Object> event) {
        if (fallbackChannel != null) {
            // 已降级：迟到事件由 B1 通道接管，B2 不得再发 TTS_BEGIN/END 或转写。
            log.debug("Realtime event ignored after fallback. event={}", event.get("type"));
            return;
        }
        String type = RealtimeProtocol.type(event);
        if (type == null) {
            return;
        }
        log.debug("Realtime event received. type={}", type);
        switch (type) {
            case RealtimeProtocol.INPUT_AUDIO_BUFFER_SPEECH_STARTED -> notifySpeechStarted();
            case RealtimeProtocol.TRANSCRIPTION_COMPLETED -> {
                String transcript = RealtimeProtocol.transcript(event);
                if (transcript != null && !transcript.isBlank()) {
                    listener.onFinalTranscript(transcript, TranscriptSource.B2_REALTIME_MODEL);
                }
            }
            case RealtimeProtocol.RESPONSE_CREATED -> responseActive = true;
            case RealtimeProtocol.RESPONSE_AUDIO_DELTA, RealtimeProtocol.RESPONSE_AUDIO_DELTA_LEGACY ->
                    appendAudio(RealtimeProtocol.delta(event));
            case RealtimeProtocol.RESPONSE_AUDIO_DONE, RealtimeProtocol.RESPONSE_AUDIO_DONE_LEGACY -> {
                // audio bytes are flushed on response.done, which carries the turn completion
            }
            case RealtimeProtocol.RESPONSE_DONE -> {
                responseActive = false;
                handleResponseDone(event);
            }
            case RealtimeProtocol.ERROR -> {
                String message = RealtimeProtocol.errorMessage(event);
                if (message != null && message.startsWith("Cancellation failed")) {
                    // 竞态收尾：cancel 到达时 response 恰好已结束。本轮已按取消处理，
                    // 会话健康，不降级（GA 对无活跃 response 的 cancel 会回此错误）。
                    responseActive = false;
                    log.debug("Benign cancellation race ignored. message={}", message);
                    return;
                }
                // Do not surface the error to the orchestrator when B1 can take over silently:
                // a non-fatal error makes the orchestrator resume the pending post-speech action early.
                log.warn("Realtime error event. message={}", message);
                degradeToB1("realtime error event");
            }
            default -> log.debug("Ignoring unknown realtime event. type={}", type);
        }
    }

    private void appendAudio(String base64Delta) {
        if (base64Delta == null || base64Delta.isBlank()) {
            return;
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(base64Delta);
            ByteArrayOutputStream buffer = this.audioBuffer;
            if (buffer.size() + decoded.length > MAX_TURN_AUDIO_BYTES) {
                // 单轮上限 4MB：超限丢弃后续 delta 并告警，已缓冲部分仍按整轮播报。
                log.warn("Realtime turn audio exceeded 4MB; truncating. turnId={}", currentTurnId);
                return;
            }
            buffer.write(decoded, 0, decoded.length);
            this.audioReceived = true;
        } catch (IllegalArgumentException ex) {
            log.warn("Invalid base64 audio delta ignored. turnId={}", currentTurnId);
        }
    }

    private void handleResponseDone(Map<String, Object> event) {
        String status = RealtimeProtocol.responseStatus(event);
        if ("cancelled".equals(status)) {
            // 上一轮被 response.cancel 的迟到收尾：丢弃缓冲，不再发 TTS_END。
            this.audioBuffer = new ByteArrayOutputStream();
            this.audioReceived = false;
            return;
        }
        if ("failed".equals(status)) {
            degradeToB1("response failed");
            return;
        }
        flushAudio();
    }

    private void flushAudio() {
        String turnId = this.currentTurnId;
        if (turnId == null) {
            return;
        }
        if (cancelledTurns.contains(turnId) || endedTurns.contains(turnId)) {
            // late response.done after a cancel: drop buffered audio and never emit a second TTS_END
            this.audioBuffer = new ByteArrayOutputStream();
            this.audioReceived = false;
            return;
        }
        byte[] audio24k = this.audioBuffer.toByteArray();
        this.audioBuffer = new ByteArrayOutputStream();
        if (!audioReceived) {
            // 本轮没有音频（模型只回了文本，且文本随后被丢弃）：切到 B1 重播后端句子。
            this.audioReceived = false;
            if (this.speakingTurnActive) {
                degradeToB1("response completed without audio");
            }
            return;
        }
        this.audioReceived = false;
        try {
            byte[] audio16k = PcmUtils.resample24kTo16k(audio24k);
            List<byte[]> chunks = PcmUtils.chunk(audio16k, PcmUtils.CHUNK_BYTES);
            listener.onTtsBegin(turnId, chunks.size());
            int seq = 0;
            for (byte[] chunk : chunks) {
                if (cancelledTurns.contains(turnId) || endedTurns.contains(turnId)) {
                    return;
                }
                listener.onTtsChunk(turnId, seq++, chunk);
            }
            emitEnd(turnId, false);
        } catch (Exception ex) {
            log.error("Failed to process realtime audio. turnId={}", turnId, ex);
            notifyError(new SpeechError(SpeechError.SPEECH_SYNTHESIS_FAILED,
                    "Failed to process realtime audio: " + ex.getMessage(), false, true));
            emitEnd(turnId, false);
        }
    }

    private synchronized void emitEnd(String turnId, boolean cancelled) {
        if (endedTurns.add(turnId)) {
            this.speakingTurnActive = false;
            SpeechChannelListener current = this.listener;
            if (current != null) {
                current.onTtsEnd(turnId, cancelled);
            }
        }
    }

    private void notifySpeechStarted() {
        SpeechChannelListener current = this.listener;
        if (current != null) {
            current.onSpeechStarted();
        }
    }

    private void notifyError(SpeechError error) {
        SpeechChannelListener current = this.listener;
        if (current != null) {
            current.onError(error);
        }
    }

    @Override
    public void close() {
        this.closed = true;
        closeQuietly();
        SpeechChannel fallback = this.fallbackChannel;
        this.fallbackChannel = null;
        if (fallback != null) {
            try {
                fallback.close();
            } catch (Exception ignored) {
                // best-effort cleanup
            }
        }
    }

    private void closeQuietly() {
        open = false;
        try {
            client.close();
        } catch (Exception ignored) {
            // best-effort cleanup
        }
    }

    /**
     * B2 连接中断时在同一会话内切换到 B1，并重播当前尚未结束的句子。
     *
     * <p>降级成功后不向上抛错，避免编排器误判回合结束；降级失败才上报 fatal
     * {@code SPEECH_CHANNEL_UNAVAILABLE}。</p>
     *
     * @param cause 触发原因，仅用于日志
     */
    private void degradeToB1(String cause) {
        synchronized (this) {
            if (degraded || closed) {
                return;
            }
            degraded = true;
            open = false;
        }
        log.warn("B2 realtime degraded to B1. reason={}", cause);
        closeQuietly();
        PipelineSpeechChannel pipeline = new PipelineSpeechChannel(sdkFactory, silenceMs, ttsExecutor);
        try {
            pipeline.open(listener);
        } catch (RuntimeException ex) {
            log.error("B2 to B1 fallback failed", ex);
            notifyError(new SpeechError(SpeechError.SPEECH_CHANNEL_UNAVAILABLE,
                    "Speech channel unavailable after B2 fallback: " + ex.getMessage(), true, false));
            return;
        }
        boolean replay = false;
        synchronized (this) {
            this.fallbackChannel = pipeline;
            if (speakingTurnActive && lastSpokenTurnId != null && lastSpokenText != null
                    && !cancelledTurns.contains(lastSpokenTurnId) && !endedTurns.contains(lastSpokenTurnId)) {
                replay = true;
            }
        }
        SpeechChannelListener current = this.listener;
        if (current != null) {
            // 先通知编排器发送 SPEECH_MODE{mode:B1, reason:fallback}，再重播当前句。
            current.onModeChanged(SpeechMode.B1, REASON_FALLBACK);
        }
        if (replay) {
            // 保持同一 turnId：B1 重播后端已确定句子，编排器按新 TTS_BEGIN/CHUNK/END 收尾。
            pipeline.speak(lastSpokenTurnId, lastSpokenText);
        }
        log.info("B2 fell back to B1. sessionId={}, replayTurnId={}",
                context == null ? null : context.sessionId(), replay ? lastSpokenTurnId : null);
    }

    /**
     * Listener 把 JDK WebSocket 文本帧聚合为 JSON 事件并分派。
     */
    private final class Listener implements WebSocket.Listener {

        private final StringBuilder textBuffer = new StringBuilder();

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            textBuffer.append(data);
            if (last) {
                String payload = textBuffer.toString();
                textBuffer.setLength(0);
                dispatch(payload);
            }
            webSocket.request(1);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            open = false;
            if (!closed) {
                degradeToB1("websocket closed: " + reason);
            }
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            open = false;
            if (!closed) {
                degradeToB1("websocket error: " + error.getMessage());
            }
        }

        @SuppressWarnings("unchecked")
        private void dispatch(String payload) {
            if (payload == null || payload.isBlank()) {
                return;
            }
            try {
                Map<String, Object> event = jsonCodec.fromJson(payload, Map.class);
                handleEvent(event);
            } catch (Exception ex) {
                log.warn("Invalid realtime event; degrading to B1. message={}", ex.getMessage());
                degradeToB1("invalid realtime event");
            }
        }
    }
}
