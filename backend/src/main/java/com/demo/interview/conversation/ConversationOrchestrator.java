package com.demo.interview.conversation;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.config.ModelProfiles;
import com.demo.interview.common.event.ClosingCompletedEvent;
import com.demo.interview.common.event.SessionEndingEvent;
import com.demo.interview.common.id.IdGenerator;
import com.demo.interview.common.type.AiState;
import com.demo.interview.common.type.PlanStatus;
import com.demo.interview.common.type.ReportStatus;
import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.common.type.TranscriptSource;
import com.demo.interview.common.type.QuestionType;
import com.demo.interview.common.type.TurnKind;
import com.demo.interview.plan.domain.PlanSlotView;
import com.demo.interview.plan.domain.PlanSnapshot;
import com.demo.interview.plan.service.IntroPrompt;
import com.demo.interview.plan.service.PlanQueryService;
import com.demo.interview.plan.service.PlanService;
import com.demo.interview.plan.service.QuestionBudget;
import com.demo.interview.realtime.event.EventPayloads;
import com.demo.interview.realtime.event.ServerEvent;
import com.demo.interview.realtime.event.SessionEventHub;
import com.demo.interview.realtime.session.SessionExecutorRegistry;
import com.demo.interview.realtime.session.SessionRuntime;
import com.demo.interview.realtime.session.SessionRuntimeRegistry;
import com.demo.interview.session.domain.SessionEntity;
import com.demo.interview.session.service.SessionService;
import com.demo.interview.speech.SessionSpeechContext;
import com.demo.interview.speech.SpeechChannel;
import com.demo.interview.speech.SpeechChannelException;
import com.demo.interview.speech.SpeechChannelFactory;
import com.demo.interview.speech.SpeechChannelListener;
import com.demo.interview.speech.SpeechError;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * ConversationOrchestrator 对话编排：开场、回合、切槽、收尾与语音通道事件。
 *
 * <p>业务动作全部提交到 {@link SessionExecutorRegistry} 的会话串行队列；控制动作
 * （PING/PONG/BARGE_IN/cancelTurn）不进入队列。编排器只依赖 {@link SpeechChannel}，
 * 不出现 B1/B2 模式分支。</p>
 */
@Component
public class ConversationOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(ConversationOrchestrator.class);

    private static final String REASON_REQUESTED = "requested";
    private static final String REASON_SERVER_DEFAULT = "server_default";
    private static final String REASON_FALLBACK = "fallback";
    private static final String LAST_QUESTION_EN =
            "This is the last question. Please finish your answer.";
    private static final String LAST_QUESTION_ZH = "这是最后一个问题。请把这题回答完。";

    private final SessionEventHub eventHub;
    private final SessionRuntimeRegistry runtimeRegistry;
    private final SessionExecutorRegistry executorRegistry;
    private final SessionService sessionService;
    private final PlanQueryService planQueryService;
    private final PlanService planService;
    private final TurnProcessor turnProcessor;
    private final SpeechChannelFactory speechChannelFactory;
    private final IdGenerator idGenerator;
    private final ApplicationEventPublisher eventPublisher;
    private final InterviewProperties properties;
    private final AnswerSilenceScheduler silenceScheduler;
    private final WrapUpScheduler wrapUpScheduler;

    public ConversationOrchestrator(SessionEventHub eventHub,
                                    SessionRuntimeRegistry runtimeRegistry,
                                    SessionExecutorRegistry executorRegistry,
                                    SessionService sessionService,
                                    PlanQueryService planQueryService,
                                    PlanService planService,
                                    TurnProcessor turnProcessor,
                                    SpeechChannelFactory speechChannelFactory,
                                    IdGenerator idGenerator,
                                    ApplicationEventPublisher eventPublisher,
                                    InterviewProperties properties,
                                    AnswerSilenceScheduler silenceScheduler,
                                    WrapUpScheduler wrapUpScheduler) {
        this.eventHub = eventHub;
        this.runtimeRegistry = runtimeRegistry;
        this.executorRegistry = executorRegistry;
        this.sessionService = sessionService;
        this.planQueryService = planQueryService;
        this.planService = planService;
        this.turnProcessor = turnProcessor;
        this.speechChannelFactory = speechChannelFactory;
        this.idGenerator = idGenerator;
        this.eventPublisher = eventPublisher;
        this.properties = properties;
        this.silenceScheduler = silenceScheduler;
        this.wrapUpScheduler = wrapUpScheduler;
    }

    /**
     * 事件连接建立：发送 SPEECH_MODE（首个业务帧），必要时补 PLAN_STATUS。
     *
     * @param sessionId 会话 ID
     */
    public void onEventConnected(String sessionId) {
        try {
            publishBootstrap(sessionId);
        } catch (RuntimeException ex) {
            log.error("Failed to bootstrap event connection. sessionId={}", sessionId, ex);
            SpeechMode fallback = defaultMode();
            eventHub.publishSpeechMode(sessionId, fallback, REASON_SERVER_DEFAULT, fallback);
        }
    }

    /**
     * CLIENT_READY：幂等补发 SPEECH_MODE 与 PLAN_STATUS。
     *
     * @param sessionId 会话 ID
     */
    public void onClientReady(String sessionId) {
        onEventConnected(sessionId);
    }

    /**
     * 事件连接断开。
     *
     * @param sessionId 会话 ID
     */
    public void onEventDisconnected(String sessionId) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime != null) {
            runtime.setEventConnected(false);
        }
    }

    /**
     * 音频连接建立。
     *
     * @param sessionId 会话 ID
     */
    public void onAudioConnected(String sessionId) {
        SessionRuntime runtime = runtimeRegistry.getOrCreate(sessionId);
        runtime.setAudioConnected(true);
    }

    /**
     * 音频连接断开。
     *
     * @param sessionId 会话 ID
     */
    public void onAudioDisconnected(String sessionId) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime != null) {
            runtime.setAudioConnected(false);
        }
    }

    /**
     * 上行 PCM 帧：直接推送语音通道，不进入会话串行队列。
     *
     * @param sessionId 会话 ID
     * @param pcm16     1280 字节 PCM
     */
    public void onAudioFrame(String sessionId, byte[] pcm16) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime == null) {
            return;
        }
        SpeechChannel channel = runtime.getSpeechChannel();
        if (channel == null) {
            return;
        }
        try {
            channel.pushAudio(pcm16);
        } catch (RuntimeException ex) {
            log.debug("Failed to push audio frame. sessionId={}", sessionId, ex);
        }
    }

    /**
     * 打断：同一 turnId 只取消一次，已结束 turn 忽略。
     *
     * @param sessionId 会话 ID
     * @param turnId    客户端指定轮次；为空时取消当前播报轮次
     */
    public void onBargeIn(String sessionId, String turnId) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime == null) {
            return;
        }
        String target = turnId == null || turnId.isBlank() ? runtime.getCurrentSpeechTurnId() : turnId;
        if (target == null) {
            // 音频块已经发完，页面还在播。这一轮没有 currentSpeechTurnId，仍要停掉并开始听。
            target = runtime.awaitingPlaybackTurnId();
        }
        if (target == null || !runtime.markBargeIn(target)) {
            return;
        }
        SpeechChannel channel = runtime.getSpeechChannel();
        if (channel != null) {
            try {
                channel.cancelTurn(target);
            } catch (RuntimeException ex) {
                log.debug("cancelTurn failed. sessionId={}, turnId={}", sessionId, target, ex);
            }
        }
        String bargeTurn = target;
        executorRegistry.submit(sessionId, () -> {
            SessionRuntime current = runtimeRegistry.get(sessionId);
            if (current == null || current.isClosingStarted()
                    || current.holdPhase() == SessionRuntime.HoldPhase.COLLECTING) {
                return;
            }
            applyTtsEnd(sessionId, bargeTurn, true);
        });
    }

    /**
     * 计划状态变化：转发 PLAN_STATUS 帧。
     *
     * @param sessionId 会话 ID
     * @param status    状态
     * @param message   说明
     */
    public void onPlanStatusChanged(String sessionId, PlanStatus status, String message) {
        eventHub.publishPlanStatus(sessionId, status, message);
    }

    /**
     * SessionStartedEvent：在会话串行执行器中开始面试。
     *
     * @param sessionId 会话 ID
     */
    public void onSessionStarted(String sessionId) {
        executorRegistry.submit(sessionId, () -> {
            try {
                beginInterview(sessionId);
            } catch (RuntimeException ex) {
                log.error("Failed to begin interview. sessionId={}", sessionId, ex);
                publishFatalError(sessionId, "INTERNAL_ERROR", "Failed to start interview");
            }
        });
    }

    /**
     * SessionEndingEvent：在会话串行执行器中收尾。
     *
     * @param sessionId 会话 ID
     */
    public void onSessionEnding(String sessionId) {
        executorRegistry.submit(sessionId, () -> {
            try {
                handleEnding(sessionId);
            } catch (RuntimeException ex) {
                log.error("Failed to close interview. sessionId={}", sessionId, ex);
                finalizeClosing(sessionId, runtimeRegistry.getOrCreate(sessionId));
            }
        });
    }

    private void beginInterview(String sessionId) {
        SessionRuntime runtime = runtimeRegistry.getOrCreate(sessionId);
        if (!runtime.markStarted()) {
            return;
        }
        SessionEntity session = sessionService.find(sessionId);
        if (session == null) {
            publishFatalError(sessionId, "SESSION_NOT_FOUND", "Session not found");
            return;
        }
        List<PlanSlotView> slots = planQueryService.listSlots(sessionId);
        if (slots.isEmpty()) {
            log.error("Session has no plan slots. sessionId={}", sessionId);
            publishFatalError(sessionId, "INTERNAL_ERROR", "Interview plan has no slots");
            sessionService.fail(sessionId);
            eventHub.closeSession(sessionId);
            return;
        }
        PlanSnapshot snapshot = planQueryService.loadSnapshot(sessionId);
        PlanSlotView first = slots.get(0);
        runtime.setSlots(slots);
        runtime.setTotalSlots(slots.size());
        runtime.setCurrentSlotIndex(0);
        runtime.setFollowUpCount(first.followUpCount());
        runtime.setOpenGap(first.openGap());
        runtime.setCurrentQuestionText(first.question());
        runtime.resetSlotAnswered();
        runtime.setLanguage(session.getLanguage());
        runtime.setJobTitle(session.getJobTitle());
        runtime.setCandidateBrief(snapshot == null ? "" : nullToEmpty(snapshot.candidateBrief()));
        runtime.setRoleSummary(snapshot == null ? "" : nullToEmpty(snapshot.roleSummary()));

        SpeechMode fallback = defaultMode();
        SpeechMode requested = parseSpeechMode(session.getRequestedSpeechMode(), fallback);
        SpeechMode effective = parseSpeechMode(session.getEffectiveSpeechMode(), requested);
        String reason = session.getSpeechModeReason() == null ? REASON_REQUESTED : session.getSpeechModeReason();
        runtime.setRequestedMode(requested);
        runtime.setEffectiveMode(effective);
        runtime.setSpeechModeReason(reason);
        runtime.setTextModel(ModelProfiles.textModel(session.getConfigSnapshot()));

        SpeechChannelListener listener = new SessionSpeechListener(sessionId);
        SessionSpeechContext context = new SessionSpeechContext(sessionId, requested, effective,
                session.getLanguage(), runtime.getCandidateBrief(), runtime.getRoleSummary(), first,
                ModelProfiles.b2Profile(session.getConfigSnapshot()));
        SpeechChannelFactory.SpeechChannelSession channelSession;
        try {
            channelSession = speechChannelFactory.open(context, listener);
        } catch (SpeechChannelException ex) {
            log.error("Speech channel unavailable. sessionId={}", sessionId, ex);
            publishFatalError(sessionId, SpeechError.SPEECH_CHANNEL_UNAVAILABLE,
                    ex.error() == null ? "Speech channel unavailable" : ex.error().message());
            sessionService.fail(sessionId);
            eventHub.closeSession(sessionId);
            return;
        } catch (RuntimeException ex) {
            log.error("Speech channel failed to open. sessionId={}", sessionId, ex);
            publishFatalError(sessionId, SpeechError.SPEECH_CHANNEL_UNAVAILABLE, "Speech channel unavailable");
            sessionService.fail(sessionId);
            eventHub.closeSession(sessionId);
            return;
        }
        runtime.setSpeechChannel(channelSession.channel());
        runtime.setEffectiveMode(channelSession.effectiveMode());
        runtime.setSpeechModeReason(channelSession.reason());
        if (channelSession.effectiveMode() != effective
                || !Objects.equals(channelSession.reason(), reason)) {
            eventHub.publishSpeechMode(sessionId, channelSession.effectiveMode(),
                    channelSession.reason(), requested);
            if (REASON_FALLBACK.equals(channelSession.reason())) {
                sessionService.recordSpeechFallback(sessionId);
            }
        }

        String openingTurnId = idGenerator.turnId();
        boolean introductory = first.questionType() == QuestionType.INTRODUCTORY;
        String openingText = buildOpeningText(session.getJobTitle(), slots.size(), introductory);
        publishAiState(sessionId, AiState.SPEAKING, openingTurnId);
        publishAiText(sessionId, TurnKind.OPENING, openingText,
                buildOpeningZh(session.getJobTitle(), slots.size(), introductory),
                openingTurnId);
        speak(sessionId, runtime, openingTurnId, openingText, SessionRuntime.PromptKind.OPENING,
                () -> askCurrentQuestion(sessionId, false));
        scheduleWrapUp(sessionId, session.getDurationMs());
    }

    private void askCurrentQuestion(String sessionId, boolean publishSpeaking) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime == null || runtime.isClosingStarted()) {
            return;
        }
        PlanSlotView slot = runtime.getCurrentSlot();
        if (slot == null || slot.question() == null || slot.question().isBlank()) {
            publishError(sessionId, "INTERNAL_ERROR", "Current question is empty", false, true);
            return;
        }
        String turnId = idGenerator.turnId();
        if (publishSpeaking) {
            publishAiState(sessionId, AiState.SPEAKING, turnId);
        }
        // 开场期间的话不属于第一题。念题前丢掉，避免问候被当成回答。
        runtime.discardAnswer();
        runtime.clearPendingUserTurnId();
        runtime.markQuestionAsked();
        String question = slot.question();
        String referenceZh = displayZh(slot.questionZh());
        if (runtime.isWrapUpLatched()) {
            runtime.setTotalSlots(slot.slotNo());
            if (runtime.markWrapUpReminderSpoken()) {
                question = LAST_QUESTION_EN + " " + question;
                referenceZh = referenceZh == null ? LAST_QUESTION_ZH : LAST_QUESTION_ZH + " " + referenceZh;
            }
        }
        publishQuestion(sessionId, runtime, slot, TurnKind.QUESTION, question, referenceZh, runtime.getFollowUpCount(), turnId);
        speak(sessionId, runtime, turnId, question, SessionRuntime.PromptKind.QUESTION,
                () -> finishAiTurn(sessionId, runtime, turnId));
    }

    private void acceptTranscript(String sessionId, String text, TranscriptSource source, boolean endpoint) {
        if (text == null || text.isBlank()) {
            return;
        }
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime == null || !runtime.isStarted() || runtime.isClosingStarted()) {
            return;
        }
        SessionRuntime.HoldPhase phase = runtime.holdPhase();
        if (phase != SessionRuntime.HoldPhase.COLLECTING) {
            return;
        }
        String fresh = runtime.withoutSealedPrefix(text);
        if (fresh == null || fresh.isBlank()) {
            return;
        }
        if (runtime.overlapsSealed(fresh)) {
            return;
        }
        text = fresh;
        runtime.getOrCreatePendingUserTurnId(idGenerator::turnId);
        int generation;
        if (endpoint) {
            if (source != null) {
                runtime.noteAnswerSource(source);
            }
            generation = runtime.noteFinal(text);
        } else {
            generation = runtime.notePartial(text);
        }
        // 智谱没有逐字 partial，定稿也要立刻上屏。5 秒静音仍只决定面试官何时接话。
        String live = runtime.previewAnswer();
        if (live != null) {
            eventHub.publish(sessionId, ServerEvent.of(ServerEvent.TYPE_USER_TRANSCRIPT, sessionId,
                    runtime.getPendingUserTurnId(), runtime.currentRoundNo() + 1,
                    new EventPayloads.UserTranscript(live, false, null, null)));
        }
        scheduleCommit(sessionId, generation);
    }

    /**
     * 收集答案时候选人又开口：作废已经排上的静音交卷，等这一小段停住再计时。
     *
     * @param sessionId 会话 ID
     */
    private void postponeCommitWhileUserSpeaks(String sessionId) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime == null || runtime.isClosingStarted()) {
            return;
        }
        if (runtime.holdPhase() != SessionRuntime.HoldPhase.COLLECTING) {
            return;
        }
        runtime.bumpSilenceGeneration();
    }

    /**
     * 这一小段停住了。已有未交卷的话，或收尾已闩上，就从现在重新等一段静音。
     *
     * @param sessionId 会话 ID
     */
    private void resumeCommitAfterUserPauses(String sessionId) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime == null || runtime.isClosingStarted()) {
            return;
        }
        runtime.noteUserPaused();
        if (runtime.holdPhase() != SessionRuntime.HoldPhase.COLLECTING) {
            return;
        }
        boolean wrapUp = runtime.isWrapUpLatched() && runtime.hasAskedQuestion();
        if (!runtime.hasUncommittedAnswer() && !wrapUp) {
            return;
        }
        int generation = runtime.silenceGeneration();
        if (generation == 0) {
            generation = runtime.bumpSilenceGeneration();
        }
        scheduleCommit(sessionId, generation);
    }

    private void scheduleCommit(String sessionId, int generation) {
        long delayMs = properties.answer().silenceMs();
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime == null || !runtime.armSilence(generation)) {
            return;
        }
        silenceScheduler.schedule(sessionId, generation, delayMs, () -> executorRegistry.submit(sessionId, () -> {
            SessionRuntime current = runtimeRegistry.get(sessionId);
            if (current != null) {
                current.disarmSilence(generation);
            }
            commitAnswer(sessionId, generation);
        }));
    }

    private void commitAnswer(String sessionId, int generation) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime == null || runtime.isClosingStarted()) {
            return;
        }
        if (!runtime.isCurrentGeneration(generation)) {
            return;
        }
        if (runtime.isUserSpeaking()) {
            // 人还在说。这一次到点作废，停住之后会按当前代次重新计时。
            return;
        }
        if (runtime.holdPhase() != SessionRuntime.HoldPhase.COLLECTING) {
            runtime.markSilenceElapsed(generation);
            return;
        }
        if (!runtime.claimGeneration(generation)) {
            return;
        }
        Runnable deferred = runtime.takeDeferredOpening();
        if (deferred != null && !runtime.hasAskedQuestion()) {
            runtime.discardAnswer();
            runtime.clearPendingUserTurnId();
            deferred.run();
            return;
        }
        if (runtime.deferPartialCommit()) {
            int next = runtime.bumpSilenceGeneration();
            scheduleCommit(sessionId, next);
            return;
        }
        String text = runtime.takeAnswer();
        if (text == null || text.isBlank()) {
            if (deferred != null) {
                deferred.run();
                return;
            }
            if (runtime.isWrapUpLatched() && runtime.hasAskedQuestion()) {
                pinToAskedSlot(runtime);
                requestEnding(sessionId);
            }
            return;
        }
        classifyCommitted(sessionId, runtime, text);
    }

    private void classifyCommitted(String sessionId, SessionRuntime runtime, String text) {
        String turnId = runtime.getPendingUserTurnId();
        if (turnId == null) {
            turnId = idGenerator.turnId();
        } else {
            runtime.clearPendingUserTurnId();
        }
        TranscriptSource source = runtime.takeAnswerSource();
        TranscriptSource effectiveSource = source == null
                ? (runtime.getEffectiveMode() == SpeechMode.B2
                        ? TranscriptSource.B2_REALTIME_MODEL : TranscriptSource.B1_ASR)
                : source;
        int roundNo = runtime.nextRoundNo();
        eventHub.publish(sessionId, ServerEvent.of(ServerEvent.TYPE_USER_TRANSCRIPT, sessionId, turnId, roundNo,
                new EventPayloads.UserTranscript(text, true, effectiveSource.name(), null)));
        publishAiState(sessionId, AiState.THINKING, turnId);

        TurnRegistry.TurnOutcome outcome = turnProcessor.processFinal(
                sessionId, turnId, roundNo, text, effectiveSource);
        switch (outcome.kind()) {
            case CLARIFICATION, FOLLOW_UP, NEXT_QUESTION, REPEAT -> speakOutcome(sessionId, outcome);
            case ENDING -> {
                if (!extendInterview(sessionId, runtime)) {
                    requestEnding(sessionId);
                }
            }
            case ERROR -> {
                publishAiState(sessionId, AiState.LISTENING, turnId);
                runtime.beginCollecting();
            }
            case IGNORED -> {
                // replay or inactive session: no side effect
            }
            default -> {
                // no-op
            }
        }
    }

    private void speakOutcome(String sessionId, TurnRegistry.TurnOutcome outcome) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime == null || runtime.isClosingStarted()) {
            return;
        }
        if (runtime.hasUncommittedAnswer()) {
            return;
        }
        if (runtime.isWrapUpLatched() && runtime.hasAskedQuestion()) {
            if (outcome.kind() == TurnRegistry.Kind.NEXT_QUESTION
                    && runtime.getCurrentSlotIndex() > 0) {
                runtime.setCurrentSlotIndex(runtime.getCurrentSlotIndex() - 1);
                PlanSlotView answered = runtime.getCurrentSlot();
                if (answered != null) {
                    runtime.setCurrentQuestionText(answered.question());
                }
            }
            pinToAskedSlot(runtime);
            requestEnding(sessionId);
            return;
        }
        String text = outcome.promptText();
        if (text == null || text.isBlank()) {
            publishAiState(sessionId, AiState.LISTENING, null);
            runtime.beginCollecting();
            return;
        }
        String referenceZh = displayZh(outcome.referenceZh());
        String turnId = idGenerator.turnId();
        publishAiState(sessionId, AiState.SPEAKING, turnId);
        SessionRuntime.PromptKind kind;
        switch (outcome.kind()) {
            case CLARIFICATION, REPEAT -> {
                kind = SessionRuntime.PromptKind.CLARIFICATION;
                publishAiText(sessionId, TurnKind.CLARIFICATION, text, referenceZh, turnId);
            }
            case FOLLOW_UP -> {
                kind = SessionRuntime.PromptKind.FOLLOW_UP;
                runtime.setCurrentQuestionText(text);
                publishQuestion(sessionId, runtime,
                        slotFor(runtime, outcome), TurnKind.FOLLOW_UP, text, referenceZh, outcome.followUpCount(), turnId);
            }
            case NEXT_QUESTION -> {
                kind = SessionRuntime.PromptKind.QUESTION;
                runtime.setCurrentQuestionText(text);
                publishQuestion(sessionId, runtime,
                        slotFor(runtime, outcome), TurnKind.QUESTION, text, referenceZh, outcome.followUpCount(), turnId);
            }
            default -> {
                return;
            }
        }
        speak(sessionId, runtime, turnId, text, kind, () -> finishAiTurn(sessionId, runtime, turnId));
    }

    private void requestEnding(String sessionId) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime == null || !runtime.markClosingStarted()) {
            return;
        }
        sessionService.markEnding(sessionId);
        eventPublisher.publishEvent(new SessionEndingEvent(sessionId, false));
    }

    private void handleEnding(String sessionId) {
        SessionRuntime runtime = runtimeRegistry.getOrCreate(sessionId);
        runtime.markClosingStarted();
        if (!runtime.markClosingDone()) {
            return;
        }
        String turnId = idGenerator.turnId();
        publishAiState(sessionId, AiState.ENDING, turnId);
        String closingText = "That concludes the interview. Thank you for your time. "
                + "Your feedback report is being generated.";
        Integer slotNo = null;
        Integer totalSlots = null;
        if (runtime.isWrapUpLatched()) {
            pinToAskedSlot(runtime);
            PlanSlotView slot = runtime.getCurrentSlot();
            if (slot != null) {
                slotNo = slot.slotNo();
                totalSlots = runtime.getTotalSlots();
            }
        }
        publishAiText(sessionId, TurnKind.CLOSING, closingText,
                "面试到此结束。谢谢你的时间。反馈报告正在生成。", turnId, slotNo, totalSlots);
        speak(sessionId, runtime, turnId, closingText, SessionRuntime.PromptKind.CLOSING,
                () -> finalizeClosing(sessionId, runtime));
    }

    private void finalizeClosing(String sessionId, SessionRuntime runtime) {
        eventHub.publishReportStatus(sessionId, ReportStatus.GENERATING);
        sessionService.updateReportStatus(sessionId, ReportStatus.GENERATING);
        eventPublisher.publishEvent(new ClosingCompletedEvent(sessionId));
        SpeechChannel channel = runtime.setSpeechChannel(null);
        if (channel != null) {
            try {
                channel.close();
            } catch (RuntimeException ex) {
                log.debug("Failed to close speech channel. sessionId={}", sessionId, ex);
            }
        }
    }

    private void speak(String sessionId, SessionRuntime runtime, String turnId, String text,
                       SessionRuntime.PromptKind kind, Runnable after) {
        if (kind != SessionRuntime.PromptKind.OPENING && kind != SessionRuntime.PromptKind.CLOSING
                && kind != SessionRuntime.PromptKind.WRAP_UP
                && runtime.hasUncommittedAnswer()) {
            return;
        }
        runtime.beginPrompting(kind);
        runtime.setCurrentSpeechTurnId(turnId);
        runtime.setCurrentSpeechText(text);
        SpeechChannel channel = runtime.getSpeechChannel();
        if (channel == null) {
            runAfter(sessionId, after);
            return;
        }
        runtime.setPendingSpeech(turnId, after);
        try {
            channel.speak(turnId, text);
        } catch (RuntimeException ex) {
            log.warn("Speech synthesis call failed. sessionId={}, turnId={}", sessionId, turnId, ex);
            publishError(sessionId, "SPEECH_CHANNEL_UNAVAILABLE", "Speech synthesis failed", false, true);
            Runnable pending = runtime.takePendingSpeech(turnId);
            if (pending != null) {
                runAfter(sessionId, pending);
            }
        }
    }

    private void runAfter(String sessionId, Runnable action) {
        if (action == null) {
            return;
        }
        executorRegistry.submit(sessionId, () -> {
            try {
                action.run();
            } catch (RuntimeException ex) {
                log.error("Post-speech action failed. sessionId={}", sessionId, ex);
            }
        });
    }

    private void scheduleWrapUp(String sessionId, Long sessionDurationMs) {
        long duration = sessionDurationMs == null || sessionDurationMs <= 0
                ? properties.session().durationMs() : sessionDurationMs;
        long delay = duration - properties.session().wrapUpMs();
        if (delay <= 0) {
            executorRegistry.submit(sessionId, () -> openWrapUp(sessionId));
            return;
        }
        wrapUpScheduler.schedule(sessionId, delay,
                () -> executorRegistry.submit(sessionId, () -> openWrapUp(sessionId)));
    }

    private void openWrapUp(String sessionId) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime == null || runtime.isClosingStarted() || !runtime.latchWrapUp()) {
            return;
        }
        log.info("Wrap-up window opened. sessionId={}", sessionId);
        if (runtime.holdPhase() == SessionRuntime.HoldPhase.COLLECTING && runtime.hasAskedQuestion()) {
            speakWrapUpReminder(sessionId, runtime);
        }
    }

    private void speakWrapUpReminder(String sessionId, SessionRuntime runtime) {
        if (runtime.isClosingStarted() || !runtime.markWrapUpReminderSpoken()) {
            return;
        }
        runtime.bumpSilenceGeneration();
        pinToAskedSlot(runtime);
        String turnId = idGenerator.turnId();
        publishAiState(sessionId, AiState.SPEAKING, turnId);
        PlanSlotView slot = runtime.getCurrentSlot();
        publishQuestion(sessionId, runtime, slot, TurnKind.QUESTION, LAST_QUESTION_EN, LAST_QUESTION_ZH,
                runtime.getFollowUpCount(), turnId);
        speak(sessionId, runtime, turnId, LAST_QUESTION_EN, SessionRuntime.PromptKind.WRAP_UP,
                () -> finishAiTurn(sessionId, runtime, turnId));
    }

    private void pinToAskedSlot(SessionRuntime runtime) {
        PlanSlotView slot = runtime.getCurrentSlot();
        if (slot != null) {
            runtime.setTotalSlots(slot.slotNo());
        }
    }

    private void finishAiTurn(String sessionId, SessionRuntime runtime, String turnId) {
        if (runtime.isClosingStarted()) {
            return;
        }
        if (runtime.isWrapUpLatched() && !runtime.wrapUpReminderSpoken() && runtime.hasAskedQuestion()) {
            speakWrapUpReminder(sessionId, runtime);
            return;
        }
        if (turnId != null && turnId.equals(runtime.getCurrentSpeechTurnId())) {
            runtime.setCurrentSpeechTurnId(null);
        }
        int roundNo = runtime.currentRoundNo();
        eventHub.publish(sessionId, ServerEvent.of(ServerEvent.TYPE_TURN_END, sessionId, turnId, roundNo,
                new EventPayloads.TurnEnd(turnId, ServerEvent.NEXT_ACTION_WAIT_USER)));
        eventHub.publish(sessionId, ServerEvent.of(ServerEvent.TYPE_AI_STATE, sessionId, turnId, roundNo,
                new EventPayloads.AiState(AiState.LISTENING.name(), turnId)));
        enterCollecting(sessionId, runtime);
    }

    private void publishQuestion(String sessionId, SessionRuntime runtime, PlanSlotView slot,
                                 TurnKind kind, String text, String referenceZh, int followUpCount, String turnId) {
        int slotNo = slot == null ? 0 : slot.slotNo();
        String questionType = slot == null || slot.questionType() == null
                ? null : slot.questionType().name();
        eventHub.publish(sessionId, ServerEvent.of(ServerEvent.TYPE_QUESTION, sessionId, turnId,
                runtime.currentRoundNo(), new EventPayloads.Question(slotNo, runtime.getTotalSlots(),
                        questionType, kind.name(), text, followUpCount, displayZh(referenceZh))));
    }

    private void publishAiState(String sessionId, AiState state, String turnId) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        Integer roundNo = runtime == null ? null : runtime.currentRoundNo();
        eventHub.publish(sessionId, ServerEvent.of(ServerEvent.TYPE_AI_STATE, sessionId, turnId, roundNo,
                new EventPayloads.AiState(state.name(), turnId)));
    }

    private void publishAiText(String sessionId, TurnKind kind, String text, String referenceZh, String turnId) {
        publishAiText(sessionId, kind, text, referenceZh, turnId, null, null);
    }

    private void publishAiText(String sessionId, TurnKind kind, String text, String referenceZh, String turnId,
                               Integer slotNo, Integer totalSlots) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        Integer roundNo = runtime == null ? null : runtime.currentRoundNo();
        eventHub.publish(sessionId, ServerEvent.of(ServerEvent.TYPE_AI_TEXT, sessionId, turnId, roundNo,
                new EventPayloads.AiText(kind.name(), text, true, displayZh(referenceZh), slotNo, totalSlots)));
    }

    private void publishError(String sessionId, String code, String message, boolean fatal, boolean retryable) {
        eventHub.publish(sessionId, ServerEvent.of(ServerEvent.TYPE_ERROR, sessionId, null, null,
                new EventPayloads.Error(code, message, fatal, retryable)));
    }

    private void publishFatalError(String sessionId, String code, String message) {
        publishError(sessionId, code, message, true, false);
    }

    private PlanSlotView slotFor(SessionRuntime runtime, TurnRegistry.TurnOutcome outcome) {
        PlanSlotView current = runtime.getCurrentSlot();
        if (current != null && current.slotNo() == outcome.slotNo()) {
            return current;
        }
        List<PlanSlotView> slots = runtime.getSlots();
        for (PlanSlotView slot : slots) {
            if (slot.slotNo() == outcome.slotNo()) {
                return slot;
            }
        }
        return current;
    }

    private void publishBootstrap(String sessionId) {
        SessionRuntime runtime = runtimeRegistry.getOrCreate(sessionId);
        SessionEntity session = sessionService.find(sessionId);
        if (session == null) {
            SpeechMode fallback = defaultMode();
            eventHub.publishSpeechMode(sessionId, fallback, REASON_SERVER_DEFAULT, fallback);
            publishFatalError(sessionId, "SESSION_NOT_FOUND", "Session not found");
            return;
        }
        SpeechMode fallback = defaultMode();
        SpeechMode requested = parseSpeechMode(session.getRequestedSpeechMode(), fallback);
        SpeechMode effective = parseSpeechMode(session.getEffectiveSpeechMode(), requested);
        String reason = session.getSpeechModeReason() == null ? REASON_REQUESTED : session.getSpeechModeReason();
        runtime.setRequestedMode(requested);
        runtime.setEffectiveMode(effective);
        runtime.setSpeechModeReason(reason);
        runtime.setLanguage(session.getLanguage());
        runtime.setJobTitle(session.getJobTitle());
        eventHub.publishSpeechMode(sessionId, effective, reason, requested);
        PlanStatus planStatus = parsePlanStatus(session.getPlanStatus());
        if (planStatus != null && planStatus != PlanStatus.GENERATING) {
            eventHub.publishPlanStatus(sessionId, planStatus, planStatusMessage(planStatus));
        }
    }

    private SpeechMode defaultMode() {
        SpeechMode mode = properties.speech().defaultMode();
        return mode == null ? SpeechMode.B1 : mode;
    }

    private static SpeechMode parseSpeechMode(String value, SpeechMode fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return SpeechMode.valueOf(value);
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }

    private static PlanStatus parsePlanStatus(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return PlanStatus.valueOf(value);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String planStatusMessage(PlanStatus status) {
        return switch (status) {
            case READY -> "Interview plan is ready";
            case FAILED -> "Plan generation failed";
            case INVALID_JOB -> "Job description is invalid";
            case GENERATING -> "Plan is being generated";
        };
    }

    private boolean extendInterview(String sessionId, SessionRuntime runtime) {
        if (runtime.isWrapUpLatched() || runtime.isClosingStarted()) {
            return false;
        }
        SessionEntity session = sessionService.find(sessionId);
        long duration = session == null || session.getDurationMs() == null || session.getDurationMs() <= 0
                ? properties.session().durationMs() : session.getDurationMs();
        int initial = session == null || session.getQuestionCount() == null || session.getQuestionCount() <= 0
                ? QuestionBudget.initialCount(duration, properties.plan().minQuestions(),
                properties.plan().questionSeconds())
                : session.getQuestionCount();
        int cap = QuestionBudget.maximumCount(duration, initial, properties.plan().minQuestionSeconds());
        if (runtime.getSlots().size() >= cap) {
            return false;
        }
        PlanSlotView slot = planService.appendNextSlot(sessionId);
        if (slot == null || slot.question() == null || slot.question().isBlank()) {
            return false;
        }
        List<PlanSlotView> slots = new ArrayList<>(runtime.getSlots());
        slots.add(slot);
        runtime.setSlots(slots);
        runtime.setTotalSlots(slots.size());
        runtime.setCurrentSlotIndex(slots.size() - 1);
        runtime.setFollowUpCount(slot.followUpCount());
        runtime.setOpenGap(slot.openGap());
        runtime.setCurrentQuestionText(slot.question());
        runtime.resetSlotAnswered();
        String turnId = idGenerator.turnId();
        publishAiState(sessionId, AiState.SPEAKING, turnId);
        publishQuestion(sessionId, runtime, slot, TurnKind.QUESTION, slot.question(),
                displayZh(slot.questionZh()), runtime.getFollowUpCount(), turnId);
        speak(sessionId, runtime, turnId, slot.question(), SessionRuntime.PromptKind.QUESTION,
                () -> finishAiTurn(sessionId, runtime, turnId));
        return true;
    }

    private static String buildOpeningText(String jobTitle, int totalSlots, boolean introductory) {
        String role = jobTitle == null || jobTitle.isBlank() ? "" : " for the " + jobTitle + " role";
        String text = "Welcome. Let's begin the interview" + role + ". I will ask you " + totalSlots
                + " questions. Please answer in English.";
        return introductory ? text + IntroPrompt.OPENING_CLAUSE : text;
    }

    private static String buildOpeningZh(String jobTitle, int totalSlots, boolean introductory) {
        String role = jobTitle == null || jobTitle.isBlank() ? "" : "，岗位是 " + jobTitle.trim();
        String text = "欢迎。面试现在开始" + role + "。我会问 " + totalSlots + " 个问题。请用英文回答。";
        return introductory ? text + IntroPrompt.OPENING_CLAUSE_ZH : text;
    }

    private static String displayZh(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /**
     * 每个会话一个语音通道监听器；回调线程不直接执行业务回合。
     */
    private final class SessionSpeechListener implements SpeechChannelListener {

        private final String sessionId;

        private SessionSpeechListener(String sessionId) {
            this.sessionId = sessionId;
        }

        @Override
        public void onModeChanged(SpeechMode mode, String reason) {
            // 同步更新运行时并发布 SPEECH_MODE，保证该帧先于 B1 重播的 TTS_BEGIN。
            applySpeechModeChange(sessionId, mode, reason);
            if (REASON_FALLBACK.equals(reason)) {
                executorRegistry.submit(sessionId, () -> recordSpeechFallback(sessionId));
            }
        }

        @Override
        public void onPartialTranscript(String text) {
            executorRegistry.submit(sessionId, () -> {
                try {
                    acceptTranscript(sessionId, text, null, false);
                } catch (RuntimeException ex) {
                    log.error("Partial transcript buffering failed. sessionId={}", sessionId, ex);
                }
            });
        }

        @Override
        public void onFinalTranscript(String text, TranscriptSource source) {
            executorRegistry.submit(sessionId, () -> {
                try {
                    acceptTranscript(sessionId, text, source, true);
                } catch (RuntimeException ex) {
                    log.error("Final transcript buffering failed. sessionId={}", sessionId, ex);
                }
            });
        }

        @Override
        public void onSpeechStarted() {
            SessionRuntime runtime = runtimeRegistry.get(sessionId);
            if (runtime != null) {
                runtime.noteUserSpeaking();
            }
            onBargeIn(sessionId, null);
            executorRegistry.submit(sessionId, () -> postponeCommitWhileUserSpeaks(sessionId));
        }

        @Override
        public void onSpeechPaused() {
            executorRegistry.submit(sessionId, () -> resumeCommitAfterUserPauses(sessionId));
        }

        @Override
        public void onUserContinued() {
            SessionRuntime runtime = runtimeRegistry.get(sessionId);
            if (runtime != null) {
                runtime.noteUserSpeaking();
            }
            executorRegistry.submit(sessionId, () -> postponeCommitWhileUserSpeaks(sessionId));
        }

        @Override
        public void onTtsBegin(String turnId, int totalChunks) {
            eventHub.publish(sessionId, ServerEvent.of(ServerEvent.TYPE_TTS_BEGIN, sessionId, turnId,
                    currentRoundNo(sessionId), new EventPayloads.TtsBegin(turnId,
                            EventPayloads.AUDIO_SAMPLE_RATE, EventPayloads.AUDIO_ENCODING, totalChunks)));
        }

        @Override
        public void onTtsChunk(String turnId, int seq, byte[] pcm16) {
            if (pcm16 == null || pcm16.length == 0) {
                return;
            }
            SessionRuntime runtime = runtimeRegistry.get(sessionId);
            if (runtime != null) {
                runtime.recordTtsChunk(turnId, seq);
            }
            eventHub.publishAudioChunk(sessionId, turnId, seq, pcm16);
        }

        @Override
        public void onTtsEnd(String turnId, boolean cancelled) {
            SessionRuntime runtime = runtimeRegistry.get(sessionId);
            int lastSeq = runtime == null ? -1 : runtime.lastTtsSeq(turnId);
            eventHub.publish(sessionId, ServerEvent.of(ServerEvent.TYPE_TTS_END, sessionId, turnId,
                    currentRoundNo(sessionId), new EventPayloads.TtsEnd(turnId, lastSeq, cancelled)));
            if (runtime == null) {
                return;
            }
            executorRegistry.submit(sessionId, () -> applyTtsEnd(sessionId, turnId, cancelled));
        }

        @Override
        public void onError(SpeechError error) {
            handleSpeechError(sessionId, error);
        }
    }

    /**
     * B2 降级回调：更新运行时模式并立即发布 SPEECH_MODE 帧，随后在会话串行队列中
     * 持久化 speechModeReason=fallback，避免与重播 TTS 顺序倒置。
     *
     * @param sessionId 会话 ID
     * @param mode      新生效模式
     * @param reason    变化原因
     */
    private void applySpeechModeChange(String sessionId, SpeechMode mode, String reason) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime == null || runtime.isClosingStarted()) {
            return;
        }
        SpeechMode requested = runtime.getRequestedMode() == null ? mode : runtime.getRequestedMode();
        if (runtime.getEffectiveMode() == mode && Objects.equals(runtime.getSpeechModeReason(), reason)) {
            return;
        }
        runtime.setEffectiveMode(mode);
        runtime.setSpeechModeReason(reason);
        eventHub.publishSpeechMode(sessionId, mode, reason, requested);
        log.info("Speech mode changed. sessionId={}, mode={}, reason={}, requested={}",
                sessionId, mode, reason, requested);
    }

    private void recordSpeechFallback(String sessionId) {
        try {
            sessionService.recordSpeechFallback(sessionId);
        } catch (RuntimeException ex) {
            log.error("Failed to persist speech fallback. sessionId={}", sessionId, ex);
        }
    }

    private void applyTtsEnd(String sessionId, String turnId, boolean cancelled) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime == null) {
            return;
        }
        if (turnId != null && turnId.equals(runtime.getCurrentSpeechTurnId())) {
            runtime.setCurrentSpeechTurnId(null);
        }
        if (!cancelled) {
            runtime.markPlaybackReady(turnId);
            return;
        }
        runtime.clearPlaybackReady(turnId);
        Runnable pending = runtime.takePendingSpeech(turnId);
        SessionRuntime.PromptKind kind = runtime.promptKind();
        if (kind == SessionRuntime.PromptKind.CLOSING) {
            if (pending != null) {
                runAfter(sessionId, pending);
            }
            return;
        }
        runtime.discardAnswer();
        runtime.clearPendingUserTurnId();
        if (kind == SessionRuntime.PromptKind.OPENING && pending != null) {
            runtime.deferOpening(pending);
        }
        listenAndCollect(sessionId, runtime, turnId);
    }

    /**
     * 页面把这一轮音频播完。同一 turnId 只执行一次挂起动作。
     *
     * @param sessionId 会话 ID
     * @param turnId    轮次
     */
    public void onPlaybackDone(String sessionId, String turnId) {
        if (turnId == null || turnId.isBlank()) {
            return;
        }
        executorRegistry.submit(sessionId, () -> applyPlaybackDone(sessionId, turnId));
    }

    private void applyPlaybackDone(String sessionId, String turnId) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime == null || !runtime.claimPlayback(turnId)) {
            return;
        }
        runtime.discardAnswer();
        runtime.clearPendingUserTurnId();
        Runnable pending = runtime.takePendingSpeech(turnId);
        if (pending != null) {
            runAfter(sessionId, pending);
        }
    }

    private void listenAndCollect(String sessionId, SessionRuntime runtime, String turnId) {
        int roundNo = runtime.currentRoundNo();
        eventHub.publish(sessionId, ServerEvent.of(ServerEvent.TYPE_TURN_END, sessionId, turnId, roundNo,
                new EventPayloads.TurnEnd(turnId, ServerEvent.NEXT_ACTION_WAIT_USER)));
        eventHub.publish(sessionId, ServerEvent.of(ServerEvent.TYPE_AI_STATE, sessionId, turnId, roundNo,
                new EventPayloads.AiState(AiState.LISTENING.name(), turnId)));
        enterCollecting(sessionId, runtime);
    }

    private void enterCollecting(String sessionId, SessionRuntime runtime) {
        runtime.beginCollecting();
        if (!runtime.hasUncommittedAnswer() && !runtime.hasDeferredOpening()) {
            if (runtime.isWrapUpLatched() && runtime.hasAskedQuestion() && !runtime.isClosingStarted()) {
                int generation = runtime.bumpSilenceGeneration();
                scheduleCommit(sessionId, generation);
            }
            return;
        }
        int generation = runtime.silenceGeneration();
        if (generation == 0) {
            generation = runtime.bumpSilenceGeneration();
        }
        if (runtime.silenceElapsed() && runtime.isCurrentGeneration(generation)) {
            int ready = generation;
            runAfter(sessionId, () -> commitAnswer(sessionId, ready));
            return;
        }
        scheduleCommit(sessionId, generation);
    }

    private void handleSpeechError(String sessionId, SpeechError error) {
        publishError(sessionId, error.code(), error.message(), error.fatal(), error.retryable());
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (error.fatal()) {
            sessionService.fail(sessionId);
            eventHub.closeSession(sessionId);
            return;
        }
        if (runtime == null) {
            return;
        }
        Runnable pending = runtime.takePendingSpeech(runtime.getCurrentSpeechTurnId());
        if (pending != null) {
            runAfter(sessionId, pending);
        }
    }

    private Integer currentRoundNo(String sessionId) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        return runtime == null ? null : runtime.currentRoundNo();
    }
}
