package com.demo.interview.conversation;

import com.demo.interview.common.type.FollowDecision;
import com.demo.interview.common.type.FollowGap;
import com.demo.interview.common.type.TranscriptClassification;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * ClassificationPolicy 合同 4.3：澄清不计、count=2 切槽、quote 必须连续子串、第二次仅 openGap。
 */
class ClassificationPolicyTest {

    private final ClassificationPolicy policy = new ClassificationPolicy();

    private static final String ANSWER =
            "I led the migration of the billing service to Azure over six weeks with a team of four.";

    private static ClassificationPolicy.Decision decide(ClassificationPolicy policy,
                                                        TranscriptClassification classification,
                                                        FollowDecision decision, FollowGap gap,
                                                        String quote, int count, String openGap) {
        return policy.decide(classification, decision, gap, quote, ANSWER, count, openGap);
    }

    @Test
    void clarificationNeverCountsAsFollowUp() {
        ClassificationPolicy.Decision decision = decide(policy, TranscriptClassification.CLARIFICATION,
                FollowDecision.FOLLOW, FollowGap.ACTION, "migration", 0, null);
        assertThat(decision.action()).isEqualTo(ClassificationPolicy.Action.CLARIFICATION);
        assertThat(decision.gap()).isNull();
        assertThat(decision.quote()).isNull();
    }

    @Test
    void followUpRequiresQuoteContiguousInAnswer() {
        ClassificationPolicy.Decision bySubstring = decide(policy, TranscriptClassification.ANSWER,
                FollowDecision.FOLLOW, FollowGap.ACTION, "billing service to Azure", 0, null);
        assertThat(bySubstring.action()).isEqualTo(ClassificationPolicy.Action.FOLLOW_UP);
        assertThat(bySubstring.gap()).isEqualTo(FollowGap.ACTION);
        assertThat(bySubstring.quote()).isEqualTo("billing service to Azure");

        ClassificationPolicy.Decision wrongQuote = decide(policy, TranscriptClassification.ANSWER,
                FollowDecision.FOLLOW, FollowGap.ACTION, "migration billing Azure", 0, null);
        assertThat(wrongQuote.action()).isEqualTo(ClassificationPolicy.Action.COMPLETE_SLOT);
    }

    @Test
    void blankOrMissingQuoteCompletesSlot() {
        ClassificationPolicy.Decision blank = decide(policy, TranscriptClassification.ANSWER,
                FollowDecision.FOLLOW, FollowGap.OUTCOME, "  ", 0, null);
        assertThat(blank.action()).isEqualTo(ClassificationPolicy.Action.COMPLETE_SLOT);

        ClassificationPolicy.Decision missing = decide(policy, TranscriptClassification.ANSWER,
                FollowDecision.FOLLOW, FollowGap.OUTCOME, null, 0, null);
        assertThat(missing.action()).isEqualTo(ClassificationPolicy.Action.COMPLETE_SLOT);
    }

    @Test
    void followRequiresConcreteGap() {
        assertThat(decide(policy, TranscriptClassification.ANSWER, FollowDecision.FOLLOW,
                FollowGap.NONE, "migration", 0, null).action())
                .isEqualTo(ClassificationPolicy.Action.COMPLETE_SLOT);
        assertThat(decide(policy, TranscriptClassification.ANSWER, FollowDecision.FOLLOW,
                null, "migration", 0, null).action())
                .isEqualTo(ClassificationPolicy.Action.COMPLETE_SLOT);
    }

    @Test
    void nextDecisionCompletesSlot() {
        assertThat(decide(policy, TranscriptClassification.ANSWER, FollowDecision.NEXT,
                FollowGap.ACTION, "migration", 0, null).action())
                .isEqualTo(ClassificationPolicy.Action.COMPLETE_SLOT);
    }

    @Test
    void countTwoForcesSlotSwitch() {
        ClassificationPolicy.Decision decision = decide(policy, TranscriptClassification.ANSWER,
                FollowDecision.FOLLOW, FollowGap.EXAMPLE, "billing service", 2, "ACTION");
        assertThat(decision.action()).isEqualTo(ClassificationPolicy.Action.COMPLETE_SLOT);
        assertThat(decision.gap()).isEqualTo(FollowGap.EXAMPLE);
        assertThat(decision.quote()).isNull();
    }

    @Test
    void subsequentFollowUpMustUseTheSameOpenGap() {
        ClassificationPolicy.Decision sameGap = decide(policy, TranscriptClassification.ANSWER,
                FollowDecision.FOLLOW, FollowGap.ACTION, "billing service", 1, "ACTION");
        assertThat(sameGap.action()).isEqualTo(ClassificationPolicy.Action.FOLLOW_UP);

        ClassificationPolicy.Decision differentGap = decide(policy, TranscriptClassification.ANSWER,
                FollowDecision.FOLLOW, FollowGap.OUTCOME, "billing service", 1, "ACTION");
        assertThat(differentGap.action()).isEqualTo(ClassificationPolicy.Action.COMPLETE_SLOT);
    }

    @Test
    void openGapIsFreeWhenNullOrBlank() {
        assertThat(decide(policy, TranscriptClassification.ANSWER, FollowDecision.FOLLOW,
                FollowGap.OUTCOME, "billing service", 1, null).action())
                .isEqualTo(ClassificationPolicy.Action.FOLLOW_UP);
        assertThat(decide(policy, TranscriptClassification.ANSWER, FollowDecision.FOLLOW,
                FollowGap.OUTCOME, "billing service", 1, " ").action())
                .isEqualTo(ClassificationPolicy.Action.FOLLOW_UP);
    }

    @Test
    void nullClassificationIsRejected() {
        assertThatThrownBy(() -> decide(policy, null, FollowDecision.FOLLOW,
                FollowGap.ACTION, "migration", 0, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void offTargetGapIsStillAFollowableGap() {
        ClassificationPolicy.Decision decision = decide(policy, TranscriptClassification.ANSWER,
                FollowDecision.FOLLOW, FollowGap.OFF_TARGET, "billing service", 0, null);
        assertThat(decision.action()).isEqualTo(ClassificationPolicy.Action.FOLLOW_UP);
    }
}
