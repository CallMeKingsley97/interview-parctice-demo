package com.demo.interview.plan;

import com.demo.interview.common.type.QuestionType;
import com.demo.interview.plan.service.SlotPlanner;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SlotPlanner 合同 4.5：五种题型组合 + 默认 4 槽的纯文本排槽。
 */
class SlotPlannerTest {

    @Test
    void introductoryOnlyFillsEverySlot() {
        List<QuestionType> slots = SlotPlanner.plan(EnumSet.of(QuestionType.INTRODUCTORY), 4);
        assertThat(slots).containsExactly(
                QuestionType.INTRODUCTORY, QuestionType.INTRODUCTORY,
                QuestionType.INTRODUCTORY, QuestionType.INTRODUCTORY);
    }

    @Test
    void behaviouralOnlyFillsEverySlot() {
        List<QuestionType> slots = SlotPlanner.plan(EnumSet.of(QuestionType.BEHAVIOURAL), 4);
        assertThat(slots).containsExactly(
                QuestionType.BEHAVIOURAL, QuestionType.BEHAVIOURAL,
                QuestionType.BEHAVIOURAL, QuestionType.BEHAVIOURAL);
    }

    @Test
    void technicalOnlyFillsEverySlot() {
        List<QuestionType> slots = SlotPlanner.plan(EnumSet.of(QuestionType.TECHNICAL), 4);
        assertThat(slots).containsExactly(
                QuestionType.TECHNICAL, QuestionType.TECHNICAL,
                QuestionType.TECHNICAL, QuestionType.TECHNICAL);
    }

    @Test
    void introductoryThenBehavioural() {
        List<QuestionType> slots = SlotPlanner.plan(
                EnumSet.of(QuestionType.INTRODUCTORY, QuestionType.BEHAVIOURAL), 4);
        assertThat(slots).containsExactly(
                QuestionType.INTRODUCTORY, QuestionType.BEHAVIOURAL,
                QuestionType.BEHAVIOURAL, QuestionType.BEHAVIOURAL);
    }

    @Test
    void introductoryThenTechnical() {
        List<QuestionType> slots = SlotPlanner.plan(
                EnumSet.of(QuestionType.INTRODUCTORY, QuestionType.TECHNICAL), 4);
        assertThat(slots).containsExactly(
                QuestionType.INTRODUCTORY, QuestionType.TECHNICAL,
                QuestionType.TECHNICAL, QuestionType.TECHNICAL);
    }

    @Test
    void behaviouralAndTechnicalSplitEvenlyWithBehaviouralFirst() {
        List<QuestionType> slots = SlotPlanner.plan(
                EnumSet.of(QuestionType.BEHAVIOURAL, QuestionType.TECHNICAL), 4);
        assertThat(slots).containsExactly(
                QuestionType.BEHAVIOURAL, QuestionType.BEHAVIOURAL,
                QuestionType.TECHNICAL, QuestionType.TECHNICAL);
    }

    @Test
    void allThreeTypesStartWithIntroductoryThenSplitRemainder() {
        Set<QuestionType> all = EnumSet.allOf(QuestionType.class);
        List<QuestionType> slots = SlotPlanner.plan(all, 4);
        assertThat(slots).hasSize(4);
        assertThat(slots.get(0)).isEqualTo(QuestionType.INTRODUCTORY);
        assertThat(slots.subList(1, 4)).containsExactly(
                QuestionType.BEHAVIOURAL, QuestionType.BEHAVIOURAL, QuestionType.TECHNICAL);
    }

    @Test
    void oddRemainderGivesBehaviouralTheExtraSlot() {
        List<QuestionType> slots = SlotPlanner.plan(
                EnumSet.of(QuestionType.BEHAVIOURAL, QuestionType.TECHNICAL), 3);
        assertThat(slots).containsExactly(
                QuestionType.BEHAVIOURAL, QuestionType.BEHAVIOURAL, QuestionType.TECHNICAL);
    }

    @Test
    void emptySelectionProducesNoSlots() {
        assertThat(SlotPlanner.plan(EnumSet.noneOf(QuestionType.class), 4)).isEmpty();
        assertThat(SlotPlanner.plan(null, 4)).isEmpty();
    }

    @Test
    void nonPositiveCountProducesNoSlots() {
        assertThat(SlotPlanner.plan(EnumSet.of(QuestionType.TECHNICAL), 0)).isEmpty();
        assertThat(SlotPlanner.plan(EnumSet.of(QuestionType.TECHNICAL), -1)).isEmpty();
    }

    @Test
    void introductoryWithCountOneOnlyProducesIntroductory() {
        assertThat(SlotPlanner.plan(EnumSet.of(QuestionType.INTRODUCTORY), 1))
                .containsExactly(QuestionType.INTRODUCTORY);
    }
}
