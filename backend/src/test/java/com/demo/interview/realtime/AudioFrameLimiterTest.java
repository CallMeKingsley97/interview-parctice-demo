package com.demo.interview.realtime;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.realtime.audio.AudioFrameLimiter;
import com.demo.interview.support.TestProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AudioFrameLimiter 每会话令牌桶：默认 25 帧/s、突发 50 帧、会话隔离、清理。
 */
class AudioFrameLimiterTest {

    private static AudioFrameLimiter limiter(int fps, int burst) {
        InterviewProperties props = TestProperties.withCapacity(TestProperties.defaults(),
                new InterviewProperties.Capacity(128, fps, burst));
        return new AudioFrameLimiter(props);
    }

    @Test
    void burstOfFiftyFramesIsAcceptedImmediately() {
        AudioFrameLimiter limiter = limiter(25, 50);
        for (int i = 0; i < 50; i++) {
            assertThat(limiter.tryAcquire("ses_a")).as("frame %d", i).isTrue();
        }
        assertThat(limiter.tryAcquire("ses_a")).isFalse();
        assertThat(limiter.acceptedCount("ses_a")).isEqualTo(50);
        assertThat(limiter.droppedCount("ses_a")).isEqualTo(1);
    }

    @Test
    void bucketsAreIsolatedPerSession() {
        AudioFrameLimiter limiter = limiter(25, 2);
        assertThat(limiter.tryAcquire("ses_a")).isTrue();
        assertThat(limiter.tryAcquire("ses_a")).isTrue();
        assertThat(limiter.tryAcquire("ses_a")).isFalse();
        // 另一个会话仍有完整额度。
        assertThat(limiter.tryAcquire("ses_b")).isTrue();
        assertThat(limiter.tryAcquire("ses_b")).isTrue();
        assertThat(limiter.acceptedCount("ses_b")).isEqualTo(2);
        assertThat(limiter.droppedCount("ses_b")).isZero();
    }

    @Test
    void invalidFramesAreCountedSeparately() {
        AudioFrameLimiter limiter = limiter(25, 10);
        limiter.recordInvalid("ses_a");
        limiter.recordInvalid("ses_a");
        assertThat(limiter.invalidCount("ses_a")).isEqualTo(2);
        assertThat(limiter.acceptedCount("ses_a")).isZero();
        assertThat(limiter.tryAcquire("ses_a")).isTrue();
    }

    @Test
    void cleanupRemovesBucketState() {
        AudioFrameLimiter limiter = limiter(25, 5);
        limiter.tryAcquire("ses_a");
        limiter.cleanup("ses_a");
        assertThat(limiter.acceptedCount("ses_a")).isZero();
        assertThat(limiter.droppedCount("ses_a")).isZero();
        assertThat(limiter.invalidCount("ses_a")).isZero();
    }

    @Test
    void unknownSessionCountsAreZero() {
        AudioFrameLimiter limiter = limiter(25, 5);
        assertThat(limiter.acceptedCount("missing")).isZero();
        assertThat(limiter.droppedCount("missing")).isZero();
        assertThat(limiter.invalidCount("missing")).isZero();
    }

    @Test
    void refillAllowsTrafficAfterIdleTime() throws Exception {
        AudioFrameLimiter limiter = limiter(50, 1);
        assertThat(limiter.tryAcquire("ses_a")).isTrue();
        assertThat(limiter.tryAcquire("ses_a")).isFalse();
        Thread.sleep(60);
        assertThat(limiter.tryAcquire("ses_a")).isTrue();
    }
}
