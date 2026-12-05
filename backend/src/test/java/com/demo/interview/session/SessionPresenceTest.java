package com.demo.interview.session;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.realtime.event.SessionEventHub;
import com.demo.interview.session.domain.SessionEntity;
import com.demo.interview.session.repository.SessionMapper;
import com.demo.interview.session.service.SessionAbortService;
import com.demo.interview.session.service.SessionPresence;
import com.demo.interview.support.TestProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.scheduling.TaskScheduler;

import java.time.Instant;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 查询和心跳会取消收场；宽限跑完且连接已断才交给中止。
 */
class SessionPresenceTest {

    private SessionMapper sessionMapper;
    private SessionEventHub eventHub;
    private SessionAbortService abortService;
    private TaskScheduler scheduler;
    private final AtomicReference<Runnable> pending = new AtomicReference<>();
    private ScheduledFuture<?> future;
    private SessionPresence presence;

    @BeforeEach
    void setUp() {
        sessionMapper = Mockito.mock(SessionMapper.class);
        eventHub = Mockito.mock(SessionEventHub.class);
        abortService = Mockito.mock(SessionAbortService.class);
        scheduler = Mockito.mock(TaskScheduler.class);
        future = Mockito.mock(ScheduledFuture.class);
        when(scheduler.schedule(any(Runnable.class), any(Instant.class))).thenAnswer(invocation -> {
            pending.set(invocation.getArgument(0));
            return future;
        });
        InterviewProperties properties = TestProperties.defaults();
        presence = new SessionPresence(sessionMapper, eventHub, abortService, scheduler, properties);
    }

    @Test
    void disconnectWhileGeneratingAbortsAfterTheGraceTaskRuns() {
        when(sessionMapper.findById("ses_1")).thenReturn(session("CREATED", "GENERATING"));

        presence.eventDisconnected("ses_1");
        pending.get().run();

        verify(abortService).abort("ses_1");
    }

    @Test
    void sessionReadCancelsThePendingAbort() {
        when(sessionMapper.findById("ses_1")).thenReturn(session("CREATED", "GENERATING"));
        presence.eventDisconnected("ses_1");

        presence.seenCreated("ses_1");

        verify(future).cancel(anyBoolean());
        verify(abortService, never()).abort(any());
    }

    @Test
    void readySessionDisconnectDoesNotAbortOnAnImmediateCheck() {
        when(sessionMapper.findById("ses_1")).thenReturn(session("CREATED", "READY"));
        presence.seenCreated("ses_1");

        presence.eventDisconnected("ses_1");
        pending.get().run();

        verify(abortService, never()).abort(any());
    }

    @Test
    void missedHeartbeatAbortsAnInterview() {
        when(sessionMapper.findById("ses_1")).thenReturn(session("IN_PROGRESS", "READY"));
        when(abortService.abort("ses_1")).thenReturn(true);

        presence.eventDisconnected("ses_1");
        pending.get().run();

        verify(abortService).abort("ses_1");
    }

    private static SessionEntity session(String sessionStatus, String planStatus) {
        SessionEntity session = new SessionEntity();
        session.setId("ses_1");
        session.setSessionStatus(sessionStatus);
        session.setPlanStatus(planStatus);
        return session;
    }
}
