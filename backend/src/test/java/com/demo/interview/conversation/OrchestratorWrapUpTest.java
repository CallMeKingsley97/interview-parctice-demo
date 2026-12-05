package com.demo.interview.conversation;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.event.SessionEndingEvent;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 收尾窗口：已交卷直接结束；未交卷只把当前题收成最后一题。
 */
class OrchestratorWrapUpTest {

    private static final String QUESTION = "Tell me about a conflict you resolved?";
    private static final String NEXT_QUESTION = "What happened next?";
    private static final String LAST = "This is the last question. Please finish your answer.";

    private SessionRuntimeRegistry runtimeRegistry;
    private SessionEventHub eventHub;
    private SessionService sessionService;
    private PlanQueryService planQueryService;
    private PlanService planService;
    private TurnProcessor turnProcessor;
    private SpeechChannel channel;
    private SpeechChannelListener listener;
    private ConversationOrchestrator orchestrator;
    private ManualSilence silence;
    private ManualWrapUp wrapUp;
    private InterviewProperties properties;
    private final List<Spoken> spoken = new ArrayList<>();

    @BeforeEach
    void setUp() {
        properties = TestProperties.defaults();
        build();
    }

    @Test
    void committedAnswerClosesWithoutTheNextQuestion() {
        String sessionId = "ses_committed";
        startSession(sessionId, false);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());

        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenAnswer(invocation -> {
                    SessionRuntime runtime = runtimeRegistry.get(sessionId);
                    runtime.latchWrapUp();
                    runtime.setCurrentSlotIndex(1);
                    runtime.setCurrentQuestionText(NEXT_QUESTION);
                    return TurnRegistry.TurnOutcome.nextQuestion(NEXT_QUESTION, 2, 4, "TECHNICAL");
                });
        listener.onFinalTranscript("I led the migration", TranscriptSource.B1_ASR);
        silence.fireLatest(sessionId);

        assertThat(spoken.stream().map(Spoken::text)).doesNotContain(NEXT_QUESTION);
        assertThat(spoken.get(spoken.size() - 1).text()).contains("That concludes the interview");
        assertThat(runtimeRegistry.get(sessionId).getCurrentSlotIndex()).isZero();
        assertThat(runtimeRegistry.get(sessionId).getTotalSlots()).isEqualTo(1);
        EventPayloads.AiText closing = closingText(sessionId);
        assertThat(closing.slotNo()).isEqualTo(1);
        assertThat(closing.totalSlots()).isEqualTo(1);
    }

    @Test
    void listeningAnswerBecomesTheLastQuestion() {
        String sessionId = "ses_listen";
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenReturn(TurnRegistry.TurnOutcome.nextQuestion(NEXT_QUESTION, 2, 4, "TECHNICAL"));
        startSession(sessionId, false);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());
        wrapUp.fire();

        assertThat(spoken.get(spoken.size() - 1).text()).isEqualTo(LAST);
        EventPayloads.Question reminder = lastQuestion(sessionId);
        assertThat(reminder.slotNo()).isEqualTo(1);
        assertThat(reminder.totalSlots()).isEqualTo(1);
        played(sessionId, spoken.get(spoken.size() - 1).turnId());

        listener.onFinalTranscript("I led the migration", TranscriptSource.B1_ASR);
        silence.fireLatest(sessionId);

        assertThat(spoken.stream().map(Spoken::text).filter(LAST::equals)).hasSize(1);
        assertThat(spoken.stream().map(Spoken::text)).doesNotContain(NEXT_QUESTION);
        assertThat(spoken.get(spoken.size() - 1).text()).contains("That concludes the interview");
    }

    @Test
    void questionAlreadyBeingSpokenIsNotCutOff() {
        String sessionId = "ses_prompt";
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenReturn(TurnRegistry.TurnOutcome.nextQuestion(NEXT_QUESTION, 2, 4, "TECHNICAL"));
        startSession(sessionId, false);
        finishOpening(sessionId);
        int before = spoken.size();
        wrapUp.fire();
        assertThat(spoken).hasSize(before);

        played(sessionId, spoken.get(1).turnId());
        assertThat(spoken.get(spoken.size() - 1).text()).isEqualTo(LAST);
        played(sessionId, spoken.get(spoken.size() - 1).turnId());
        listener.onFinalTranscript("I led the migration", TranscriptSource.B1_ASR);
        silence.fireLatest(sessionId);

        assertThat(spoken.stream().map(Spoken::text)).doesNotContain(NEXT_QUESTION);
        assertThat(spoken.get(spoken.size() - 1).text()).contains("That concludes the interview");
    }

    @Test
    void openingStillInProgressMakesTheFirstQuestionTheLast() {
        properties = TestProperties.withSession(TestProperties.defaults(),
                new InterviewProperties.Session(1_000, 90_000, 5000));
        build();
        String sessionId = "ses_opening";
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenAnswer(invocation -> {
                    runtimeRegistry.get(sessionId).setCurrentSlotIndex(1);
                    runtimeRegistry.get(sessionId).setCurrentQuestionText(NEXT_QUESTION);
                    return TurnRegistry.TurnOutcome.nextQuestion(NEXT_QUESTION, 2, 4, "TECHNICAL");
                });
        startSession(sessionId, true);
        assertThat(spoken.get(0).text()).doesNotContain(LAST);
        assertThat(runtimeRegistry.get(sessionId).isWrapUpLatched()).isTrue();

        played(sessionId, spoken.get(0).turnId());
        assertThat(spoken.get(1).text()).startsWith(LAST);
        assertThat(spoken.get(1).text()).contains(QUESTION);
        assertThat(lastQuestion(sessionId).totalSlots()).isEqualTo(1);

        played(sessionId, spoken.get(1).turnId());
        listener.onFinalTranscript("I led the migration", TranscriptSource.B1_ASR);
        silence.fireLatest(sessionId);

        assertThat(spoken.stream().map(Spoken::text)).doesNotContain(NEXT_QUESTION);
        assertThat(runtimeRegistry.get(sessionId).getCurrentSlotIndex()).isZero();
        assertThat(spoken.get(spoken.size() - 1).text()).contains("That concludes the interview");
    }

    @Test
    void interruptedReminderIsNotRepeated() {
        String sessionId = "ses_barge";
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenReturn(TurnRegistry.TurnOutcome.nextQuestion(NEXT_QUESTION, 2, 4, "TECHNICAL"));
        startSession(sessionId, false);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());
        wrapUp.fire();
        String reminderTurn = spoken.get(spoken.size() - 1).turnId();
        listener.onTtsEnd(reminderTurn, true);

        assertThat(spoken.stream().map(Spoken::text).filter(LAST::equals)).hasSize(1);
        listener.onFinalTranscript("I led the migration", TranscriptSource.B1_ASR);
        silence.fireLatest(sessionId);
        assertThat(spoken.stream().map(Spoken::text).filter(LAST::equals)).hasSize(1);
        assertThat(spoken.stream().map(Spoken::text)).doesNotContain(NEXT_QUESTION);
    }

    @Test
    void silenceAfterTheReminderClosesWithoutAClassification() {
        String sessionId = "ses_quiet";
        startSession(sessionId, false);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());
        wrapUp.fire();
        played(sessionId, spoken.get(spoken.size() - 1).turnId());
        silence.fireLatest(sessionId);

        verify(turnProcessor, never()).processFinal(anyString(), anyString(), anyInt(), anyString(), any());
        assertThat(spoken.get(spoken.size() - 1).text()).contains("That concludes the interview");
    }

    @Test
    void manualEndAndWrapUpCloseOnce() {
        String sessionId = "ses_once";
        startSession(sessionId, false);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());
        wrapUp.fire();
        played(sessionId, spoken.get(spoken.size() - 1).turnId());
        orchestrator.onSessionEnding(sessionId);
        played(sessionId, spoken.get(spoken.size() - 1).turnId());
        wrapUp.fire();

        assertThat(spoken.stream().map(Spoken::text).filter(text -> text.contains("That concludes the interview")))
                .hasSize(1);
        verify(eventHub, times(1)).publishReportStatus(sessionId, ReportStatus.GENERATING);
        verify(sessionService, times(1)).updateReportStatus(sessionId, ReportStatus.GENERATING);
    }

    @Test
    void lastSlotBeforeWrapUpSpeaksOneMoreQuestion() {
        String sessionId = "ses_extend";
        PlanSlotView extra = new PlanSlotView(3, QuestionType.TECHNICAL, "focus", "competency",
                "How would you check a late number?", null, 0, null, false, "数字晚到时怎么查？");
        when(planService.appendNextSlot(sessionId)).thenReturn(extra);
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenReturn(TurnRegistry.TurnOutcome.ending(2, 2, "TECHNICAL"));
        startSession(sessionId, false);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());

        listener.onFinalTranscript("I checked the rows", TranscriptSource.B1_ASR);
        silence.fireLatest(sessionId);

        assertThat(spoken.stream().map(Spoken::text)).contains("How would you check a late number?");
        assertThat(spoken.stream().map(Spoken::text)).noneMatch(text -> text.contains("That concludes"));
        assertThat(runtimeRegistry.get(sessionId).getTotalSlots()).isEqualTo(3);
        assertThat(runtimeRegistry.get(sessionId).getCurrentSlotIndex()).isEqualTo(2);
    }

    @Test
    void failedContinuationCloses() {
        String sessionId = "ses_extend_fail";
        when(planService.appendNextSlot(sessionId)).thenReturn(null);
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenReturn(TurnRegistry.TurnOutcome.ending(2, 2, "TECHNICAL"));
        startSession(sessionId, false);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());

        listener.onFinalTranscript("I checked the rows", TranscriptSource.B1_ASR);
        silence.fireLatest(sessionId);

        assertThat(spoken.get(spoken.size() - 1).text()).contains("That concludes the interview");
    }

    @Test
    void wrapUpWindowDoesNotAddAQuestion() {
        String sessionId = "ses_extend_window";
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenAnswer(invocation -> {
                    runtimeRegistry.get(sessionId).latchWrapUp();
                    return TurnRegistry.TurnOutcome.ending(1, 2, "BEHAVIOURAL");
                });
        startSession(sessionId, false);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());

        listener.onFinalTranscript("I checked the rows", TranscriptSource.B1_ASR);
        silence.fireLatest(sessionId);

        verify(planService, never()).appendNextSlot(anyString());
        assertThat(spoken.get(spoken.size() - 1).text()).contains("That concludes the interview");
    }

    @Test
    void fullQuestionCapClosesInsteadOfExtending() {
        String sessionId = "ses_cap";
        when(turnProcessor.processFinal(anyString(), anyString(), anyInt(), anyString(), any()))
                .thenReturn(TurnRegistry.TurnOutcome.ending(2, 2, "TECHNICAL"));
        SessionEntity session = startSession(sessionId, false);
        session.setDurationMs(1_000L);
        session.setQuestionCount(2);
        finishOpening(sessionId);
        played(sessionId, spoken.get(1).turnId());

        listener.onFinalTranscript("I checked the rows", TranscriptSource.B1_ASR);
        silence.fireLatest(sessionId);

        verify(planService, never()).appendNextSlot(anyString());
        assertThat(spoken.get(spoken.size() - 1).text()).contains("That concludes the interview");
    }

    private void build() {
        runtimeRegistry = new SessionRuntimeRegistry();
        eventHub = mock(SessionEventHub.class);
        sessionService = mock(SessionService.class);
        planQueryService = mock(PlanQueryService.class);
        planService = mock(PlanService.class);
        turnProcessor = mock(TurnProcessor.class);
        channel = mock(SpeechChannel.class);
        silence = new ManualSilence();
        wrapUp = new ManualWrapUp();
        spoken.clear();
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
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        orchestrator = new ConversationOrchestrator(
                eventHub,
                runtimeRegistry,
                new SessionExecutorRegistry(Runnable::run, properties),
                sessionService,
                planQueryService,
                planService,
                turnProcessor,
                speechChannelFactory,
                idGenerator,
                publisher,
                properties,
                silence,
                wrapUp);
        doAnswer(invocation -> {
            if (invocation.getArgument(0) instanceof SessionEndingEvent ending) {
                orchestrator.onSessionEnding(ending.sessionId());
            }
            return null;
        }).when(publisher).publishEvent(org.mockito.ArgumentMatchers.any(Object.class));
    }

    private void played(String sessionId, String turnId) {
        listener.onTtsEnd(turnId, false);
        orchestrator.onPlaybackDone(sessionId, turnId);
    }

    private void finishOpening(String sessionId) {
        played(sessionId, spoken.get(0).turnId());
        assertThat(spoken.get(1).text()).isEqualTo(QUESTION);
        assertThat(runtimeRegistry.get(sessionId).hasAskedQuestion()).isTrue();
    }

    private SessionEntity startSession(String sessionId, boolean immediate) {
        SessionEntity session = new SessionEntity();
        session.setId(sessionId);
        session.setJobTitle("Data Engineer");
        session.setLanguage("en-US");
        session.setRequestedSpeechMode(SpeechMode.B1.name());
        session.setEffectiveSpeechMode(SpeechMode.B1.name());
        session.setSpeechModeReason("requested");
        when(sessionService.find(sessionId)).thenReturn(session);
        when(planQueryService.listSlots(sessionId)).thenReturn(List.of(
                new PlanSlotView(1, QuestionType.BEHAVIOURAL, "focus", "competency",
                        QUESTION, null, 0, null, false),
                new PlanSlotView(2, QuestionType.TECHNICAL, "focus", "competency",
                        NEXT_QUESTION, null, 0, null, false)));
        orchestrator.onSessionStarted(sessionId);
        assertThat(listener).isNotNull();
        if (!immediate) {
            assertThat(wrapUp.delayMs).isGreaterThan(0);
        }
        return session;
    }

    private EventPayloads.Question lastQuestion(String sessionId) {
        List<EventPayloads.Question> questions = captured(sessionId).stream()
                .map(ServerEvent::payload)
                .filter(EventPayloads.Question.class::isInstance)
                .map(EventPayloads.Question.class::cast)
                .toList();
        return questions.get(questions.size() - 1);
    }

    private EventPayloads.AiText closingText(String sessionId) {
        return captured(sessionId).stream()
                .map(ServerEvent::payload)
                .filter(EventPayloads.AiText.class::isInstance)
                .map(EventPayloads.AiText.class::cast)
                .filter(text -> "CLOSING".equals(text.kind()))
                .findFirst()
                .orElseThrow();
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

    private static final class ManualWrapUp implements WrapUpScheduler {
        private Runnable task;
        private long delayMs;

        @Override
        public void schedule(String sessionId, long delayMs, Runnable task) {
            this.delayMs = delayMs;
            this.task = task;
        }

        void fire() {
            if (task == null) {
                throw new AssertionError("wrap-up was not scheduled");
            }
            task.run();
        }
    }
}
