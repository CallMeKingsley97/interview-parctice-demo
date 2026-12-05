package com.demo.interview.session;

import com.demo.interview.conversation.service.TranscriptSequencer;
import com.demo.interview.plan.domain.PlanEntity;
import com.demo.interview.plan.repository.PlanMapper;
import com.demo.interview.realtime.audio.AudioFrameLimiter;
import com.demo.interview.realtime.event.SessionEventHub;
import com.demo.interview.realtime.session.SessionExecutorRegistry;
import com.demo.interview.realtime.session.SessionRuntimeRegistry;
import com.demo.interview.session.domain.SessionEntity;
import com.demo.interview.session.repository.SessionMapper;
import com.demo.interview.session.service.SessionAbortService;
import com.demo.interview.speech.SpeechChannel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 离开后的收场只改 CREATED / IN_PROGRESS，并停掉还在生成的计划。
 */
class SessionAbortServiceTest {

    private SessionMapper sessionMapper;
    private PlanMapper planMapper;
    private SessionEventHub eventHub;
    private SessionRuntimeRegistry runtimeRegistry;
    private SessionAbortService service;

    @BeforeEach
    void setUp() {
        sessionMapper = Mockito.mock(SessionMapper.class);
        planMapper = Mockito.mock(PlanMapper.class);
        eventHub = Mockito.mock(SessionEventHub.class);
        runtimeRegistry = new SessionRuntimeRegistry();
        service = new SessionAbortService(sessionMapper, planMapper, eventHub, runtimeRegistry,
                Mockito.mock(SessionExecutorRegistry.class), Mockito.mock(TranscriptSequencer.class),
                Mockito.mock(AudioFrameLimiter.class));
    }

    @Test
    void createdSessionWithoutConnectionAbortsAndFailsGeneratingPlan() {
        SessionEntity session = session("CREATED", "GENERATING");
        when(sessionMapper.findById("ses_1")).thenReturn(session);
        when(sessionMapper.casSessionStatus(eq("ses_1"), eq("CREATED"), eq("ABORTED"), any(), any())).thenReturn(1);
        PlanEntity plan = new PlanEntity();
        plan.setPlanVersion(1);
        plan.setStatus("GENERATING");
        when(planMapper.findLatest("ses_1")).thenReturn(plan);
        when(planMapper.casStatus(eq("ses_1"), eq(1), eq("GENERATING"), eq("FAILED"),
                eq("SESSION_ABORTED"), eq("Session aborted"), any())).thenReturn(1);
        SpeechChannel channel = Mockito.mock(SpeechChannel.class);
        runtimeRegistry.getOrCreate("ses_1").setSpeechChannel(channel);

        assertThat(service.abort("ses_1")).isTrue();

        verify(sessionMapper).updatePlanStatus(eq("ses_1"), eq("FAILED"), any());
        verify(channel).close();
        verify(eventHub).closeSession("ses_1");
        assertThat(runtimeRegistry.get("ses_1")).isNull();
    }

    @Test
    void createdSessionWithLiveEventConnectionIsLeftAlone() {
        when(sessionMapper.findById("ses_1")).thenReturn(session("CREATED", "GENERATING"));
        when(eventHub.hasConnection("ses_1", SessionEventHub.CHANNEL_EVENTS)).thenReturn(true);

        assertThat(service.abort("ses_1")).isFalse();

        verify(sessionMapper, never()).casSessionStatus(any(), any(), any(), any(), any());
    }

    @Test
    void inProgressSessionClosesSpeechWithoutTouchingReadyPlan() {
        when(sessionMapper.findById("ses_1")).thenReturn(session("IN_PROGRESS", "READY"));
        when(sessionMapper.casSessionStatus(eq("ses_1"), eq("IN_PROGRESS"), eq("ABORTED"), any(), any()))
                .thenReturn(1);
        SpeechChannel channel = Mockito.mock(SpeechChannel.class);
        runtimeRegistry.getOrCreate("ses_1").setSpeechChannel(channel);

        assertThat(service.abort("ses_1")).isTrue();

        verify(channel).close();
        verify(eventHub).closeSession("ses_1");
        verify(planMapper, never()).casStatus(any(), anyInt(), any(), any(), any(), any(), any());
    }

    private static SessionEntity session(String sessionStatus, String planStatus) {
        SessionEntity session = new SessionEntity();
        session.setId("ses_1");
        session.setSessionStatus(sessionStatus);
        session.setPlanStatus(planStatus);
        return session;
    }
}
