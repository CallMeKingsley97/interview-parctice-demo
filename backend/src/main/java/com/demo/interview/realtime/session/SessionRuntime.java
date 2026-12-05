package com.demo.interview.realtime.session;

import com.demo.interview.common.type.FollowGap;
import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.common.type.TranscriptSource;
import com.demo.interview.plan.domain.PlanSlotView;
import com.demo.interview.speech.SpeechChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * SessionRuntime 单场面试的进程内可变状态。
 *
 * <p>所有业务回合在 {@link SessionExecutorRegistry} 的会话串行队列中执行；
 * 跨线程只通过 volatile / Atomic* / 每会话集合交互，不存在全局业务锁。</p>
 */
public final class SessionRuntime {

    private final String sessionId;

    private final AtomicBoolean started = new AtomicBoolean(false);
    private final AtomicBoolean closingStarted = new AtomicBoolean(false);
    private final AtomicBoolean closingDone = new AtomicBoolean(false);
    private final AtomicBoolean wrapUpLatched = new AtomicBoolean(false);
    private final AtomicInteger roundNo = new AtomicInteger(0);
    private final AtomicReference<String> pendingUserTurnId = new AtomicReference<>();
    private final AtomicReference<String> currentSpeechTurnId = new AtomicReference<>();
    private final AtomicReference<SpeechChannel> speechChannel = new AtomicReference<>();
    private final Set<String> cancelledTurns = ConcurrentHashMap.newKeySet();
    private final java.util.concurrent.ConcurrentHashMap<String, Integer> ttsLastSeq =
            new java.util.concurrent.ConcurrentHashMap<>();

    private final Object pendingSpeechLock = new Object();
    private String pendingSpeechTurnId;
    private Runnable pendingSpeechAction;
    /** 未取消的 TTS_END 已到、还在等页面播完的轮次。 */
    private String playbackReadyTurnId;

    private volatile List<PlanSlotView> slots = List.of();
    private volatile int currentSlotIndex;
    private volatile int totalSlots;
    private volatile int followUpCount;
    private volatile String openGap;
    private volatile boolean slotAnswered;
    private volatile String currentQuestionText;
    private volatile String currentSpeechText;
    private volatile SpeechMode requestedMode;
    private volatile SpeechMode effectiveMode;
    private volatile String speechModeReason;
    private volatile String textModel = "local";
    private volatile String language;
    private volatile String jobTitle;
    private volatile String candidateBrief;
    private volatile String roleSummary;
    private volatile boolean eventConnected;
    private volatile boolean audioConnected;

    private final List<String> answerSegments = new ArrayList<>();
    private final List<String> sealedSegments = new ArrayList<>();
    private boolean awaitingFinal;
    private HoldPhase holdPhase = HoldPhase.IDLE;
    private PromptKind promptKind = PromptKind.NONE;
    private String openPartial;
    private int silenceGeneration;
    private int armedGeneration = -1;
    private boolean silenceElapsed;
    /** 候选人正在说这一小段。为 true 时到点的静音任务不能交卷。 */
    private volatile boolean userSpeaking;
    private Runnable deferredOpening;
    private boolean questionAsked;
    private boolean wrapUpReminderSpoken;
    private TranscriptSource answerSource;

    public SessionRuntime(String sessionId) {
        this.sessionId = sessionId;
    }

    public String sessionId() {
        return sessionId;
    }

    /**
     * 标记面试已开始；重复事件返回 false。
     *
     * @return 首次开始返回 true
     */
    public boolean markStarted() {
        return started.compareAndSet(false, true);
    }

    public boolean isStarted() {
        return started.get();
    }

    /**
     * 标记结束流程已请求；重复 end 返回 false。
     *
     * @return 首次请求返回 true
     */
    public boolean markClosingStarted() {
        return closingStarted.compareAndSet(false, true);
    }

    public boolean isClosingStarted() {
        return closingStarted.get();
    }

    /**
     * 标记 closing 已处理；重复事件返回 false。
     *
     * @return 首次处理返回 true
     */
    public boolean markClosingDone() {
        return closingDone.compareAndSet(false, true);
    }

    public boolean isClosingDone() {
        return closingDone.get();
    }

    public int nextRoundNo() {
        return roundNo.incrementAndGet();
    }

    public int currentRoundNo() {
        return roundNo.get();
    }

    public String getPendingUserTurnId() {
        return pendingUserTurnId.get();
    }

    public String getOrCreatePendingUserTurnId(java.util.function.Supplier<String> supplier) {
        String current = pendingUserTurnId.get();
        if (current != null) {
            return current;
        }
        String created = supplier.get();
        return pendingUserTurnId.compareAndSet(null, created) ? created : pendingUserTurnId.get();
    }

    public void clearPendingUserTurnId() {
        pendingUserTurnId.set(null);
    }

    public String getCurrentSpeechTurnId() {
        return currentSpeechTurnId.get();
    }

    public void setCurrentSpeechTurnId(String turnId) {
        currentSpeechTurnId.set(turnId);
    }

    public SpeechChannel getSpeechChannel() {
        return speechChannel.get();
    }

    public SpeechChannel setSpeechChannel(SpeechChannel channel) {
        return speechChannel.getAndSet(channel);
    }

    /**
     * 记录一轮 TTS 已发送的最大块序号。
     *
     * @param turnId 轮次
     * @param seq    块序号
     */
    public void recordTtsChunk(String turnId, int seq) {
        if (turnId != null) {
            ttsLastSeq.merge(turnId, seq, Math::max);
        }
    }

    /**
     * 一轮 TTS 最后一块序号。
     *
     * @param turnId 轮次
     * @return 最后序号；没有块返回 -1
     */
    public int lastTtsSeq(String turnId) {
        Integer last = turnId == null ? null : ttsLastSeq.get(turnId);
        return last == null ? -1 : last;
    }

    /**
     * 记录一次打断；同一 turn 只返回 true 一次。
     *
     * @param turnId 轮次
     * @return 首次打断返回 true
     */
    public boolean markBargeIn(String turnId) {
        return turnId != null && cancelledTurns.add(turnId);
    }

    public boolean isBargeIn(String turnId) {
        return turnId != null && cancelledTurns.contains(turnId);
    }

    /**
     * 登记一句话在页面播完后的动作。未取消的 TTS_END 只标记可确认，不执行它。
     *
     * @param turnId 轮次
     * @param action 播完后动作
     */
    public void setPendingSpeech(String turnId, Runnable action) {
        synchronized (pendingSpeechLock) {
            pendingSpeechTurnId = turnId;
            pendingSpeechAction = action;
            if (playbackReadyTurnId != null && !playbackReadyTurnId.equals(turnId)) {
                playbackReadyTurnId = null;
            }
        }
    }

    /**
     * 音频块已经发完，等待页面对这一轮发来播完确认。
     *
     * @param turnId 轮次
     */
    public void markPlaybackReady(String turnId) {
        synchronized (pendingSpeechLock) {
            if (turnId != null && turnId.equals(pendingSpeechTurnId)) {
                playbackReadyTurnId = turnId;
            }
        }
    }

    /**
     * 认领一次播完确认。同一轮只成功一次，且必须先 {@link #markPlaybackReady}。
     *
     * @param turnId 轮次
     * @return 首次认领返回 true
     */
    public boolean claimPlayback(String turnId) {
        synchronized (pendingSpeechLock) {
            if (turnId == null || !turnId.equals(playbackReadyTurnId)) {
                return false;
            }
            playbackReadyTurnId = null;
            return true;
        }
    }

    /**
     * 打断后不再接受这一轮的播完确认。
     *
     * @param turnId 轮次；null 表示清掉当前等待
     */
    public void clearPlaybackReady(String turnId) {
        synchronized (pendingSpeechLock) {
            if (turnId == null || turnId.equals(playbackReadyTurnId)) {
                playbackReadyTurnId = null;
            }
        }
    }

    /**
     * 取出并清除指定轮次的完成后动作。
     *
     * @param turnId 轮次；null 表示任意
     * @return 动作，不存在返回 null
     */
    /**
     * 页面可能还在播的那一轮。合成已经结束时 currentSpeechTurnId 会被清掉，打断仍要找到它。
     *
     * @return 轮次；没有等待中的播报则返回 null
     */
    public String awaitingPlaybackTurnId() {
        synchronized (pendingSpeechLock) {
            return pendingSpeechTurnId;
        }
    }

    public Runnable takePendingSpeech(String turnId) {
        synchronized (pendingSpeechLock) {
            if (pendingSpeechTurnId == null) {
                return null;
            }
            if (turnId != null && !turnId.equals(pendingSpeechTurnId)) {
                return null;
            }
            Runnable action = pendingSpeechAction;
            pendingSpeechTurnId = null;
            pendingSpeechAction = null;
            return action;
        }
    }

    public List<PlanSlotView> getSlots() {
        return slots;
    }

    public void setSlots(List<PlanSlotView> slots) {
        this.slots = List.copyOf(slots);
    }

    public int getCurrentSlotIndex() {
        return currentSlotIndex;
    }

    public void setCurrentSlotIndex(int currentSlotIndex) {
        this.currentSlotIndex = currentSlotIndex;
    }

    public PlanSlotView getCurrentSlot() {
        List<PlanSlotView> current = slots;
        int index = currentSlotIndex;
        return index >= 0 && index < current.size() ? current.get(index) : null;
    }

    public int getTotalSlots() {
        return totalSlots;
    }

    public void setTotalSlots(int totalSlots) {
        this.totalSlots = totalSlots;
    }

    public int getFollowUpCount() {
        return followUpCount;
    }

    public void setFollowUpCount(int followUpCount) {
        this.followUpCount = followUpCount;
    }

    /**
     * 追问成功后推进本地计数，首次写入 openGap。
     *
     * @param gap 本次缺口
     */
    public void incrementFollowUpCount(FollowGap gap) {
        this.followUpCount = this.followUpCount + 1;
        if (this.openGap == null && gap != null) {
            this.openGap = gap.name();
        }
    }

    public String getOpenGap() {
        return openGap;
    }

    public void setOpenGap(String openGap) {
        this.openGap = openGap;
    }

    public boolean isSlotAnswered() {
        return slotAnswered;
    }

    public void markSlotAnswered() {
        this.slotAnswered = true;
    }

    public void resetSlotAnswered() {
        this.slotAnswered = false;
    }

    public String getCurrentQuestionText() {
        return currentQuestionText;
    }

    public void setCurrentQuestionText(String currentQuestionText) {
        this.currentQuestionText = currentQuestionText;
    }

    public String getCurrentSpeechText() {
        return currentSpeechText;
    }

    public void setCurrentSpeechText(String currentSpeechText) {
        this.currentSpeechText = currentSpeechText;
    }

    public SpeechMode getRequestedMode() {
        return requestedMode;
    }

    public void setRequestedMode(SpeechMode requestedMode) {
        this.requestedMode = requestedMode;
    }

    public SpeechMode getEffectiveMode() {
        return effectiveMode;
    }

    public void setEffectiveMode(SpeechMode effectiveMode) {
        this.effectiveMode = effectiveMode;
    }

    public String getSpeechModeReason() {
        return speechModeReason;
    }

    public void setSpeechModeReason(String speechModeReason) {
        this.speechModeReason = speechModeReason;
    }

    public String getTextModel() {
        return textModel == null || textModel.isBlank() ? "local" : textModel;
    }

    public void setTextModel(String textModel) {
        this.textModel = textModel;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public String getJobTitle() {
        return jobTitle;
    }

    public void setJobTitle(String jobTitle) {
        this.jobTitle = jobTitle;
    }

    public String getCandidateBrief() {
        return candidateBrief;
    }

    public void setCandidateBrief(String candidateBrief) {
        this.candidateBrief = candidateBrief;
    }

    public String getRoleSummary() {
        return roleSummary;
    }

    public void setRoleSummary(String roleSummary) {
        this.roleSummary = roleSummary;
    }

    public boolean isEventConnected() {
        return eventConnected;
    }

    public void setEventConnected(boolean eventConnected) {
        this.eventConnected = eventConnected;
    }

    public boolean isAudioConnected() {
        return audioConnected;
    }

    public void setAudioConnected(boolean audioConnected) {
        this.audioConnected = audioConnected;
    }

    public HoldPhase holdPhase() {
        return holdPhase;
    }

    public PromptKind promptKind() {
        return promptKind;
    }

    /**
     * 开始念开场、主问题、追问、澄清或收尾。
     *
     * @param kind 这一句的角色
     */
    public void beginPrompting(PromptKind kind) {
        this.holdPhase = HoldPhase.PROMPTING;
        this.promptKind = kind == null ? PromptKind.NONE : kind;
    }

    /** 进入听这一题。槽号和题目原文保持不变。 */
    public void beginCollecting() {
        this.holdPhase = HoldPhase.COLLECTING;
    }

    public boolean hasAskedQuestion() {
        return questionAsked;
    }

    /** 主问题已经开始念。开场打断期间收集到的话不能当成回答。 */
    public void markQuestionAsked() {
        this.questionAsked = true;
    }

    /**
     * 进入收尾窗口。只成功一次。
     *
     * @return 首次进入返回 true
     */
    public boolean latchWrapUp() {
        return wrapUpLatched.compareAndSet(false, true);
    }

    public boolean isWrapUpLatched() {
        return wrapUpLatched.get();
    }

    /**
     * 最后一题的提醒只说一次。
     *
     * @return 这次可以说时返回 true
     */
    public boolean markWrapUpReminderSpoken() {
        if (wrapUpReminderSpoken) {
            return false;
        }
        wrapUpReminderSpoken = true;
        return true;
    }

    public boolean wrapUpReminderSpoken() {
        return wrapUpReminderSpoken;
    }

    /**
     * 记下开场被打断后要推迟的「念第一题」。
     *
     * @param action 静音到期且主问题还没念过时执行
     */
    public void deferOpening(Runnable action) {
        this.deferredOpening = action;
    }

    public boolean hasDeferredOpening() {
        return deferredOpening != null;
    }

    /**
     * 取出并清除推迟的开场后续动作。只成功一次。
     *
     * @return 动作；没有则返回 null
     */
    public Runnable takeDeferredOpening() {
        Runnable action = deferredOpening;
        deferredOpening = null;
        return action;
    }

    /**
     * 用识别器当前整句假设替换开口片段。识别器每次 partial 都是全文，不能逐次拼接。
     *
     * @param text 当前假设
     * @return 新的静音代次
     */
    public int notePartial(String text) {
        awaitingFinal = false;
        openPartial = text == null ? "" : text.trim();
        silenceElapsed = false;
        return ++silenceGeneration;
    }

    /**
     * 把一句定稿收进回答缓冲。定稿替换尚未落段的 partial，避免同一句出现两次。
     *
     * @param text 定稿
     * @return 新的静音代次
     */
    public int noteFinal(String text) {
        awaitingFinal = false;
        openPartial = null;
        silenceElapsed = false;
        if (text != null && !text.isBlank()) {
            answerSegments.add(text.trim());
        }
        return ++silenceGeneration;
    }

    public void noteAnswerSource(TranscriptSource source) {
        if (source != null) {
            this.answerSource = source;
        }
    }

    public TranscriptSource takeAnswerSource() {
        TranscriptSource source = answerSource;
        answerSource = null;
        return source;
    }

    public int silenceGeneration() {
        return silenceGeneration;
    }

    public boolean isCurrentGeneration(int generation) {
        return generation == silenceGeneration;
    }

    /**
     * 占用这一代静音计时。成功后再有人用同一代次提交会失败。
     *
     * @param generation 预约时的代次
     * @return 仍是当前代次时返回 true
     */
    public boolean claimGeneration(int generation) {
        if (generation != silenceGeneration) {
            return false;
        }
        silenceGeneration++;
        silenceElapsed = false;
        if (armedGeneration == generation) {
            armedGeneration = -1;
        }
        return true;
    }

    /**
     * 给还没有转写的推迟开场分配一代计时。
     *
     * @return 新代次
     */
    public int bumpSilenceGeneration() {
        silenceElapsed = false;
        return ++silenceGeneration;
    }

    /**
     * 登记这一代已经排了静音任务。同一代次重复登记返回 false。
     *
     * @param generation 代次
     * @return 首次登记返回 true
     */
    public boolean armSilence(int generation) {
        if (armedGeneration == generation) {
            return false;
        }
        armedGeneration = generation;
        return true;
    }

    /**
     * 这一代静音任务已经触发或被替换时清掉登记。
     *
     * @param generation 代次
     */
    public void disarmSilence(int generation) {
        if (armedGeneration == generation) {
            armedGeneration = -1;
        }
    }

    public void markSilenceElapsed(int generation) {
        if (generation == silenceGeneration) {
            silenceElapsed = true;
        }
    }

    public boolean silenceElapsed() {
        return silenceElapsed;
    }

    /**
     * 候选人又开口了。交卷任务要先看这个标记，不能在话说到一半时判完。
     */
    public void noteUserSpeaking() {
        userSpeaking = true;
    }

    /**
     * 这一小段已经停住。
     */
    public void noteUserPaused() {
        userSpeaking = false;
    }

    public boolean isUserSpeaking() {
        return userSpeaking;
    }

    public boolean hasUncommittedAnswer() {
        return !answerSegments.isEmpty() || (openPartial != null && !openPartial.isBlank());
    }

    /**
     * 拼出当前题已收集的全文并清空缓冲。
     *
     * @return 全文；什么都没有时返回 null
     */
    /**
     * 当前题已经听到的全文，不清空缓冲。页面用它立刻显示，不等静音交卷。
     *
     * @return 全文；什么都没有时返回 null
     */
    public String previewAnswer() {
        StringBuilder joined = new StringBuilder();
        for (String segment : answerSegments) {
            appendPiece(joined, segment);
        }
        appendPiece(joined, openPartial);
        return joined.isEmpty() ? null : joined.toString();
    }

    private static void appendPiece(StringBuilder joined, String piece) {
        if (piece == null || piece.isBlank()) {
            return;
        }
        if (!joined.isEmpty()) {
            joined.append(' ');
        }
        joined.append(piece.trim());
    }

    public String takeAnswer() {
        sealCurrent();
        awaitingFinal = false;
        if (openPartial != null && !openPartial.isBlank()) {
            answerSegments.add(openPartial.trim());
            openPartial = null;
        }
        if (answerSegments.isEmpty()) {
            return null;
        }
        String joined = String.join(" ", answerSegments);
        answerSegments.clear();
        return joined;
    }

    /** 丢掉当前题缓冲。开场打断的那一轮不入库。 */
    public void discardAnswer() {
        sealCurrent();
        awaitingFinal = false;
        answerSegments.clear();
        openPartial = null;
        answerSource = null;
        silenceElapsed = false;
        silenceGeneration++;
        armedGeneration = -1;
    }

    /**
     * 缓冲里只有临时字幕、还没有定稿。第一次静音先再等一轮。
     *
     * @return 这次还不能交卷时返回 true
     */
    public boolean deferPartialCommit() {
        if (!answerSegments.isEmpty() || openPartial == null || openPartial.isBlank()) {
            awaitingFinal = false;
            return false;
        }
        if (!awaitingFinal) {
            awaitingFinal = true;
            return true;
        }
        awaitingFinal = false;
        return false;
    }

    /**
     * 迟到定稿是否和刚交卷或刚丢弃的某一段重合。
     *
     * @param text 新到的转写
     * @return 应该丢掉时返回 true
     */
    public boolean overlapsSealed(String text) {
        String incoming = normalize(text);
        if (incoming.isEmpty()) {
            return false;
        }
        for (String sealed : sealedSegments) {
            if (incoming.equals(sealed)) {
                return true;
            }
            String shorter = incoming.length() <= sealed.length() ? incoming : sealed;
            String longer = incoming.length() <= sealed.length() ? sealed : incoming;
            if (longer.contains(shorter) && shorter.length() * 10 >= longer.length() * 8) {
                return true;
            }
        }
        return false;
    }

    /**
     * 新转写如果以前一段已交卷原文开头，只留下多出来的词。没有新词时返回 null。
     *
     * @param text 新到的转写
     * @return 去掉已交卷前缀后的文本；应整段丢掉时返回 null
     */
    public String withoutSealedPrefix(String text) {
        String incoming = normalize(text);
        if (incoming.isEmpty()) {
            return null;
        }
        String matched = null;
        for (String sealed : sealedSegments) {
            if (incoming.equals(sealed)) {
                return null;
            }
            if (incoming.startsWith(sealed + " ")
                    && (matched == null || sealed.length() > matched.length())) {
                matched = sealed;
            }
        }
        if (matched == null) {
            return incoming;
        }
        String tail = incoming.substring(matched.length()).trim();
        return tail.isEmpty() ? null : tail;
    }

    private void sealCurrent() {
        List<String> next = new ArrayList<>();
        for (String segment : answerSegments) {
            String normalized = normalize(segment);
            if (!normalized.isEmpty()) {
                next.add(normalized);
            }
        }
        if (openPartial != null) {
            String normalized = normalize(openPartial);
            if (!normalized.isEmpty()) {
                next.add(normalized);
            }
        }
        if (next.isEmpty()) {
            return;
        }
        sealedSegments.clear();
        sealedSegments.addAll(next);
    }

    private static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return value.trim().replaceAll("\\s+", " ");
    }

    /** 当前题锁阶段。 */
    public enum HoldPhase {
        IDLE,
        PROMPTING,
        COLLECTING
    }

    /** 正在念的那一句扮演什么角色。打断时用它决定后续动作。 */
    public enum PromptKind {
        NONE,
        OPENING,
        QUESTION,
        FOLLOW_UP,
        CLARIFICATION,
        CLOSING,
        WRAP_UP
    }
}
