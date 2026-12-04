package com.demo.interview.conversation;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.id.IdGenerator;
import com.demo.interview.common.type.QuestionType;
import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.plan.domain.PlanSlotView;
import com.demo.interview.plan.service.PlanQueryService;
import com.demo.interview.plan.service.PlanService;
import com.demo.interview.realtime.event.SessionEventHub;
import com.demo.interview.realtime.session.SessionExecutorRegistry;
import com.demo.interview.realtime.session.SessionRuntime;
import com.demo.interview.realtime.session.SessionRuntimeRegistry;
import com.demo.interview.session.domain.SessionEntity;
import com.demo.interview.session.service.SessionService;
import com.demo.interview.speech.SpeechChannel;
import com.demo.interview.speech.SpeechChannelFactory;
import com.demo.interview.speech.SpeechChannelListener;
import com.demo.interview.support.TestProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * CR-005 回归：B2 断线降级回调 → 编排器（真实 beginInterview 路径注册的监听器）
 * 立即发布 SPEECH_MODE(B1, fallback)，并通过会话串行队列持久化 speechModeReason=fallback；
 * 重复回调不重复发帧、不重复写库；收尾开始后忽略降级回调。
 *
 * <p>不依赖真实 Azure：SpeechChannelFactory 被 mock，返回记录监听器的假通道。</p>
 */
class OrchestratorSpeechFallbackTest {

    private SessionRuntimeRegistry runtimeRegistry;
    private SessionEventHub eventHub;
    private SessionService sessionService;
    private PlanQueryService planQueryService;
    private SpeechChannelFactory speechChannelFactory;
    private ConversationOrchestrator orchestrator;
    private SpeechChannelListener capturedListener;

    @BeforeEach
    void setUp() {
        InterviewProperties props = TestProperties.defaults();
        runtimeRegistry = new SessionRuntimeRegistry();
        eventHub = Mockito.mock(SessionEventHub.class);
        sessionService = Mockito.mock(SessionService.class);
        planQueryService = Mockito.mock(PlanQueryService.class);
        speechChannelFactory = Mockito.mock(SpeechChannelFactory.class);
        SessionExecutorRegistry executorRegistry = new SessionExecutorRegistry(Runnable::run, props);
        orchestrator = new ConversationOrchestrator(
                eventHub,
                runtimeRegistry,
                executorRegistry,
                sessionService,
                planQueryService,
                Mockito.mock(PlanService.class),
                Mockito.mock(TurnProcessor.class),
                speechChannelFactory,
                Mockito.mock(IdGenerator.class),
                Mockito.mock(ApplicationEventPublisher.class),
                props,
                (sessionId, generation, delayMs, task) -> {
                },
                (sessionId, delayMs, task) -> {
                });
    }

    private void startSession(String sessionId, SpeechMode requested, SpeechMode effective, String reason) {
        SessionEntity session = new SessionEntity();
        session.setId(sessionId);
        session.setJobTitle("Data Engineer");
        session.setLanguage("en-US");
        session.setRequestedSpeechMode(requested.name());
        session.setEffectiveSpeechMode(effective.name());
        session.setSpeechModeReason(reason);
        session.setSessionStatus("IN_PROGRESS");
        when(sessionService.find(sessionId)).thenReturn(session);

        PlanSlotView slot = new PlanSlotView(1, QuestionType.BEHAVIOURAL, "focus", "competency",
                "Tell me about a conflict you resolved?", null, 0, null, false);
        when(planQueryService.listSlots(sessionId)).thenReturn(List.of(slot));

        SpeechChannel fakeChannel = Mockito.mock(SpeechChannel.class);
        when(speechChannelFactory.open(any(), any())).thenAnswer(invocation -> {
            capturedListener = invocation.getArgument(1);
            return new SpeechChannelFactory.SpeechChannelSession(fakeChannel, effective, reason);
        });

        orchestrator.onSessionStarted(sessionId);
        assertThat(capturedListener).as("listener captured from beginInterview").isNotNull();
    }

    @Test
    void b2DegradePublishesSpeechModeAndPersistsFallback() {
        String sessionId = "ses_fallback";
        startSession(sessionId, SpeechMode.B2, SpeechMode.B2, "requested");
        // 清掉开场产生的 SPEECH_MODE（如果存在），只关注降级帧。
        Mockito.clearInvocations(eventHub);

        capturedListener.onModeChanged(SpeechMode.B1, "fallback");

        verify(eventHub).publishSpeechMode(sessionId, SpeechMode.B1, "fallback", SpeechMode.B2);
        verify(sessionService).recordSpeechFallback(sessionId);
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        assertThat(runtime.getEffectiveMode()).isEqualTo(SpeechMode.B1);
        assertThat(runtime.getSpeechModeReason()).isEqualTo("fallback");
    }

    @Test
    void duplicateFallbackDoesNotRepublishSpeechMode() {
        String sessionId = "ses_fallback_twice";
        startSession(sessionId, SpeechMode.B2, SpeechMode.B2, "requested");
        Mockito.clearInvocations(eventHub);

        capturedListener.onModeChanged(SpeechMode.B1, "fallback");
        capturedListener.onModeChanged(SpeechMode.B1, "fallback");

        // SPEECH_MODE 只发一次；持久化可能重复入队，但 SessionMapper.updateSpeechFallback
        // 带「值确实变化」条件，数据库只写一次（数据库层回归见 slice 测试）。
        verify(eventHub, times(1)).publishSpeechMode(sessionId, SpeechMode.B1, "fallback",
                SpeechMode.B2);
    }

    @Test
    void fallbackAfterClosingStartedDoesNotPublishSpeechMode() {
        String sessionId = "ses_closing";
        startSession(sessionId, SpeechMode.B2, SpeechMode.B2, "requested");
        runtimeRegistry.get(sessionId).markClosingStarted();
        Mockito.clearInvocations(eventHub);

        capturedListener.onModeChanged(SpeechMode.B1, "fallback");

        verify(eventHub, never()).publishSpeechMode(eq(sessionId), any(), anyString(), any());
        assertThat(runtimeRegistry.get(sessionId).getEffectiveMode()).isEqualTo(SpeechMode.B2);
    }

    @Test
    void modeChangeToSameModeIsNoOp() {
        String sessionId = "ses_same";
        startSession(sessionId, SpeechMode.B2, SpeechMode.B2, "requested");
        Mockito.clearInvocations(eventHub, sessionService);

        capturedListener.onModeChanged(SpeechMode.B2, "requested");

        verify(eventHub, never()).publishSpeechMode(eq(sessionId), any(), anyString(), any());
        verify(sessionService, never()).recordSpeechFallback(sessionId);
    }
}
