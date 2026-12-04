package com.demo.interview.realtime.session;

import com.demo.interview.common.type.FollowGap;
import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.plan.domain.PlanSlotView;
import com.demo.interview.speech.SpeechChannel;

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
    private volatile String language;
    private volatile String jobTitle;
    private volatile String candidateBrief;
    private volatile String roleSummary;
    private volatile boolean eventConnected;
    private volatile boolean audioConnected;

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
     * 登记一句话播报完成后的动作，供 TTS_END 触发。
     *
     * @param turnId 轮次
     * @param action 完成后动作
     */
    public void setPendingSpeech(String turnId, Runnable action) {
        synchronized (pendingSpeechLock) {
            pendingSpeechTurnId = turnId;
            pendingSpeechAction = action;
        }
    }

    /**
     * 取出并清除指定轮次的完成后动作。
     *
     * @param turnId 轮次；null 表示任意
     * @return 动作，不存在返回 null
     */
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
}
