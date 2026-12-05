package com.demo.interview.plan;

import com.demo.interview.plan.service.QuestionBudget;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 15 分钟按每题 90 秒得到 10 道，按每题至少 40 秒得到上限 22 道。
 */
class QuestionBudgetTest {

    @Test
    void fifteenMinutesPlansTenAndCapsAtTwentyTwo() {
        assertThat(QuestionBudget.initialCount(900_000, 6, 90)).isEqualTo(10);
        assertThat(QuestionBudget.maximumCount(900_000, 10, 40)).isEqualTo(22);
    }

    @Test
    void shortSessionFollowsDuration() {
        assertThat(QuestionBudget.initialCount(180_000, 6, 90)).isEqualTo(2);
        assertThat(QuestionBudget.initialCount(60_000, 6, 90)).isEqualTo(1);
        assertThat(QuestionBudget.maximumCount(180_000, 2, 40)).isEqualTo(4);
        assertThat(QuestionBudget.maximumCount(60_000, 1, 40)).isEqualTo(1);
    }
}
