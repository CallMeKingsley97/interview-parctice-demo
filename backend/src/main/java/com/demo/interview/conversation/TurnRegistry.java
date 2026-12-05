package com.demo.interview.conversation;

import com.demo.interview.common.type.FollowGap;
import com.demo.interview.common.type.TranscriptClassification;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

/**
 * TurnRegistry 按 sessionId + turnId 缓存已处理的分类/追问结果，保证同一轮重放无副作用。
 */
@Component
public class TurnRegistry {

    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();

    /**
     * 标记轮次开始处理。
     *
     * @param sessionId 会话 ID
     * @param turnId    轮次 ID
     * @return 首次处理返回 true；重复返回 false
     */
    public boolean begin(String sessionId, String turnId) {
        return entries.putIfAbsent(key(sessionId, turnId), new Entry()) == null;
    }

    /**
     * 查询已记录结果。
     *
     * @param sessionId 会话 ID
     * @param turnId    轮次 ID
     * @return 结果；未处理或仍在处理返回 null
     */
    public TurnOutcome completed(String sessionId, String turnId) {
        Entry entry = entries.get(key(sessionId, turnId));
        return entry == null ? null : entry.outcome;
    }

    /**
     * 记录轮次结果。
     *
     * @param sessionId 会话 ID
     * @param turnId    轮次 ID
     * @param outcome   结果
     */
    public void complete(String sessionId, String turnId, TurnOutcome outcome) {
        Entry entry = entries.get(key(sessionId, turnId));
        if (entry != null) {
            entry.outcome = outcome;
        }
    }

    /**
     * 会话结束后清理。
     *
     * @param sessionId 会话 ID
     */
    public void clear(String sessionId) {
        String prefix = sessionId + '|';
        entries.keySet().removeIf(key -> key.startsWith(prefix));
    }

    private static String key(String sessionId, String turnId) {
        return sessionId + '|' + turnId;
    }

    private static final class Entry {
        private volatile TurnOutcome outcome;
    }

    /**
     * 单轮处理结果。
     *
     * @param kind           结果类型
     * @param classification 分类
     * @param gap            缺口
     * @param promptText     需要播报的文本
     * @param referenceZh    给候选人看的中文参考，可为 null
     * @param slotNo         当前槽号
     * @param totalSlots     总槽数
     * @param questionType   当前题型
     * @param followUpCount  当前追问次数
     * @param slotCompleted  是否完成了一个 slot
     */
    public record TurnOutcome(Kind kind, TranscriptClassification classification, FollowGap gap,
                              String promptText, String referenceZh, int slotNo, int totalSlots, String questionType,
                              int followUpCount, boolean slotCompleted) {

        public static TurnOutcome ignored() {
            return new TurnOutcome(Kind.IGNORED, null, null, null, null, 0, 0, null, 0, false);
        }

        public static TurnOutcome error() {
            return new TurnOutcome(Kind.ERROR, null, null, null, null, 0, 0, null, 0, false);
        }

        /**
         * 分类失败：不推进槽位，把固定的重说提示交给编排器念出来。
         *
         * @param text        英文口播
         * @param referenceZh 中文参考
         * @return 重说结果
         */
        public static TurnOutcome repeat(String text, String referenceZh) {
            return new TurnOutcome(Kind.REPEAT, null, null, text, referenceZh, 0, 0, null, 0, false);
        }

        public static TurnOutcome clarification(String text, int slotNo, int totalSlots,
                                                String questionType, int followUpCount) {
            return clarification(text, null, slotNo, totalSlots, questionType, followUpCount);
        }

        public static TurnOutcome clarification(String text, String referenceZh, int slotNo, int totalSlots,
                                                String questionType, int followUpCount) {
            return new TurnOutcome(Kind.CLARIFICATION, TranscriptClassification.CLARIFICATION, null,
                    text, referenceZh, slotNo, totalSlots, questionType, followUpCount, false);
        }

        public static TurnOutcome followUp(String text, int slotNo, int totalSlots,
                                           String questionType, int followUpCount, FollowGap gap) {
            return followUp(text, null, slotNo, totalSlots, questionType, followUpCount, gap);
        }

        public static TurnOutcome followUp(String text, String referenceZh, int slotNo, int totalSlots,
                                           String questionType, int followUpCount, FollowGap gap) {
            return new TurnOutcome(Kind.FOLLOW_UP, TranscriptClassification.ANSWER, gap,
                    text, referenceZh, slotNo, totalSlots, questionType, followUpCount, false);
        }

        public static TurnOutcome nextQuestion(String text, int slotNo, int totalSlots,
                                               String questionType) {
            return nextQuestion(text, null, slotNo, totalSlots, questionType);
        }

        public static TurnOutcome nextQuestion(String text, String referenceZh, int slotNo, int totalSlots,
                                               String questionType) {
            return new TurnOutcome(Kind.NEXT_QUESTION, TranscriptClassification.ANSWER, null,
                    text, referenceZh, slotNo, totalSlots, questionType, 0, true);
        }

        public static TurnOutcome ending(int slotNo, int totalSlots, String questionType) {
            return new TurnOutcome(Kind.ENDING, TranscriptClassification.ANSWER, null,
                    null, null, slotNo, totalSlots, questionType, 0, true);
        }
    }

    /** 单轮结果类型。 */
    public enum Kind {
        CLARIFICATION,
        FOLLOW_UP,
        NEXT_QUESTION,
        ENDING,
        ERROR,
        REPEAT,
        IGNORED
    }
}
