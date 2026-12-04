package com.demo.interview.realtime.event;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.json.JsonCodec;
import com.demo.interview.common.type.PlanStatus;
import com.demo.interview.common.type.ReportStatus;
import com.demo.interview.common.type.SpeechMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * SessionEventHub 事件与音频 WebSocket 连接、每连接序号与有界 outbox。
 *
 * <p>每条连接维护从 1 开始的 {@code serverSeq}、容量固定的 outbox 与单发送线程；
 * 事件连接在首个业务帧 SPEECH_MODE 之前暂存其他事件，保证帧顺序。
 * 发送使用 {@link ConcurrentWebSocketSessionDecorator}，限制发送时间与缓冲。</p>
 */
@Component
public class SessionEventHub {

    private static final Logger log = LoggerFactory.getLogger(SessionEventHub.class);

    /** 事件通道名。 */
    public static final String CHANNEL_EVENTS = "events";

    /** 音频通道名。 */
    public static final String CHANNEL_AUDIO = "audio";

    private static final int SEND_TIME_LIMIT_MS = 10_000;
    private static final int SEND_BUFFER_LIMIT_BYTES = 512 * 1024;
    private static final int MAX_HELD_EVENTS = 256;
    private static final int MAX_PENDING_EVENTS = 128;

    private final JsonCodec jsonCodec;
    private final int eventOutboxCapacity;
    private final int audioOutboxCapacity;

    private final ConcurrentHashMap<String, Connection> connections = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, PendingEvents> pendingEvents = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, PendingAudio> pendingAudio = new ConcurrentHashMap<>();

    public SessionEventHub(JsonCodec jsonCodec, InterviewProperties properties) {
        this.jsonCodec = jsonCodec;
        this.eventOutboxCapacity = Math.max(1, properties.ws().eventOutbox());
        this.audioOutboxCapacity = Math.max(1, properties.ws().audioOutbox());
    }

    /**
     * 注册连接；同会话同通道的旧连接被关闭替换。
     *
     * @param sessionId 会话 ID
     * @param channel   通道名 events / audio
     * @param session   原始 WebSocket 会话
     */
    public void register(String sessionId, String channel, WebSocketSession session) {
        boolean eventChannel = CHANNEL_EVENTS.equals(channel);
        Connection connection = new Connection(sessionId, channel, session,
                new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS, SEND_BUFFER_LIMIT_BYTES),
                eventChannel ? eventOutboxCapacity : audioOutboxCapacity,
                eventChannel);
        if (eventChannel) {
            PendingEvents pending = pendingEvents.remove(sessionId);
            if (pending != null) {
                connection.preload(pending.drain());
            }
        } else {
            PendingAudio pending = pendingAudio.remove(sessionId);
            if (pending != null) {
                connection.preloadAudio(pending.drain());
            }
        }
        Connection previous = connections.put(key(sessionId, channel), connection);
        if (previous != null && previous != connection) {
            previous.close("replaced by new connection");
        }
        connection.start();
    }

    /**
     * 注销连接；只移除与给定 session 实例匹配的连接。
     *
     * @param sessionId 会话 ID
     * @param channel   通道名
     * @param session   原始 WebSocket 会话
     */
    public void unregister(String sessionId, String channel, WebSocketSession session) {
        String key = key(sessionId, channel);
        Connection connection = connections.get(key);
        if (connection != null && connection.matches(session) && connections.remove(key, connection)) {
            connection.close("client disconnected");
        }
    }

    /**
     * 发布事件帧到事件连接；连接未建立时进入每会话有界待发队列。
     *
     * @param sessionId 会话 ID
     * @param event     事件
     */
    public void publish(String sessionId, ServerEvent event) {
        if (event == null) {
            return;
        }
        Connection connection = connections.get(key(sessionId, CHANNEL_EVENTS));
        if (connection != null) {
            connection.enqueue(event);
            return;
        }
        pendingEvents.computeIfAbsent(sessionId, key -> new PendingEvents())
                .add(event, MAX_PENDING_EVENTS);
    }

    /**
     * 发布 SPEECH_MODE 帧；事件连接的首个业务帧。
     *
     * @param sessionId     会话 ID
     * @param mode          生效模式
     * @param reason        模式原因
     * @param requestedMode 请求模式
     */
    public void publishSpeechMode(String sessionId, SpeechMode mode, String reason, SpeechMode requestedMode) {
        publish(sessionId, ServerEvent.of(ServerEvent.TYPE_SPEECH_MODE, sessionId, null, null,
                new EventPayloads.SpeechMode(mode.name(), reason, requestedMode.name())));
    }

    /**
     * 发布 PLAN_STATUS 帧。
     *
     * @param sessionId 会话 ID
     * @param status    计划状态
     * @param message   说明
     */
    public void publishPlanStatus(String sessionId, PlanStatus status, String message) {
        publish(sessionId, ServerEvent.of(ServerEvent.TYPE_PLAN_STATUS, sessionId, null, null,
                new EventPayloads.PlanStatus(status.name(), message)));
    }

    /**
     * 发布 REPORT_STATUS 帧。
     *
     * @param sessionId 会话 ID
     * @param status    报告状态
     */
    public void publishReportStatus(String sessionId, ReportStatus status) {
        publish(sessionId, ServerEvent.of(ServerEvent.TYPE_REPORT_STATUS, sessionId, null, null,
                new EventPayloads.ReportStatus(status.name())));
    }

    /**
     * 发布 PONG 帧。
     *
     * @param sessionId 会话 ID
     * @param clientSeq 客户端序号
     */
    public void publishPong(String sessionId, long clientSeq) {
        publish(sessionId, ServerEvent.of(ServerEvent.TYPE_PONG, sessionId, null, null,
                new EventPayloads.Pong(clientSeq, Instant.now().toString())));
    }

    /**
     * 向音频连接发布一块 TTS 音频；连接未建立时进入有界待发队列。
     *
     * @param sessionId 会话 ID
     * @param turnId    轮次
     * @param seq       块序号
     * @param pcm16     16kHz PCM16 mono 音频
     */
    public void publishAudioChunk(String sessionId, String turnId, int seq, byte[] pcm16) {
        String json = jsonCodec.toJson(EventPayloads.TtsChunk.of(turnId, seq, pcm16));
        Connection connection = connections.get(key(sessionId, CHANNEL_AUDIO));
        if (connection != null) {
            connection.enqueueJson(json);
            return;
        }
        pendingAudio.computeIfAbsent(sessionId, key -> new PendingAudio())
                .add(json, audioOutboxCapacity);
    }

    /**
     * 记录客户端活动，供空闲超时判断。
     *
     * @param sessionId 会话 ID
     * @param channel   通道名
     */
    public void touch(String sessionId, String channel) {
        Connection connection = connections.get(key(sessionId, channel));
        if (connection != null) {
            connection.touch();
        }
    }

    /**
     * 是否存在指定通道的活动连接。
     *
     * @param sessionId 会话 ID
     * @param channel   通道名
     * @return 存在返回 true
     */
    public boolean hasConnection(String sessionId, String channel) {
        Connection connection = connections.get(key(sessionId, channel));
        return connection != null && connection.isOpen();
    }

    /**
     * 关闭会话的两条连接并清理待发队列。
     *
     * @param sessionId 会话 ID
     */
    public void closeSession(String sessionId) {
        closeChannel(sessionId, CHANNEL_EVENTS, "session closed");
        closeChannel(sessionId, CHANNEL_AUDIO, "session closed");
        pendingEvents.remove(sessionId);
        pendingAudio.remove(sessionId);
    }

    /**
     * 清理指定会话的空闲连接。
     *
     * @param eventIdleMs 事件连接空闲阈值
     * @param audioIdleMs 音频连接空闲阈值
     * @return 被关闭连接所属会话
     */
    public Set<String> evictIdle(long eventIdleMs, long audioIdleMs) {
        long now = System.nanoTime();
        Set<String> affected = new HashSet<>();
        for (Map.Entry<String, Connection> entry : connections.entrySet()) {
            Connection connection = entry.getValue();
            long thresholdMs = CHANNEL_EVENTS.equals(connection.channel) ? eventIdleMs : audioIdleMs;
            long idleMs = (now - connection.lastClientActivityNanos()) / 1_000_000L;
            if (idleMs >= thresholdMs && connections.remove(entry.getKey(), connection)) {
                connection.close("idle timeout");
                affected.add(connection.sessionId);
            }
        }
        return affected;
    }

    /**
     * 无连接时清理会话待发队列。
     *
     * @param sessionId 会话 ID
     */
    public void cleanupDisconnected(String sessionId) {
        if (!hasConnection(sessionId, CHANNEL_EVENTS) && !hasConnection(sessionId, CHANNEL_AUDIO)) {
            pendingEvents.remove(sessionId);
            pendingAudio.remove(sessionId);
        }
    }

    /**
     * 当前活动连接数，供指标与测试使用。
     *
     * @return 连接数
     */
    public int connectionCount() {
        return connections.size();
    }

    private void closeChannel(String sessionId, String channel, String reason) {
        String key = key(sessionId, channel);
        Connection connection = connections.remove(key);
        if (connection != null) {
            connection.close(reason);
        }
    }

    private static String key(String sessionId, String channel) {
        return sessionId + '|' + channel;
    }

    /**
     * 单条连接：序号、outbox、发送线程与首个 SPEECH_MODE 之前的事件暂存。
     */
    private final class Connection {

        private final String sessionId;
        private final String channel;
        private final WebSocketSession rawSession;
        private final ConcurrentWebSocketSessionDecorator session;
        private final ArrayBlockingQueue<String> outbox;
        private final AtomicLong serverSeq = new AtomicLong(1);
        private final AtomicLong lastClientActivity = new AtomicLong(System.nanoTime());
        private final Object lock = new Object();
        private final boolean eventChannel;
        private final List<ServerEvent> held = new ArrayList<>();

        private boolean primed;
        private boolean closed;
        private Thread sender;

        private Connection(String sessionId, String channel, WebSocketSession rawSession,
                           ConcurrentWebSocketSessionDecorator session, int capacity, boolean eventChannel) {
            this.sessionId = sessionId;
            this.channel = channel;
            this.rawSession = rawSession;
            this.session = session;
            this.outbox = new ArrayBlockingQueue<>(capacity);
            this.eventChannel = eventChannel;
        }

        private void start() {
            sender = Thread.ofVirtual()
                    .name("ws-" + channel + "-" + sessionId)
                    .start(this::sendLoop);
        }

        private void preload(List<ServerEvent> events) {
            synchronized (lock) {
                held.addAll(events);
                trimHeld();
            }
        }

        private void preloadAudio(List<String> frames) {
            synchronized (lock) {
                for (String frame : frames) {
                    if (!outbox.offer(frame)) {
                        log.warn("Audio outbox full while replaying buffered frames. sessionId={}", sessionId);
                        break;
                    }
                }
            }
        }

        private void enqueue(ServerEvent event) {
            boolean overflow = false;
            synchronized (lock) {
                if (closed) {
                    return;
                }
                if (eventChannel && !primed) {
                    if (!ServerEvent.TYPE_SPEECH_MODE.equals(event.type())) {
                        held.add(event);
                        trimHeld();
                        return;
                    }
                    primed = true;
                    overflow = !offerLocked(event);
                    if (!overflow) {
                        for (ServerEvent pending : held) {
                            if (!offerLocked(pending)) {
                                overflow = true;
                                break;
                            }
                        }
                    }
                    held.clear();
                } else if (!offerLocked(event)) {
                    overflow = true;
                }
            }
            if (overflow) {
                failOverflow();
            }
        }

        private void enqueueJson(String json) {
            boolean overflow;
            synchronized (lock) {
                overflow = closed || !outbox.offer(json);
            }
            if (overflow) {
                failOverflow();
            }
        }

        private boolean offerLocked(ServerEvent event) {
            String json = jsonCodec.toJson(event.withServerSeq(serverSeq.getAndIncrement()));
            return outbox.offer(json);
        }

        private void trimHeld() {
            while (held.size() > MAX_HELD_EVENTS) {
                held.remove(0);
                log.warn("Dropping oldest held event before SPEECH_MODE. sessionId={}", sessionId);
            }
        }

        private void failOverflow() {
            log.error("WebSocket outbox overflow, closing connection. sessionId={}, channel={}",
                    sessionId, channel);
            if (eventChannel) {
                ServerEvent error = ServerEvent.of(ServerEvent.TYPE_ERROR, sessionId, null, null,
                                new EventPayloads.Error("INTERNAL_ERROR", "WebSocket outbox overflow", true, false))
                        .withServerSeq(serverSeq.getAndIncrement());
                try {
                    session.sendMessage(new TextMessage(jsonCodec.toJson(error)));
                } catch (Exception ex) {
                    log.debug("Failed to send overflow error frame. sessionId={}", sessionId, ex);
                }
            }
            close("outbox overflow");
        }

        private void sendLoop() {
            try {
                for (;;) {
                    if (closed && outbox.isEmpty()) {
                        return;
                    }
                    String frame = outbox.take();
                    session.sendMessage(new TextMessage(frame));
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } catch (Exception ex) {
                log.warn("WebSocket send failed, closing connection. sessionId={}, channel={}",
                        sessionId, channel, ex);
                close("send failure");
            }
        }

        private void touch() {
            lastClientActivity.set(System.nanoTime());
        }

        private long lastClientActivityNanos() {
            return lastClientActivity.get();
        }

        private boolean isOpen() {
            return !closed && session.isOpen();
        }

        private boolean matches(WebSocketSession candidate) {
            return candidate != null && Objects.equals(rawSession.getId(), candidate.getId());
        }

        private void close(String reason) {
            Thread current = Thread.currentThread();
            synchronized (lock) {
                if (closed) {
                    return;
                }
                closed = true;
                outbox.clear();
            }
            Thread senderThread = sender;
            if (senderThread != null && senderThread != current) {
                senderThread.interrupt();
            }
            try {
                session.close(CloseStatus.NORMAL);
            } catch (Exception ex) {
                log.debug("Failed to close WebSocket session. sessionId={}, channel={}", sessionId, channel, ex);
            }
            log.debug("WebSocket connection closed. sessionId={}, channel={}, reason={}", sessionId, channel, reason);
        }
    }

    private static final class PendingEvents {
        private final ArrayDeque<ServerEvent> queue = new ArrayDeque<>();

        private synchronized void add(ServerEvent event, int max) {
            if (queue.size() >= max) {
                queue.removeFirst();
                log.warn("Session event buffer full, dropping oldest event. size={}", max);
            }
            queue.addLast(event);
        }

        private synchronized List<ServerEvent> drain() {
            List<ServerEvent> drained = new ArrayList<>(queue);
            queue.clear();
            return drained;
        }
    }

    private static final class PendingAudio {
        private final ArrayDeque<String> queue = new ArrayDeque<>();

        private synchronized void add(String json, int max) {
            if (queue.size() >= max) {
                queue.removeFirst();
                log.warn("Session audio buffer full, dropping oldest chunk. size={}", max);
            }
            queue.addLast(json);
        }

        private synchronized List<String> drain() {
            List<String> drained = new ArrayList<>(queue);
            queue.clear();
            return drained;
        }
    }

    /**
     * 仅供测试/诊断：连接键快照。
     *
     * @return 键集合
     */
    Map<String, Boolean> connectionSnapshot() {
        Map<String, Boolean> snapshot = new HashMap<>();
        connections.forEach((key, value) -> snapshot.put(key, value.isOpen()));
        return snapshot;
    }
}
