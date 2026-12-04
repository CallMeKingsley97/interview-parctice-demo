package com.demo.interview.realtime.watchdog;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.security.TicketService;
import com.demo.interview.conversation.service.TranscriptSequencer;
import com.demo.interview.realtime.audio.AudioFrameLimiter;
import com.demo.interview.realtime.event.SessionEventHub;
import com.demo.interview.realtime.session.SessionExecutorRegistry;
import com.demo.interview.realtime.session.SessionRuntime;
import com.demo.interview.realtime.session.SessionRuntimeRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * ConnectionWatchdog 周期清理空闲连接、过期 ticket 与会话结束后残留的运行时状态。
 *
 * <p>事件连接空闲 90s、音频连接空闲 60s（默认值来自配置）；只做 O(连接数) 扫描，
 * 不持有全局业务锁。</p>
 */
@Component
public class ConnectionWatchdog {

    private static final Logger log = LoggerFactory.getLogger(ConnectionWatchdog.class);

    private final SessionEventHub eventHub;
    private final SessionRuntimeRegistry runtimeRegistry;
    private final SessionExecutorRegistry executorRegistry;
    private final AudioFrameLimiter audioFrameLimiter;
    private final TranscriptSequencer transcriptSequencer;
    private final TicketService ticketService;
    private final long eventIdleMs;
    private final long audioIdleMs;

    public ConnectionWatchdog(SessionEventHub eventHub,
                              SessionRuntimeRegistry runtimeRegistry,
                              SessionExecutorRegistry executorRegistry,
                              AudioFrameLimiter audioFrameLimiter,
                              TranscriptSequencer transcriptSequencer,
                              TicketService ticketService,
                              InterviewProperties properties) {
        this.eventHub = eventHub;
        this.runtimeRegistry = runtimeRegistry;
        this.executorRegistry = executorRegistry;
        this.audioFrameLimiter = audioFrameLimiter;
        this.transcriptSequencer = transcriptSequencer;
        this.ticketService = ticketService;
        this.eventIdleMs = properties.ws().eventIdleMs();
        this.audioIdleMs = properties.ws().audioIdleMs();
    }

    /**
     * 每 30 秒执行一次清理。
     */
    @Scheduled(fixedDelayString = "${interview.ws.watchdog-interval-ms:30000}",
            initialDelayString = "${interview.ws.watchdog-initial-delay-ms:30000}")
    public void sweep() {
        try {
            Set<String> affected = eventHub.evictIdle(eventIdleMs, audioIdleMs);
            for (String sessionId : affected) {
                eventHub.cleanupDisconnected(sessionId);
                cleanupRuntimeIfFinished(sessionId);
            }
            ticketService.purgeExpired();
        } catch (RuntimeException ex) {
            log.warn("Connection watchdog sweep failed", ex);
        }
    }

    private void cleanupRuntimeIfFinished(String sessionId) {
        if (eventHub.hasConnection(sessionId, SessionEventHub.CHANNEL_EVENTS)
                || eventHub.hasConnection(sessionId, SessionEventHub.CHANNEL_AUDIO)) {
            return;
        }
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime != null && (runtime.isClosingDone() || !runtime.isStarted())) {
            runtimeRegistry.remove(sessionId);
            executorRegistry.close(sessionId);
            transcriptSequencer.cleanup(sessionId);
            audioFrameLimiter.cleanup(sessionId);
            log.debug("Cleaned up finished session runtime. sessionId={}", sessionId);
        }
    }
}
