package com.demo.interview.realtime.ws;

import com.demo.interview.common.json.JsonCodec;
import com.demo.interview.conversation.ConversationOrchestrator;
import com.demo.interview.realtime.audio.AudioFrameLimiter;
import com.demo.interview.realtime.event.EventPayloads;
import com.demo.interview.realtime.event.SessionEventHub;
import com.demo.interview.realtime.session.SessionRuntime;
import com.demo.interview.realtime.session.SessionRuntimeRegistry;
import com.demo.interview.speech.audio.PcmUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;

/**
 * AudioWebSocketHandler 音频连接：上行 1280 字节 PCM16/16k/mono、令牌桶限流与文本控制帧。
 */
@Component
public class AudioWebSocketHandler extends AbstractWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(AudioWebSocketHandler.class);

    private static final String TYPE_PING = "PING";
    private static final String TYPE_CLIENT_READY = "CLIENT_READY";

    private final SessionEventHub eventHub;
    private final SessionRuntimeRegistry runtimeRegistry;
    private final ConversationOrchestrator orchestrator;
    private final AudioFrameLimiter audioFrameLimiter;
    private final JsonCodec jsonCodec;

    public AudioWebSocketHandler(SessionEventHub eventHub,
                                 SessionRuntimeRegistry runtimeRegistry,
                                 ConversationOrchestrator orchestrator,
                                 AudioFrameLimiter audioFrameLimiter,
                                 JsonCodec jsonCodec) {
        this.eventHub = eventHub;
        this.runtimeRegistry = runtimeRegistry;
        this.orchestrator = orchestrator;
        this.audioFrameLimiter = audioFrameLimiter;
        this.jsonCodec = jsonCodec;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        String sessionId = sessionId(session);
        if (sessionId == null) {
            session.close(CloseStatus.BAD_DATA);
            return;
        }
        eventHub.register(sessionId, SessionEventHub.CHANNEL_AUDIO, session);
        SessionRuntime runtime = runtimeRegistry.getOrCreate(sessionId);
        runtime.setAudioConnected(true);
        try {
            orchestrator.onAudioConnected(sessionId);
        } catch (RuntimeException ex) {
            log.error("Failed to initialize audio connection. sessionId={}", sessionId, ex);
        }
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
        String sessionId = sessionId(session);
        if (sessionId == null) {
            return;
        }
        eventHub.touch(sessionId, SessionEventHub.CHANNEL_AUDIO);
        byte[] pcm = new byte[message.getPayload().remaining()];
        message.getPayload().get(pcm);
        if (!PcmUtils.isValidFrame(pcm)) {
            audioFrameLimiter.recordInvalid(sessionId);
            log.debug("Dropping non-1280-byte audio frame. sessionId={}, bytes={}", sessionId, pcm.length);
            return;
        }
        if (!audioFrameLimiter.tryAcquire(sessionId)) {
            log.debug("Audio frame rate-limited. sessionId={}", sessionId);
            return;
        }
        orchestrator.onAudioFrame(sessionId, pcm);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        String sessionId = sessionId(session);
        if (sessionId == null) {
            return;
        }
        eventHub.touch(sessionId, SessionEventHub.CHANNEL_AUDIO);
        EventPayloads.ClientFrame frame;
        try {
            frame = jsonCodec.fromJson(message.getPayload(), EventPayloads.ClientFrame.class);
        } catch (RuntimeException ex) {
            log.debug("Ignoring malformed audio control frame. sessionId={}", sessionId, ex);
            return;
        }
        if (frame == null || frame.type() == null) {
            return;
        }
        switch (frame.type()) {
            case TYPE_PING -> eventHub.publishPong(sessionId,
                    frame.clientSeq() == null ? 0L : frame.clientSeq());
            case TYPE_CLIENT_READY -> orchestrator.onClientReady(sessionId);
            default -> log.debug("Ignoring unknown audio control frame. sessionId={}, type={}",
                    sessionId, frame.type());
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String sessionId = sessionId(session);
        if (sessionId == null) {
            return;
        }
        eventHub.unregister(sessionId, SessionEventHub.CHANNEL_AUDIO, session);
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime != null) {
            runtime.setAudioConnected(false);
        }
        orchestrator.onAudioDisconnected(sessionId);
        log.debug("Audio connection closed. sessionId={}, status={}", sessionId, status);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        String sessionId = sessionId(session);
        log.warn("Audio connection transport error. sessionId={}", sessionId, exception);
        if (sessionId != null) {
            eventHub.unregister(sessionId, SessionEventHub.CHANNEL_AUDIO, session);
        }
    }

    private static String sessionId(WebSocketSession session) {
        Object value = session.getAttributes().get(TicketHandshakeInterceptor.ATTR_SESSION_ID);
        return value == null ? null : value.toString();
    }
}
