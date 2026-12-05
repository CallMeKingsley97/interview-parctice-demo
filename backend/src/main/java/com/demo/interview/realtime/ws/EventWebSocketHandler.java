package com.demo.interview.realtime.ws;

import com.demo.interview.common.json.JsonCodec;
import com.demo.interview.conversation.ConversationOrchestrator;
import com.demo.interview.session.service.SessionPresence;
import com.demo.interview.realtime.event.EventPayloads;
import com.demo.interview.realtime.event.ServerEvent;
import com.demo.interview.realtime.event.SessionEventHub;
import com.demo.interview.realtime.session.SessionRuntime;
import com.demo.interview.realtime.session.SessionRuntimeRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/**
 * EventWebSocketHandler 事件连接：CLIENT_READY、PING→PONG、BARGE_IN、PLAYBACK_DONE 与未知帧忽略。
 */
@Component
public class EventWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(EventWebSocketHandler.class);

    private static final int MAX_TEXT_MESSAGE_BYTES = 64 * 1024;
    private static final String TYPE_CLIENT_READY = "CLIENT_READY";
    private static final String TYPE_PING = "PING";
    private static final String TYPE_BARGE_IN = "BARGE_IN";
    private static final String TYPE_PLAYBACK_DONE = "PLAYBACK_DONE";

    private final SessionEventHub eventHub;
    private final SessionRuntimeRegistry runtimeRegistry;
    private final ConversationOrchestrator orchestrator;
    private final JsonCodec jsonCodec;
    private final SessionPresence presence;

    public EventWebSocketHandler(SessionEventHub eventHub,
                                 SessionRuntimeRegistry runtimeRegistry,
                                 ConversationOrchestrator orchestrator,
                                 JsonCodec jsonCodec,
                                 SessionPresence presence) {
        this.eventHub = eventHub;
        this.runtimeRegistry = runtimeRegistry;
        this.orchestrator = orchestrator;
        this.jsonCodec = jsonCodec;
        this.presence = presence;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        String sessionId = sessionId(session);
        if (sessionId == null) {
            session.close(CloseStatus.BAD_DATA);
            return;
        }
        eventHub.register(sessionId, SessionEventHub.CHANNEL_EVENTS, session);
        SessionRuntime runtime = runtimeRegistry.getOrCreate(sessionId);
        runtime.setEventConnected(true);
        try {
            orchestrator.onEventConnected(sessionId);
        } catch (RuntimeException ex) {
            log.error("Failed to initialize event connection. sessionId={}", sessionId, ex);
        }
        presence.eventConnected(sessionId);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        String sessionId = sessionId(session);
        if (sessionId == null) {
            return;
        }
        eventHub.touch(sessionId, SessionEventHub.CHANNEL_EVENTS);
        if (message.getPayloadLength() > MAX_TEXT_MESSAGE_BYTES) {
            log.warn("Event text frame exceeds limit. sessionId={}, bytes={}", sessionId, message.getPayloadLength());
            eventHub.publish(sessionId, ServerEvent.of(ServerEvent.TYPE_ERROR, sessionId, null, null,
                    new EventPayloads.Error("INVALID_ARGUMENT", "Text frame too large", true, false)));
            closeQuietly(session, CloseStatus.POLICY_VIOLATION);
            return;
        }
        EventPayloads.ClientFrame frame;
        try {
            frame = jsonCodec.fromJson(message.getPayload(), EventPayloads.ClientFrame.class);
        } catch (RuntimeException ex) {
            log.debug("Ignoring malformed client frame. sessionId={}", sessionId, ex);
            return;
        }
        if (frame == null || frame.type() == null) {
            return;
        }
        switch (frame.type()) {
            case TYPE_CLIENT_READY -> orchestrator.onClientReady(sessionId);
            case TYPE_PING -> {
                presence.ping(sessionId);
                eventHub.publishPong(sessionId, frame.clientSeq() == null ? 0L : frame.clientSeq());
            }
            case TYPE_BARGE_IN -> orchestrator.onBargeIn(sessionId,
                    frame.payload() == null ? null : frame.payload().turnId());
            case TYPE_PLAYBACK_DONE -> orchestrator.onPlaybackDone(sessionId,
                    frame.payload() == null ? null : frame.payload().turnId());
            default -> log.debug("Ignoring unknown client frame. sessionId={}, type={}", sessionId, frame.type());
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String sessionId = sessionId(session);
        if (sessionId == null) {
            return;
        }
        eventHub.unregister(sessionId, SessionEventHub.CHANNEL_EVENTS, session);
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime != null) {
            runtime.setEventConnected(false);
        }
        orchestrator.onEventDisconnected(sessionId);
        presence.eventDisconnected(sessionId);
        log.debug("Event connection closed. sessionId={}, status={}", sessionId, status);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        String sessionId = sessionId(session);
        log.warn("Event connection transport error. sessionId={}", sessionId, exception);
        if (sessionId != null) {
            eventHub.unregister(sessionId, SessionEventHub.CHANNEL_EVENTS, session);
        }
    }

    private static String sessionId(WebSocketSession session) {
        Object value = session.getAttributes().get(TicketHandshakeInterceptor.ATTR_SESSION_ID);
        return value == null ? null : value.toString();
    }

    private static void closeQuietly(WebSocketSession session, CloseStatus status) {
        try {
            session.close(status);
        } catch (Exception ignored) {
            // best-effort close
        }
    }
}
