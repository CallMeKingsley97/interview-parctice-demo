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
import java.time.Clock;
import java.util.ArrayList;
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
 * RealtimeSpeechChannel B2 通道：Realtime WebSocket 负责听写。
 * Azure 的朗读走 response.instructions；智谱的朗读走 glm-tts HTTP，并把原句写回会话。
 */
public class RealtimeSpeechChannel implements SpeechChannel {

    private static final Logger log = LoggerFactory.getLogger(RealtimeSpeechChannel.class);

    /** Azure Realtime 转写模型固定值，不属于对外配置项。 */
    private static final String TRANSCRIPTION_MODEL = "whisper-1";

    private static final int MAX_TURN_AUDIO_BYTES = 4 * 1024 * 1024;
    // 需 >= AzureRealtimeWebSocketClient.CONNECT_TIMEOUT：跨区域握手峰值可超 5s。
    private static final long CONNECT_TIMEOUT_SECONDS = 10;
    private static final String REASON_FALLBACK = "fallback";
    /** 智谱缓冲区收尾静音。面试判答仍用 answer.silenceMs，不共用这段。 */
    private static final int COMMIT_SILENCE_MS = 500;
    /** 归一化 RMS 低于此值视为静音。 */
    private static final double SILENCE_RMS = 0.02;
    /** 已经开过口之后，高于此值视为还在说。用来接上同一轮里不再上报的 speech_started。 */
    private static final double VOICE_RMS = 0.05;

    private final InterviewProperties properties;
    private final JsonCodec jsonCodec;
    private final AzureSpeechSdkFactory sdkFactory;
    private final long silenceMs;
    private final Executor ttsExecutor;
    private final AzureRealtimeWebSocketClient client;
    private final GlmTtsClient glmTts;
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
    /** 没有 Azure Speech 凭据时只报告一次 B2 错误，避免每个实时事件都刷一条。 */
    private volatile boolean azureFallbackSkipped;
    /** 智谱已成功写入会话的助手原句，按 speak 顺序。重连时原样再写，不重复追加。 */
    private final List<String> spokenContext = new ArrayList<>();
    private final Object contextLock = new Object();
    /** 正在重连时，这次 close 触发的 onClose 不再当作新的对端挂断。 */
    private volatile boolean reconnecting;
    /**
     * 智谱大约每 5 到 6 分钟主动关掉这条 Realtime。活过一拍心跳后再断，就再连。
     * 刚连上就断只再试一次，避免挂断和重连来回打转。
     */
    private static final long STABLE_CONNECTION_MS = 30_000L;
    private static final int MAX_RAPID_RECONNECTS = 1;
    /** 一场里按时长重连的上限。15 分钟大约 3 次，这里覆盖更长的一场。 */
    private static final int MAX_RECONNECTS = 8;
    private Clock clock = Clock.systemUTC();
    private long connectedAtMs;
    private int reconnects;
    private int rapidReconnects;
    private volatile boolean peerDropReported;
    private volatile WebSocket.Listener socketListener;
    /** speech_started 之后才允许提交；提交成功后要等下一次开口，或本地再次听到人声。 */
    private boolean commitArmed;
    /** 这场已经收到过开口。之后本地人声可以自己把提交重新打开。 */
    private boolean heardSpeech;
    private int silenceAccumulatedMs;

    public RealtimeSpeechChannel(InterviewProperties properties, JsonCodec jsonCodec,
                                 AzureSpeechSdkFactory sdkFactory, long silenceMs, Executor ttsExecutor) {
        this(properties, jsonCodec, sdkFactory, silenceMs, ttsExecutor,
                new AzureRealtimeWebSocketClient(properties, jsonCodec),
                new GlmTtsClient(properties, jsonCodec));
    }

    /**
     * 使用这一场选定的 Realtime 地址。本地和远端 B2 由此区分。
     */
    public RealtimeSpeechChannel(InterviewProperties properties, JsonCodec jsonCodec,
                                 AzureSpeechSdkFactory sdkFactory, long silenceMs, Executor ttsExecutor,
                                 InterviewProperties.Azure.Realtime selected) {
        this(properties, jsonCodec, sdkFactory, silenceMs, ttsExecutor,
                new AzureRealtimeWebSocketClient(properties, jsonCodec, selected),
                new GlmTtsClient(properties, jsonCodec, selected));
    }

    /**
     * 测试注入已经替换的 Realtime 客户端和 glm-tts。生产构造仍自己创建这两个依赖。
     */
    RealtimeSpeechChannel(InterviewProperties properties, JsonCodec jsonCodec,
                          AzureSpeechSdkFactory sdkFactory, long silenceMs, Executor ttsExecutor,
                          AzureRealtimeWebSocketClient client, GlmTtsClient glmTts) {
        this.properties = properties;
        this.jsonCodec = jsonCodec;
        this.sdkFactory = sdkFactory;
        this.silenceMs = silenceMs;
        this.ttsExecutor = ttsExecutor;
        this.client = client;
        this.glmTts = glmTts;
    }

    @Override
    public void open(SpeechChannelListener channelListener) {
        this.listener = channelListener;
        this.socketListener = new Listener();
        try {
            connectSocket();
            sendSessionUpdate();
            this.open = true;
            this.connectedAtMs = clock.millis();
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
                "input_audio_transcription", Map.of("enabled", true),
                "turn_detection", Map.of(
                        "type", "server_vad",
                        "create_response", false,
                        // 念稿走本地 glm-tts，服务端没有正在播放的 response。
                        // 开着 interrupt 时，开口会去取消一个不存在的任务，回 "no running task found" 并被当成断线。
                        "interrupt_response", false,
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
            return;
        }
        if (client.usesGlm()) {
            noteCandidateAudio(pcm16);
        }
    }

    /**
     * 智谱 server VAD 只报开口、不提交缓冲区。开口之后连续静音约 500 毫秒，提交一次。
     * 同一轮里继续说不会再来 speech_started，本地听到人声就重新允许提交，避免半句就被交卷。
     *
     * @param pcm16 刚上传的 16kHz 帧
     */
    private void noteCandidateAudio(byte[] pcm16) {
        boolean commit = false;
        boolean continued = false;
        synchronized (this) {
            double level = rms(pcm16);
            if (!commitArmed) {
                if (heardSpeech && level >= VOICE_RMS) {
                    commitArmed = true;
                    silenceAccumulatedMs = 0;
                    continued = true;
                }
            } else if (level >= SILENCE_RMS) {
                silenceAccumulatedMs = 0;
            } else {
                silenceAccumulatedMs += PcmUtils.FRAME_DURATION_MS;
                if (silenceAccumulatedMs >= COMMIT_SILENCE_MS) {
                    commitArmed = false;
                    silenceAccumulatedMs = 0;
                    commit = true;
                }
            }
        }
        if (continued) {
            notifyUserContinued();
        }
        if (!commit) {
            return;
        }
        try {
            client.send(Map.of("type", RealtimeProtocol.INPUT_AUDIO_BUFFER_COMMIT));
            log.info("GLM user audio committed after silence. sessionId={}", sessionId());
            notifySpeechPaused();
        } catch (RuntimeException ex) {
            log.warn("GLM audio commit failed. sessionId={}", sessionId(), ex);
            synchronized (this) {
                commitArmed = true;
                silenceAccumulatedMs = COMMIT_SILENCE_MS - PcmUtils.FRAME_DURATION_MS;
            }
            notifySpeechPaused();
        }
    }

    /**
     * 丢掉缓冲区里还没提交的音频。失败只记日志，下一次开口仍可再试。
     */
    private void clearInputBuffer() {
        try {
            client.send(Map.of("type", RealtimeProtocol.INPUT_AUDIO_BUFFER_CLEAR));
            log.info("GLM input audio buffer cleared. sessionId={}", sessionId());
        } catch (RuntimeException ex) {
            log.warn("GLM input audio clear failed. sessionId={}", sessionId(), ex);
        }
    }

    private static double rms(byte[] pcm16) {
        long sum = 0;
        int samples = pcm16.length / 2;
        for (int i = 0; i < samples; i++) {
            int lo = pcm16[i * 2] & 0xFF;
            int hi = pcm16[i * 2 + 1];
            int value = (short) (lo | (hi << 8));
            sum += (long) value * value;
        }
        if (samples == 0) {
            return 0;
        }
        return Math.sqrt(sum / (double) samples) / 32768.0;
    }

    @Override
    public void speak(String turnId, String text) {
        SpeechChannel fallback = this.fallbackChannel;
        if (fallback != null) {
            fallback.speak(turnId, text);
            return;
        }
        if (text == null || text.isBlank()) {
            return;
        }
        if (client.usesGlm()) {
            // 出声走 glm-tts。原句另写入 Realtime 会话，不发 response.create。
            beginSpokenTurn(turnId, text);
            if (!cancelledTurns.contains(turnId)) {
                writeAssistantText(text);
            }
            try {
                ttsExecutor.execute(() -> speakWithGlmTts(turnId, text));
            } catch (RuntimeException ex) {
                log.warn("GLM TTS task rejected. turnId={}", turnId, ex);
                reportGlmFailure("GLM TTS task rejected: " + ex.getMessage());
            }
            return;
        }
        if (!open) {
            return;
        }
        beginSpokenTurn(turnId, text);
        try {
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
        } catch (SpeechChannelException ex) {
            log.warn("Failed to send realtime speak commands; degrading. turnId={}", turnId, ex);
            degradeToB1("failed to speak: " + ex.getMessage());
        }
    }

    private void beginSpokenTurn(String turnId, String text) {
        // speak 标志一轮新的 TTS 生命周期；同一 turnId 复播时重置缓冲与结束标记。
        this.currentTurnId = turnId;
        this.lastSpokenTurnId = turnId;
        this.lastSpokenText = text;
        this.audioBuffer = new ByteArrayOutputStream();
        this.audioReceived = false;
        this.speakingTurnActive = true;
        this.endedTurns.remove(turnId);
    }

    /**
     * 把定稿写入智谱会话。连接没开或发送失败只记日志，朗读继续，不降级。
     *
     * @param text 后端定稿原句
     */
    private void writeAssistantText(String text) {
        synchronized (contextLock) {
            if (!client.isOpen()) {
                log.warn("GLM assistant text not written because realtime is closed.");
                return;
            }
            try {
                client.send(assistantItem(text));
                spokenContext.add(text);
            } catch (RuntimeException ex) {
                log.warn("GLM assistant text was not written.", ex);
            }
        }
    }

    /**
     * 智谱 conversation.item.create。内容类型是 text，不跟随 response.create。
     *
     * @param text 助手原文
     * @return 客户端事件
     */
    static Map<String, Object> assistantItem(String text) {
        return Map.of(
                "type", RealtimeProtocol.CONVERSATION_ITEM_CREATE,
                "item", Map.of(
                        "object", "realtime.item",
                        "type", "message",
                        "role", "assistant",
                        "status", "completed",
                        "content", List.of(Map.of("type", "text", "text", text))));
    }

    private void connectSocket() throws Exception {
        client.connect(socketListener).get(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    private void speakWithGlmTts(String turnId, String text) {
        try {
            if (cancelledTurns.contains(turnId) || endedTurns.contains(turnId)) {
                emitEnd(turnId, true);
                return;
            }
            byte[] pcm24 = glmTts.synthesize(text);
            if (cancelledTurns.contains(turnId) || endedTurns.contains(turnId)) {
                emitEnd(turnId, true);
                return;
            }
            byte[] pcm16 = PcmUtils.resample24kTo16k(pcm24);
            List<byte[]> chunks = PcmUtils.chunk(pcm16, PcmUtils.CHUNK_BYTES);
            SpeechChannelListener current = this.listener;
            if (current == null) {
                return;
            }
            current.onTtsBegin(turnId, chunks.size());
            int seq = 0;
            for (byte[] chunk : chunks) {
                if (cancelledTurns.contains(turnId) || endedTurns.contains(turnId)) {
                    emitEnd(turnId, true);
                    return;
                }
                current.onTtsChunk(turnId, seq++, chunk);
            }
            emitEnd(turnId, false);
        } catch (RuntimeException ex) {
            log.warn("GLM TTS failed. turnId={}", turnId, ex);
            reportGlmFailure("GLM speech synthesis failed: " + ex.getMessage());
        }
    }

    /**
     * 没有 Azure Speech 可降级时，把合成失败交给编排器继续后面的回合，不把会话打成 FAILED。
     */
    private void reportGlmFailure(String message) {
        this.speakingTurnActive = false;
        notifyError(new SpeechError(SpeechError.SPEECH_SYNTHESIS_FAILED, message, false, true));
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
            // GA 下无活跃 response 时发 response.cancel 会回 error 事件。
            // 智谱的 server VAD 自己托管打断；这里再发 cancel 会赶在音频提交之前，转写不会回来。
            if (!client.usesGlm() && client.isOpen() && responseActive) {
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
            case RealtimeProtocol.INPUT_AUDIO_BUFFER_SPEECH_STARTED -> onSpeechStarted();
            case RealtimeProtocol.INPUT_AUDIO_BUFFER_SPEECH_STOPPED -> {
                log.debug("User speech stopped. sessionId={}", sessionId());
                notifySpeechPaused();
            }
            case RealtimeProtocol.INPUT_AUDIO_BUFFER_COMMITTED ->
                    log.debug("User audio committed. sessionId={}", sessionId());
            case RealtimeProtocol.TRANSCRIPTION_COMPLETED -> {
                String transcript = RealtimeProtocol.transcript(event);
                if (transcript != null && !transcript.isBlank()) {
                    listener.onFinalTranscript(transcript, TranscriptSource.B2_REALTIME_MODEL);
                }
            }
            case RealtimeProtocol.TRANSCRIPTION_FAILED -> {
                log.warn("Input audio transcription failed. message={}", RealtimeProtocol.errorMessage(event));
                // 这一段没有字。清掉缓冲区，下一句从空缓冲重新开口，不把失败的音频再交一次。
                clearInputBuffer();
            }
            case RealtimeProtocol.RESPONSE_CREATED -> responseActive = true;
            case RealtimeProtocol.RESPONSE_AUDIO_DELTA, RealtimeProtocol.RESPONSE_AUDIO_DELTA_LEGACY -> {
                // 智谱这一轮的声音只来自 glm-tts，模型自己的音频不进入播放缓冲。
                if (!client.usesGlm()) {
                    appendAudio(RealtimeProtocol.delta(event));
                }
            }
            case RealtimeProtocol.RESPONSE_AUDIO_DONE, RealtimeProtocol.RESPONSE_AUDIO_DONE_LEGACY -> {
                // Azure 的音频在 response.done 时整段送出。智谱不使用这段音频。
            }
            case RealtimeProtocol.RESPONSE_DONE -> {
                responseActive = false;
                if (!client.usesGlm()) {
                    handleResponseDone(event);
                }
            }
            case RealtimeProtocol.CALL_HANGUP -> onPeerDrop(RealtimeProtocol.CALL_HANGUP);
            case RealtimeProtocol.ERROR -> {
                String message = RealtimeProtocol.errorMessage(event);
                if (message != null && (message.startsWith("Cancellation failed")
                        || message.contains("no running task found"))) {
                    // 没有正在播放的 response 时，开口或 cancel 都会回这类错误。连接仍然可用。
                    responseActive = false;
                    log.debug("Benign idle-response error ignored. message={}", message);
                    return;
                }
                // Do not surface the error to the orchestrator when B1 can take over silently:
                // a non-fatal error makes the orchestrator resume the pending post-speech action early.
                log.warn("Realtime error event. message={}", message);
                if (client.usesGlm()) {
                    onPeerDrop("realtime error event");
                } else {
                    degradeToB1("realtime error event");
                }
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

    private void onSpeechStarted() {
        if (client.usesGlm()) {
            // 只停本地 glm-tts。不向智谱发 response.cancel，否则这一轮音频不会被提交。
            cancelLocalPlayback(this.currentTurnId);
            synchronized (this) {
                heardSpeech = true;
                commitArmed = true;
                silenceAccumulatedMs = 0;
            }
        }
        notifySpeechStarted();
    }

    private void cancelLocalPlayback(String turnId) {
        if (turnId == null || endedTurns.contains(turnId) || !cancelledTurns.add(turnId)) {
            return;
        }
        emitEnd(turnId, true);
    }

    private String sessionId() {
        return context == null ? null : context.sessionId();
    }

    private void notifySpeechStarted() {
        SpeechChannelListener current = this.listener;
        if (current != null) {
            current.onSpeechStarted();
        }
    }

    private void notifySpeechPaused() {
        SpeechChannelListener current = this.listener;
        if (current != null) {
            current.onSpeechPaused();
        }
    }

    private void notifyUserContinued() {
        SpeechChannelListener current = this.listener;
        if (current != null) {
            current.onUserContinued();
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
        if (!sdkFactory.isConfigured()) {
            skipAzureFallback(cause);
            return;
        }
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
     * 本地没有 Azure Speech 凭据。关掉失效的 Realtime 连接，报告原来的 B2 原因。
     * 不调用 fail()，会话留在进行中；之后的念稿仍走 glm-tts。
     */
    private void skipAzureFallback(String cause) {
        boolean first;
        synchronized (this) {
            if (closed) {
                return;
            }
            first = !azureFallbackSkipped;
            azureFallbackSkipped = true;
            speakingTurnActive = false;
        }
        closeQuietly();
        if (!first) {
            return;
        }
        log.warn("B2 error stays on GLM TTS because Azure Speech is not configured. reason={}", cause);
        notifyError(new SpeechError(SpeechError.SPEECH_CHANNEL_UNAVAILABLE, cause, false, true));
    }

    /**
     * 对端挂断。智谱只重连这一条 Realtime，不读 Azure Speech，也不降到 B1。
     * 服务端会按连接时长主动关闭，所以稳住的连接可以反复重连。
     * Azure 主机仍降到 B1。正在播放的 glm-tts 不重来。
     *
     * @param cause 挂断原因
     */
    private void onPeerDrop(String cause) {
        boolean reconnect = false;
        boolean report = false;
        boolean degrade = false;
        synchronized (this) {
            if (closed || degraded || reconnecting) {
                return;
            }
            if (!client.usesGlm()) {
                degrade = true;
            } else if (reconnects >= MAX_RECONNECTS
                    || (rapidReconnects >= MAX_RAPID_RECONNECTS && !connectionStable())) {
                report = true;
            } else {
                if (connectionStable()) {
                    rapidReconnects = 0;
                } else {
                    rapidReconnects++;
                }
                reconnects++;
                reconnecting = true;
                reconnect = true;
                this.open = false;
            }
        }
        if (reconnect) {
            reconnectGlm(cause);
            return;
        }
        if (report) {
            reportPeerDropOnce(cause);
            return;
        }
        if (degrade) {
            degradeToB1(cause);
        }
    }

    private boolean connectionStable() {
        return clock.millis() - connectedAtMs >= STABLE_CONNECTION_MS;
    }

    /** 测试把当前连接标成已经活过一拍，用来覆盖服务端按时长掐断后的再次重连。 */
    void markConnectionStable() {
        this.connectedAtMs = clock.millis() - STABLE_CONNECTION_MS;
    }

    private void reconnectGlm(String cause) {
        log.warn("GLM realtime dropped; reconnecting. attempt={}, reason={}", reconnects, cause);
        synchronized (this) {
            commitArmed = false;
            silenceAccumulatedMs = 0;
        }
        closeQuietly();
        int restored = 0;
        try {
            connectSocket();
            sendGlmSessionUpdate();
            restored = rewriteSpokenContext();
            this.open = true;
            this.connectedAtMs = clock.millis();
            log.info("GLM realtime reconnected. sessionId={}, restoredItems={}, attempt={}",
                    context == null ? null : context.sessionId(), restored, reconnects);
        } catch (Exception ex) {
            this.open = false;
            log.warn("GLM realtime reconnect failed. reason={}", ex.getMessage());
            reportPeerDropOnce(cause);
        } finally {
            this.reconnecting = false;
        }
    }

    private int rewriteSpokenContext() {
        synchronized (contextLock) {
            for (String text : spokenContext) {
                client.send(assistantItem(text));
            }
            return spokenContext.size();
        }
    }

    /**
     * 重连失败，或刚连上就再次断开、以及重连次数用尽。只报一次非致命错误，不打开 Azure SDK。
     *
     * @param cause 挂断原因
     */
    private void reportPeerDropOnce(String cause) {
        boolean first;
        synchronized (this) {
            if (closed) {
                return;
            }
            first = !peerDropReported;
            peerDropReported = true;
            this.open = false;
        }
        if (!first) {
            return;
        }
        log.warn("GLM realtime stayed disconnected. reason={}", cause);
        notifyError(new SpeechError(SpeechError.SPEECH_CHANNEL_UNAVAILABLE, cause, false, true));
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
            if (!client.owns(webSocket)) {
                return CompletableFuture.completedFuture(null);
            }
            open = false;
            if (!closed && !reconnecting) {
                onPeerDrop("websocket closed: " + reason);
            }
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            if (!client.owns(webSocket)) {
                return;
            }
            open = false;
            if (!closed && !reconnecting) {
                onPeerDrop("websocket error: " + error.getMessage());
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
