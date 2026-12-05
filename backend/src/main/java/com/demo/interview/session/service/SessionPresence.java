package com.demo.interview.session.service;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.type.PlanStatus;
import com.demo.interview.common.type.SessionStatus;
import com.demo.interview.realtime.event.SessionEventHub;
import com.demo.interview.session.domain.SessionEntity;
import com.demo.interview.session.repository.SessionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

/**
 * SessionPresence 记录一场会话还有没有人，并在宽限结束后交给 {@link SessionAbortService}。
 *
 * <p>检查页出题期间的查询、事件通道连上和 {@code PING} 都算还在。音频帧不算。
 * 计划还在生成时，断开后的宽限是数秒；计划已经就绪或面试进行中时，宽限与事件通道空闲相同。</p>
 */
@Component
public class SessionPresence {

    private static final Logger log = LoggerFactory.getLogger(SessionPresence.class);

    private final SessionMapper sessionMapper;
    private final SessionEventHub eventHub;
    private final SessionAbortService abortService;
    private final TaskScheduler scheduler;
    private final long createdAbsentMs;
    private final long eventIdleMs;
    private final ConcurrentHashMap<String, Long> lastSeenMs = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ScheduledFuture<?>> timers = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Object> locks = new ConcurrentHashMap<>();

    public SessionPresence(SessionMapper sessionMapper,
                           SessionEventHub eventHub,
                           SessionAbortService abortService,
                           @Qualifier("interviewTaskScheduler") TaskScheduler scheduler,
                           InterviewProperties properties) {
        this.sessionMapper = sessionMapper;
        this.eventHub = eventHub;
        this.abortService = abortService;
        this.scheduler = scheduler;
        this.createdAbsentMs = Math.max(0, properties.session().createdAbsentMs());
        this.eventIdleMs = Math.max(0, properties.ws().eventIdleMs());
    }

    /**
     * 会话刚创建，计划仍在生成。宽限内没有查询也没有事件连接就收场。
     *
     * @param sessionId 会话 ID
     */
    public void armCreated(String sessionId) {
        seen(sessionId);
        schedule(sessionId, createdAbsentMs);
    }

    /**
     * 检查页查询了一场还没开始的会话。
     *
     * @param sessionId 会话 ID
     */
    public void seenCreated(String sessionId) {
        synchronized (lock(sessionId)) {
            seen(sessionId);
            cancelTimer(sessionId);
        }
    }

    /**
     * 事件通道连上。进行中的面试从这一刻重算心跳宽限。
     *
     * @param sessionId 会话 ID
     */
    public void eventConnected(String sessionId) {
        seen(sessionId);
        SessionEntity session = sessionMapper.findById(sessionId);
        if (session != null && SessionStatus.IN_PROGRESS.name().equals(session.getSessionStatus())) {
            schedule(sessionId, eventIdleMs);
            return;
        }
        synchronized (lock(sessionId)) {
            cancelTimer(sessionId);
        }
    }

    /**
     * 事件通道上的 {@code PING}。
     *
     * @param sessionId 会话 ID
     */
    public void ping(String sessionId) {
        seen(sessionId);
        SessionEntity session = sessionMapper.findById(sessionId);
        if (session != null && SessionStatus.IN_PROGRESS.name().equals(session.getSessionStatus())) {
            schedule(sessionId, eventIdleMs);
            return;
        }
        synchronized (lock(sessionId)) {
            cancelTimer(sessionId);
        }
    }

    /**
     * 面试已经开始，改用心跳宽限。
     *
     * @param sessionId 会话 ID
     */
    public void armInProgress(String sessionId) {
        seen(sessionId);
        schedule(sessionId, eventIdleMs);
    }

    /**
     * 事件通道断开。按当前状态排一次收场；查询或重连会取消它。
     *
     * @param sessionId 会话 ID
     */
    public void eventDisconnected(String sessionId) {
        SessionEntity session = sessionMapper.findById(sessionId);
        long grace = graceMs(session);
        if (grace < 0) {
            return;
        }
        if (SessionStatus.IN_PROGRESS.name().equals(session.getSessionStatus())) {
            long elapsed = elapsedMs(sessionId);
            schedule(sessionId, Math.max(0, grace - elapsed));
            return;
        }
        schedule(sessionId, grace);
    }

    /**
     * 正常结束或已经收场，不再计时。
     *
     * @param sessionId 会话 ID
     */
    public void cancel(String sessionId) {
        synchronized (lock(sessionId)) {
            lastSeenMs.remove(sessionId);
            cancelTimer(sessionId);
        }
    }

    private void fire(String sessionId) {
        boolean abort = false;
        synchronized (lock(sessionId)) {
            timers.remove(sessionId);
            SessionEntity session = sessionMapper.findById(sessionId);
            if (session == null) {
                return;
            }
            String status = session.getSessionStatus();
            if (SessionStatus.CREATED.name().equals(status)) {
                if (eventHub.hasConnection(sessionId, SessionEventHub.CHANNEL_EVENTS)) {
                    return;
                }
                long grace = graceMs(session);
                long elapsed = elapsedMs(sessionId);
                if (elapsed < grace) {
                    schedule(sessionId, grace - elapsed);
                    return;
                }
                abort = true;
            } else if (SessionStatus.IN_PROGRESS.name().equals(status)) {
                long elapsed = elapsedMs(sessionId);
                if (elapsed < eventIdleMs) {
                    schedule(sessionId, eventIdleMs - elapsed);
                    return;
                }
                abort = true;
            }
        }
        if (!abort) {
            return;
        }
        boolean aborted = false;
        try {
            aborted = abortService.abort(sessionId);
        } catch (RuntimeException ex) {
            log.warn("Failed to abort absent session, sessionId={}", sessionId, ex);
        }
        if (aborted) {
            cancel(sessionId);
        }
    }

    private long graceMs(SessionEntity session) {
        if (session == null) {
            return -1;
        }
        String status = session.getSessionStatus();
        if (SessionStatus.IN_PROGRESS.name().equals(status)) {
            return eventIdleMs;
        }
        if (!SessionStatus.CREATED.name().equals(status)) {
            return -1;
        }
        if (PlanStatus.GENERATING.name().equals(session.getPlanStatus())) {
            return createdAbsentMs;
        }
        return eventIdleMs;
    }

    private void seen(String sessionId) {
        lastSeenMs.put(sessionId, System.currentTimeMillis());
    }

    private long elapsedMs(String sessionId) {
        Long seen = lastSeenMs.get(sessionId);
        if (seen == null) {
            return Long.MAX_VALUE;
        }
        return Math.max(0, System.currentTimeMillis() - seen);
    }

    private void schedule(String sessionId, long delayMs) {
        synchronized (lock(sessionId)) {
            cancelTimer(sessionId);
            long delay = Math.max(0, delayMs);
            ScheduledFuture<?> future = scheduler.schedule(
                    () -> fire(sessionId), Instant.now().plusMillis(delay));
            if (future != null) {
                timers.put(sessionId, future);
            }
        }
    }

    private void cancelTimer(String sessionId) {
        ScheduledFuture<?> future = timers.remove(sessionId);
        if (future != null) {
            future.cancel(false);
        }
    }

    private Object lock(String sessionId) {
        return locks.computeIfAbsent(sessionId, key -> new Object());
    }
}
