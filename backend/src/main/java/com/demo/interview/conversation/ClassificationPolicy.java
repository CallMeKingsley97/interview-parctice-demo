package com.demo.interview.conversation;

import com.demo.interview.common.type.FollowDecision;
import com.demo.interview.common.type.FollowGap;
import com.demo.interview.common.type.TranscriptClassification;
import org.springframework.stereotype.Component;

/**
 * ClassificationPolicy 合同 4.3 的追问资格判定（纯函数，无副作用）。
 *
 * <p>只有同时满足 FOLLOW、缺口属于四种有效缺口、quote 为本轮定稿连续子串，
 * 且第二次追问 gap 等于 openGap 时才允许调用追问 Agent。</p>
 */
@Component
public class ClassificationPolicy {

    /** 每个 slot 最多追问次数。 */
    public static final int MAX_FOLLOW_UPS = 2;

    /**
     * 判定动作。
     *
     * @param classification 分类
     * @param followDecision 追问决策
     * @param gap            缺口
     * @param quote          原话引用
     * @param answerText     本轮定稿全文
     * @param followUpCount  当前已追问次数
     * @param openGap        当前槽已记录缺口
     * @return 判定结果
     */
    public Decision decide(TranscriptClassification classification, FollowDecision followDecision,
                           FollowGap gap, String quote, String answerText,
                           int followUpCount, String openGap) {
        if (classification == null) {
            throw new IllegalArgumentException("classification is required");
        }
        if (classification == TranscriptClassification.CLARIFICATION) {
            return new Decision(Action.CLARIFICATION, classification, null, null);
        }
        if (followUpCount >= MAX_FOLLOW_UPS) {
            return complete(classification, gap);
        }
        if (followDecision != FollowDecision.FOLLOW) {
            return complete(classification, gap);
        }
        if (gap == null || gap == FollowGap.NONE) {
            return complete(classification, gap);
        }
        if (quote == null || quote.isBlank() || answerText == null || !answerText.contains(quote)) {
            return complete(classification, gap);
        }
        if (openGap != null && !openGap.isBlank() && !openGap.equals(gap.name())) {
            return complete(classification, gap);
        }
        return new Decision(Action.FOLLOW_UP, classification, gap, quote);
    }

    private static Decision complete(TranscriptClassification classification, FollowGap gap) {
        return new Decision(Action.COMPLETE_SLOT, classification, gap, null);
    }

    /**
     * 判定结果。
     *
     * @param action         动作
     * @param classification 分类
     * @param gap            缺口
     * @param quote          有效原话引用
     */
    public record Decision(Action action, TranscriptClassification classification,
                           FollowGap gap, String quote) {
    }

    /** 判定动作。 */
    public enum Action {
        CLARIFICATION,
        FOLLOW_UP,
        COMPLETE_SLOT
    }
}
