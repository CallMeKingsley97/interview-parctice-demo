package com.demo.interview.session;

import com.demo.interview.common.error.ApiException;
import com.demo.interview.plan.service.QuestionBudget;
import com.demo.interview.session.service.SessionDuration;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 设置页手填 1 到 60 分钟。缺省仍是配置里的 15 分钟。
 */
class SessionDurationTest {

    private static final long DEFAULT_MS = 900_000L;

    @Test
    void omittedMinutesKeepTheConfiguredDefault() {
        assertThat(SessionDuration.resolveMillis(null, DEFAULT_MS)).isEqualTo(900_000L);
        assertThat(QuestionBudget.initialCount(900_000L, 6, 90)).isEqualTo(10);
    }

    @Test
    void allowedMinutesBecomeMillisAndQuestionCounts() {
        assertThat(SessionDuration.resolveMillis(10, DEFAULT_MS)).isEqualTo(600_000L);
        assertThat(QuestionBudget.initialCount(600_000L, 6, 90)).isEqualTo(6);
        assertThat(QuestionBudget.maximumCount(600_000L, 6, 40)).isEqualTo(15);

        assertThat(SessionDuration.resolveMillis(15, DEFAULT_MS)).isEqualTo(900_000L);
        assertThat(QuestionBudget.initialCount(900_000L, 6, 90)).isEqualTo(10);

        assertThat(SessionDuration.resolveMillis(20, DEFAULT_MS)).isEqualTo(1_200_000L);
        assertThat(QuestionBudget.initialCount(1_200_000L, 6, 90)).isEqualTo(13);
        assertThat(QuestionBudget.maximumCount(1_200_000L, 13, 40)).isEqualTo(30);

        assertThat(SessionDuration.resolveMillis(30, DEFAULT_MS)).isEqualTo(1_800_000L);
        assertThat(QuestionBudget.initialCount(1_800_000L, 6, 90)).isEqualTo(20);
        assertThat(QuestionBudget.maximumCount(1_800_000L, 20, 40)).isEqualTo(45);

        assertThat(SessionDuration.resolveMillis(12, DEFAULT_MS)).isEqualTo(720_000L);
        assertThat(QuestionBudget.initialCount(720_000L, 6, 90)).isEqualTo(8);
        assertThat(SessionDuration.resolveMillis(3, DEFAULT_MS)).isEqualTo(180_000L);
        assertThat(QuestionBudget.initialCount(180_000L, 6, 90)).isEqualTo(2);
        assertThat(SessionDuration.resolveMillis(1, DEFAULT_MS)).isEqualTo(60_000L);
        assertThat(QuestionBudget.initialCount(60_000L, 6, 90)).isEqualTo(1);
        assertThat(SessionDuration.resolveMillis(60, DEFAULT_MS)).isEqualTo(3_600_000L);
    }

    @Test
    void otherMinutesAreRejected() {
        assertThatThrownBy(() -> SessionDuration.resolveMillis(0, DEFAULT_MS))
                .isInstanceOf(ApiException.class)
                .hasMessage("durationMinutes must be a whole number from 1 to 60");
        assertThatThrownBy(() -> SessionDuration.resolveMillis(61, DEFAULT_MS))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> SessionDuration.resolveMillis(-15, DEFAULT_MS))
                .isInstanceOf(ApiException.class);
    }
}
