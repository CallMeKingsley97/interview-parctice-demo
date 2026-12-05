package com.demo.interview.conversation;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.id.IdGenerator;
import com.demo.interview.common.type.QuestionType;
import com.demo.interview.common.type.ReportStatus;
import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.common.type.TranscriptSource;
import com.demo.interview.plan.domain.PlanSlotView;
import com.demo.interview.plan.service.PlanQueryService;
import com.demo.interview.plan.service.PlanService;
import com.demo.interview.realtime.event.EventPayloads;
import com.demo.interview.realtime.event.ServerEvent;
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
import org.springframework.context.ApplicationEventPublisher;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 当前题锁：打断只停这一句；同一题的定稿合并成一次分类后才念下一句。
 */
class OrchestratorQuestionHoldTest {

    private static final String QUESTION = "Tell me about a conflict you resolved?";
    private static final String NEXT_QUESTION = "What happened next?";

    private SessionRuntimeRegistry runtimeRegistry;
    private SessionEventHub eventHub;
    private SessionService sessionService;
    private PlanQueryService planQueryService;
    private TurnProcessor turnProcessor;
    private SpeechChannel channel;
    private SpeechChannelListener listener;
    private ConversationOrchestrator orchestrator;
    private ManualSilence silence;
    private final List<Spoken> spoken = new ArrayList<>();

    @BeforeEach
    void setUp() {
        InterviewProperties props = TestProperties.defaults();
        runtimeRegistry = new SessionRuntimeRegistry();
        eventHub = mock(SessionEventHub.class);
        sessionService = mock(SessionService.class);
        planQueryService = mock(PlanQueryService.class);
        turnProcessor = mock(TurnProcessor.class);
        channel = mock(SpeechChannel.class);
        silence = new ManualSilence();
        AtomicInteger ids = new AtomicInteger();
        IdGenerator idGenerator = mock(IdGenerator.class);
        when(idGenerator.turnId()).thenAnswer(invocation -> "turn_" + ids.incrementAndGet());
        doAnswer(invocation -> {
            spoken.add(new Spoken(invocation.getArgument(0), invocation.getArgument(1)));
            return null;
        }).when(channel).speak(anyString(), anyString());

        SpeechChannelFactory speechChannelFactory = mock(SpeechChannelFactory.class);
        when(speechChannelFactory.open(any(), any())).thenAnswer(invocation -> {
            listener = invocation.getArgument(1);
            return new SpeechChannelFactory.SpeechChannelSession(channel, SpeechMode.B1, "requested");
        });
        orchestrator = new ConversationOrchestrator(
                eventHub,
                runtimeRegistry,
                new SessionExecutorRegistry(Runnable::run, props),
                sessionService,
                planQueryService,
                mock(PlanService.class),
                turnProcessor,
                speechChannelFactory,
                idGenerator,
                mock(ApplicationEventPublisher.class),
                props,
                silence,
                (sessionId, delayMs, task) -> {
                });
    }

    @Test
    void bargeInOnQuestionDoesNotSpeakNextUntilSilence() {
        String sessionId = "ses_barge";
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenReturn(TurnRegistry.TurnOutcome.nextQuestion(NEXT_QUESTION, 1, 1, "BEHAVIOURAL"));
        startSession(sessionId);
        finishOpening(sessionId);

        listener.onTtsEnd(spoken.get(1).turnId(), true);

        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        assertThat(runtime.holdPhase()).isEqualTo(SessionRuntime.HoldPhase.COLLECTING);
        assertThat(runtime.getCurrentSlotIndex()).isZero();
        assertThat(runtime.getFollowUpCount()).isZero();
        assertThat(questionCount(sessionId)).isEqualTo(1);
        assertThat(spoken).hasSize(2);

        listener.onFinalTranscript("I led the migration", TranscriptSource.B1_ASR);
        listener.onFinalTranscript("and we shipped it", TranscriptSource.B1_ASR);
        verify(turnProcessor, never()).processFinal(anyString(), anyString(), anyInt(), anyString(), any());

        silence.fireFirst(sessionId);
        verify(turnProcessor, never()).processFinal(anyString(), anyString(), anyInt(), anyString(), any());
        assertThat(spoken).hasSize(2);

        silence.fireLatest(sessionId);

        verify(turnProcessor).processFinal(eq(sessionId), anyString(), anyInt(),
                eq("I led the migration and we shipped it"), eq(TranscriptSource.B1_ASR));
        assertThat(questionCount(sessionId)).isEqualTo(2);
        assertThat(spoken).hasSize(3);
        assertThat(spoken.get(2).text()).isEqualTo(NEXT_QUESTION);
    }

    @Test
    void interruptedOpeningAsksFirstQuestionAfterSilenceWithoutClassifying() {
        String sessionId = "ses_opening";
        startSession(sessionId);
        listener.onTtsEnd(spoken.get(0).turnId(), true);
        assertThat(spoken).hasSize(1);

        listener.onFinalTranscript("hello there", TranscriptSource.B1_ASR);
        verify(turnProcessor, never()).processFinal(anyString(), anyString(), anyInt(), anyString(), any());

        silence.fireFirst(sessionId);
        assertThat(spoken).hasSize(1);
        verify(turnProcessor, never()).processFinal(anyString(), anyString(), anyInt(), anyString(), any());

        silence.fireLatest(sessionId);

        verify(turnProcessor, never()).processFinal(anyString(), anyString(), anyInt(), anyString(), any());
        assertThat(spoken).hasSize(2);
        assertThat(spoken.get(1).text()).isEqualTo(QUESTION);
        assertThat(finalTranscripts(sessionId)).isEmpty();
        assertThat(runtimeRegistry.get(sessionId).hasAskedQuestion()).isTrue();
    }

    @Test
    void cancelledClosingStillFinishes() {
        String sessionId = "ses_close";
        startSession(sessionId);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());

        orchestrator.onSessionEnding(sessionId);
        listener.onTtsEnd(spoken.get(2).turnId(), true);

        verify(eventHub).publishReportStatus(sessionId, ReportStatus.GENERATING);
        verify(sessionService).updateReportStatus(sessionId, ReportStatus.GENERATING);
    }

    @Test
    void classifyFailureAsksForARepeatAndDropsTheSealedPrefix() {
        String sessionId = "ses_repeat";
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenReturn(TurnRegistry.TurnOutcome.repeat("Please say that once more.", "请再说一遍。"));
        startSession(sessionId);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());

        listener.onFinalTranscript("I led the migration", TranscriptSource.B1_ASR);
        silence.fireLatest(sessionId);

        assertThat(spoken).hasSize(3);
        assertThat(spoken.get(2).text()).isEqualTo("Please say that once more.");
        verify(turnProcessor).processFinal(eq(sessionId), anyString(), anyInt(),
                eq("I led the migration"), eq(TranscriptSource.B1_ASR));

        played(sessionId, spoken.get(2).turnId());
        listener.onFinalTranscript("I led the migration and we shipped it", TranscriptSource.B1_ASR);
        silence.fireLatest(sessionId);

        verify(turnProcessor).processFinal(eq(sessionId), anyString(), anyInt(),
                eq("and we shipped it"), eq(TranscriptSource.B1_ASR));
    }

    @Test
    void speechStartedWhileCollectingWaitsUntilTheUserPauses() {
        String sessionId = "ses_hold_speech";
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenReturn(TurnRegistry.TurnOutcome.nextQuestion(NEXT_QUESTION, 1, 1, "BEHAVIOURAL"));
        startSession(sessionId);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());

        listener.onFinalTranscript("I led the migration", TranscriptSource.B1_ASR);
        listener.onSpeechStarted();
        silence.fireLatest(sessionId);

        verify(turnProcessor, never()).processFinal(anyString(), anyString(), anyInt(), anyString(), any());
        assertThat(spoken).hasSize(2);

        listener.onSpeechPaused();
        silence.fireLatest(sessionId);

        verify(turnProcessor).processFinal(eq(sessionId), anyString(), anyInt(),
                eq("I led the migration"), eq(TranscriptSource.B1_ASR));
        assertThat(spoken.get(2).text()).isEqualTo(NEXT_QUESTION);
    }

    @Test
    void continuedVoiceAfterAShortPauseDoesNotCloseTheAnswer() {
        String sessionId = "ses_hold_continue";
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenReturn(TurnRegistry.TurnOutcome.nextQuestion(NEXT_QUESTION, 1, 1, "BEHAVIOURAL"));
        startSession(sessionId);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());

        listener.onFinalTranscript("To find the issue", TranscriptSource.B2_REALTIME_MODEL);
        listener.onUserContinued();
        silence.fireLatest(sessionId);

        verify(turnProcessor, never()).processFinal(anyString(), anyString(), anyInt(), anyString(), any());

        listener.onSpeechPaused();
        listener.onFinalTranscript("and we shipped the fix", TranscriptSource.B2_REALTIME_MODEL);
        silence.fireLatest(sessionId);

        verify(turnProcessor).processFinal(eq(sessionId), anyString(), anyInt(),
                eq("To find the issue and we shipped the fix"), eq(TranscriptSource.B2_REALTIME_MODEL));
    }

    @Test
    void bargeInAfterSynthesisStartsListeningWithoutWaitingForPlayback() {
        String sessionId = "ses_barge_playing";
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenReturn(TurnRegistry.TurnOutcome.nextQuestion(NEXT_QUESTION, 1, 1, "BEHAVIOURAL"));
        startSession(sessionId);
        finishOpening(sessionId);
        String questionTurn = spoken.get(1).turnId();
        listener.onTtsEnd(questionTurn, false);

        assertThat(runtimeRegistry.get(sessionId).holdPhase()).isEqualTo(SessionRuntime.HoldPhase.PROMPTING);
        orchestrator.onBargeIn(sessionId, questionTurn);

        assertThat(runtimeRegistry.get(sessionId).holdPhase()).isEqualTo(SessionRuntime.HoldPhase.COLLECTING);
        listener.onFinalTranscript("let me jump in", TranscriptSource.B2_REALTIME_MODEL);
        silence.fireLatest(sessionId);

        verify(turnProcessor).processFinal(eq(sessionId), anyString(), anyInt(),
                eq("let me jump in"), eq(TranscriptSource.B2_REALTIME_MODEL));
    }

    @Test
    void speechStartedThenAnotherTranscriptKeepsBothSentences() {
        String sessionId = "ses_hold_more";
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenReturn(TurnRegistry.TurnOutcome.nextQuestion(NEXT_QUESTION, 1, 1, "BEHAVIOURAL"));
        startSession(sessionId);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());

        listener.onFinalTranscript("I led the migration", TranscriptSource.B1_ASR);
        listener.onSpeechStarted();
        silence.fireLatest(sessionId);
        listener.onSpeechPaused();
        listener.onFinalTranscript("and we shipped it", TranscriptSource.B1_ASR);
        silence.fireLatest(sessionId);

        verify(turnProcessor).processFinal(eq(sessionId), anyString(), anyInt(),
                eq("I led the migration and we shipped it"), eq(TranscriptSource.B1_ASR));
    }

    @Test
    void partialWithoutAFinalWaitsOneMoreSilence() {
        String sessionId = "ses_partial";
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenReturn(TurnRegistry.TurnOutcome.nextQuestion(NEXT_QUESTION, 1, 1, "BEHAVIOURAL"));
        startSession(sessionId);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());

        listener.onPartialTranscript("I led the migration");
        silence.fireLatest(sessionId);
        verify(turnProcessor, never()).processFinal(anyString(), anyString(), anyInt(), anyString(), any());

        silence.fireLatest(sessionId);
        verify(turnProcessor).processFinal(eq(sessionId), anyString(), anyInt(),
                eq("I led the migration"), eq(TranscriptSource.B1_ASR));
    }

    @Test
    void finalTranscriptIsShownBeforeTheSilenceCommit() {
        String sessionId = "ses_live";
        startSession(sessionId);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());

        listener.onFinalTranscript("I led the migration", TranscriptSource.B2_REALTIME_MODEL);

        List<ServerEvent> live = captured(sessionId).stream()
                .filter(event -> "USER_TRANSCRIPT".equals(event.type()))
                .filter(event -> event.payload() instanceof EventPayloads.UserTranscript transcript
                        && !transcript.finalText())
                .toList();
        assertThat(live).isNotEmpty();
        assertThat(((EventPayloads.UserTranscript) live.get(live.size() - 1).payload()).text())
                .isEqualTo("I led the migration");
        verify(turnProcessor, never()).processFinal(anyString(), anyString(), anyInt(), anyString(), any());
    }

    @Test
    void lateCopyOfThePreviousAnswerIsLeftOutOfTheNextOne() {
        String sessionId = "ses_seal";
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenReturn(TurnRegistry.TurnOutcome.nextQuestion(NEXT_QUESTION, 1, 1, "BEHAVIOURAL"));
        startSession(sessionId);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());

        listener.onFinalTranscript("I led the migration", TranscriptSource.B1_ASR);
        silence.fireLatest(sessionId);
        played(sessionId, spoken.get(spoken.size() - 1).turnId());

        listener.onFinalTranscript("I led the migration", TranscriptSource.B1_ASR);
        listener.onFinalTranscript("I checked the late rows", TranscriptSource.B1_ASR);
        silence.fireLatest(sessionId);

        verify(turnProcessor).processFinal(eq(sessionId), anyString(), anyInt(),
                eq("I checked the late rows"), any());
    }

    @Test
    void introductoryOpeningAnnouncesTheIntroduction() {
        String sessionId = "ses_intro";
        SessionEntity session = new SessionEntity();
        session.setId(sessionId);
        session.setJobTitle("Data Engineer");
        session.setLanguage("en-US");
        session.setRequestedSpeechMode(SpeechMode.B1.name());
        session.setEffectiveSpeechMode(SpeechMode.B1.name());
        session.setSpeechModeReason("requested");
        when(sessionService.find(sessionId)).thenReturn(session);
        when(planQueryService.listSlots(sessionId)).thenReturn(List.of(
                new PlanSlotView(1, QuestionType.INTRODUCTORY, "focus", "competency",
                        QUESTION, null, 0, null, false)));
        orchestrator.onSessionStarted(sessionId);
        assertThat(spoken.get(0).text()).contains("We will start with a short introduction.");
        played(sessionId, spoken.get(0).turnId());
        assertThat(spoken.get(1).text()).isEqualTo(QUESTION);
    }

    @Test
    void openingStaysPutUntilPlaybackFinishes() {
        String sessionId = "ses_playback";
        startSession(sessionId);
        listener.onTtsEnd(spoken.get(0).turnId(), false);
        assertThat(spoken).hasSize(1);

        orchestrator.onPlaybackDone(sessionId, spoken.get(0).turnId());
        assertThat(spoken).hasSize(2);
        assertThat(spoken.get(1).text()).isEqualTo(QUESTION);

        orchestrator.onPlaybackDone(sessionId, spoken.get(0).turnId());
        assertThat(spoken).hasSize(2);
    }

    @Test
    void echoDuringPlaybackDoesNotAdvance() {
        String sessionId = "ses_echo";
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenReturn(TurnRegistry.TurnOutcome.nextQuestion(NEXT_QUESTION, 1, 1, "BEHAVIOURAL"));
        startSession(sessionId);
        finishOpening(sessionId);
        String questionTurn = spoken.get(1).turnId();
        listener.onTtsEnd(questionTurn, false);
        listener.onFinalTranscript(QUESTION, TranscriptSource.B1_ASR);

        orchestrator.onPlaybackDone(sessionId, questionTurn);

        verify(turnProcessor, never()).processFinal(anyString(), anyString(), anyInt(), anyString(), any());
        assertThat(spoken).hasSize(2);
        assertThat(runtimeRegistry.get(sessionId).getCurrentSlotIndex()).isZero();
    }

    private void played(String sessionId, String turnId) {
        listener.onTtsEnd(turnId, false);
        orchestrator.onPlaybackDone(sessionId, turnId);
    }

    private void finishOpening(String sessionId) {
        played(sessionId, spoken.get(0).turnId());
        assertThat(spoken).hasSize(2);
        assertThat(spoken.get(1).text()).isEqualTo(QUESTION);
        assertThat(runtimeRegistry.get(sessionId).hasAskedQuestion()).isTrue();
    }

    private void startSession(String sessionId) {
        SessionEntity session = new SessionEntity();
        session.setId(sessionId);
        session.setJobTitle("Data Engineer");
        session.setLanguage("en-US");
        session.setRequestedSpeechMode(SpeechMode.B1.name());
        session.setEffectiveSpeechMode(SpeechMode.B1.name());
        session.setSpeechModeReason("requested");
        when(sessionService.find(sessionId)).thenReturn(session);
        PlanSlotView slot = new PlanSlotView(1, QuestionType.BEHAVIOURAL, "focus", "competency",
                QUESTION, null, 0, null, false);
        when(planQueryService.listSlots(sessionId)).thenReturn(List.of(slot));
        orchestrator.onSessionStarted(sessionId);
        assertThat(listener).isNotNull();
        assertThat(spoken).isNotEmpty();
    }

    private int questionCount(String sessionId) {
        return captured(sessionId).stream().filter(event -> "QUESTION".equals(event.type())).toList().size();
    }

    private List<ServerEvent> finalTranscripts(String sessionId) {
        return captured(sessionId).stream()
                .filter(event -> "USER_TRANSCRIPT".equals(event.type()))
                .filter(event -> event.payload() instanceof EventPayloads.UserTranscript transcript && transcript.finalText())
                .toList();
    }

    private List<ServerEvent> captured(String sessionId) {
        ArgumentCaptor<ServerEvent> captor = ArgumentCaptor.forClass(ServerEvent.class);
        verify(eventHub, atLeastOnce()).publish(eq(sessionId), captor.capture());
        return captor.getAllValues();
    }

    private record Spoken(String turnId, String text) {
    }

    private static final class ManualSilence implements AnswerSilenceScheduler {
        private final List<Scheduled> tasks = new ArrayList<>();

        @Override
        public void schedule(String sessionId, int generation, long delayMs, Runnable task) {
            tasks.add(new Scheduled(sessionId, generation, task));
        }

        void fireFirst(String sessionId) {
            tasks.stream().filter(task -> task.sessionId.equals(sessionId)).findFirst()
                    .orElseThrow().task.run();
        }

        void fireLatest(String sessionId) {
            Scheduled latest = null;
            for (Scheduled task : tasks) {
                if (task.sessionId.equals(sessionId)) {
                    latest = task;
                }
            }
            if (latest == null) {
                throw new AssertionError("no silence task for " + sessionId);
            }
            latest.task.run();
        }

        private record Scheduled(String sessionId, int generation, Runnable task) {
        }
    }
}
