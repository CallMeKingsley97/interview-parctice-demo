package com.demo.interview.session;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.type.FollowGap;
import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.realtime.session.SessionRuntime;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SessionRuntime 单场状态机：开场/收尾 CAS 幂等、TTS 序号、BargeIn 去重、追问计数与 openGap。
 */
class SessionRuntimeTest {

    @Test
    void startedClosingAndDoneAreIdempotent() {
        SessionRuntime runtime = new SessionRuntime("ses_1");
        assertThat(runtime.markStarted()).isTrue();
        assertThat(runtime.markStarted()).isFalse();
        assertThat(runtime.isStarted()).isTrue();

        assertThat(runtime.markClosingStarted()).isTrue();
        assertThat(runtime.markClosingStarted()).isFalse();
        assertThat(runtime.markClosingDone()).isTrue();
        assertThat(runtime.markClosingDone()).isFalse();
    }

    @Test
    void ttsChunkRecordsMaxSeqPerTurn() {
        SessionRuntime runtime = new SessionRuntime("ses_1");
        runtime.recordTtsChunk("turn_1", 0);
        runtime.recordTtsChunk("turn_1", 3);
        runtime.recordTtsChunk("turn_1", 2);
        assertThat(runtime.lastTtsSeq("turn_1")).isEqualTo(3);
        assertThat(runtime.lastTtsSeq("turn_other")).isEqualTo(-1);
        assertThat(runtime.lastTtsSeq(null)).isEqualTo(-1);
    }

    @Test
    void bargeInIsRecordedOncePerTurn() {
        SessionRuntime runtime = new SessionRuntime("ses_1");
        assertThat(runtime.markBargeIn("turn_1")).isTrue();
        assertThat(runtime.markBargeIn("turn_1")).isFalse();
        assertThat(runtime.isBargeIn("turn_1")).isTrue();
        assertThat(runtime.markBargeIn(null)).isFalse();
    }

    @Test
    void pendingSpeechIsScopedToTurn() {
        SessionRuntime runtime = new SessionRuntime("ses_1");
        AtomicInteger ran = new AtomicInteger();
        runtime.setPendingSpeech("turn_1", ran::incrementAndGet);
        assertThat(runtime.takePendingSpeech("turn_2")).isNull();
        Runnable action = runtime.takePendingSpeech("turn_1");
        assertThat(action).isNotNull();
        action.run();
        assertThat(ran.get()).isEqualTo(1);
        assertThat(runtime.takePendingSpeech("turn_1")).isNull();
    }

    @Test
    void followUpCountIncrementsAndKeepsFirstOpenGap() {
        SessionRuntime runtime = new SessionRuntime("ses_1");
        runtime.incrementFollowUpCount(FollowGap.ACTION);
        runtime.incrementFollowUpCount(FollowGap.OUTCOME);
        assertThat(runtime.getFollowUpCount()).isEqualTo(2);
        assertThat(runtime.getOpenGap()).isEqualTo("ACTION");
    }

    @Test
    void pendingUserTurnIdIsCreatedOnce() {
        SessionRuntime runtime = new SessionRuntime("ses_1");
        String first = runtime.getOrCreatePendingUserTurnId(() -> "turn_a");
        String second = runtime.getOrCreatePendingUserTurnId(() -> "turn_b");
        assertThat(first).isEqualTo("turn_a");
        assertThat(second).isEqualTo("turn_a");
        runtime.clearPendingUserTurnId();
        assertThat(runtime.getPendingUserTurnId()).isNull();
    }

    @Test
    void pendingUserTurnIdIsUniqueUnderConcurrency() throws Exception {
        SessionRuntime runtime = new SessionRuntime("ses_1");
        int threads = 16;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        java.util.Set<String> returned = java.util.concurrent.ConcurrentHashMap.newKeySet();
        AtomicInteger created = new AtomicInteger();
        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    start.await(2, TimeUnit.SECONDS);
                    returned.add(runtime.getOrCreatePendingUserTurnId(
                            () -> "turn_" + created.incrementAndGet()));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
        pool.shutdownNow();
        // 供应商可能被并发调用多次，但对外只暴露同一个 turnId。
        assertThat(returned).hasSize(1);
    }

    @Test
    void slotsAreImmutableCopy() {
        SessionRuntime runtime = new SessionRuntime("ses_1");
        runtime.setSlots(java.util.List.of());
        assertThat(runtime.getSlots()).isEmpty();
        assertThat(runtime.getCurrentSlot()).isNull();
    }

    @Test
    void questionHoldJoinsFinalsAndDropsStaleGeneration() {
        SessionRuntime runtime = new SessionRuntime("ses_1");
        assertThat(runtime.holdPhase()).isEqualTo(SessionRuntime.HoldPhase.IDLE);

        runtime.beginPrompting(SessionRuntime.PromptKind.QUESTION);
        assertThat(runtime.holdPhase()).isEqualTo(SessionRuntime.HoldPhase.PROMPTING);
        assertThat(runtime.promptKind()).isEqualTo(SessionRuntime.PromptKind.QUESTION);

        runtime.beginCollecting();
        assertThat(runtime.holdPhase()).isEqualTo(SessionRuntime.HoldPhase.COLLECTING);

        int first = runtime.noteFinal("I led the migration");
        runtime.notePartial("and we");
        int second = runtime.noteFinal("and we shipped it");
        assertThat(runtime.claimGeneration(first)).isFalse();
        assertThat(runtime.hasUncommittedAnswer()).isTrue();
        assertThat(runtime.claimGeneration(second)).isTrue();
        assertThat(runtime.takeAnswer()).isEqualTo("I led the migration and we shipped it");
        assertThat(runtime.hasUncommittedAnswer()).isFalse();
        assertThat(runtime.claimGeneration(second)).isFalse();
    }

    @Test
    void partialIsReplacedByItsFinal() {
        SessionRuntime runtime = new SessionRuntime("ses_1");
        runtime.notePartial("I led");
        runtime.noteFinal("I led the migration");
        assertThat(runtime.claimGeneration(runtime.silenceGeneration())).isTrue();
        assertThat(runtime.takeAnswer()).isEqualTo("I led the migration");
    }

    @Test
    void sealedSegmentDropsTheSameUtteranceAndKeepsANewOne() {
        SessionRuntime runtime = new SessionRuntime("ses_1");
        runtime.noteFinal("I led the migration");
        runtime.claimGeneration(runtime.silenceGeneration());
        assertThat(runtime.takeAnswer()).isEqualTo("I led the migration");
        assertThat(runtime.overlapsSealed("I led the migration")).isTrue();
        assertThat(runtime.overlapsSealed("I led the migration now")).isTrue();
        assertThat(runtime.overlapsSealed("I checked the late rows")).isFalse();
        assertThat(runtime.withoutSealedPrefix("I led the migration")).isNull();
        assertThat(runtime.withoutSealedPrefix("I led the migration and we shipped it"))
                .isEqualTo("and we shipped it");
        assertThat(runtime.withoutSealedPrefix("I checked the late rows"))
                .isEqualTo("I checked the late rows");
    }

    @Test
    void discardedOpeningIsSealed() {
        SessionRuntime runtime = new SessionRuntime("ses_1");
        runtime.noteFinal("hello there");
        runtime.discardAnswer();
        assertThat(runtime.hasUncommittedAnswer()).isFalse();
        assertThat(runtime.overlapsSealed("hello there")).isTrue();
        assertThat(runtime.overlapsSealed("I checked the late rows")).isFalse();
    }

    @Test
    void partialCommitWaitsOnceThenAllowsThePartial() {
        SessionRuntime runtime = new SessionRuntime("ses_1");
        runtime.notePartial("I led the migration");
        assertThat(runtime.deferPartialCommit()).isTrue();
        assertThat(runtime.deferPartialCommit()).isFalse();
        runtime.notePartial("I led the migration and more");
        assertThat(runtime.deferPartialCommit()).isTrue();
    }

    void deferredOpeningIsTakenOnce() {
        SessionRuntime runtime = new SessionRuntime("ses_1");
        AtomicInteger ran = new AtomicInteger();
        runtime.deferOpening(ran::incrementAndGet);
        assertThat(runtime.hasDeferredOpening()).isTrue();
        Runnable action = runtime.takeDeferredOpening();
        assertThat(action).isNotNull();
        action.run();
        assertThat(ran.get()).isEqualTo(1);
        assertThat(runtime.takeDeferredOpening()).isNull();
        assertThat(runtime.hasDeferredOpening()).isFalse();
    }

    @Test
    void speechModeFieldsRoundTrip() {
        SessionRuntime runtime = new SessionRuntime("ses_1");
        runtime.setRequestedMode(SpeechMode.B2);
        runtime.setEffectiveMode(SpeechMode.B1);
        runtime.setSpeechModeReason("fallback");
        assertThat(runtime.getRequestedMode()).isEqualTo(SpeechMode.B2);
        assertThat(runtime.getEffectiveMode()).isEqualTo(SpeechMode.B1);
        assertThat(runtime.getSpeechModeReason()).isEqualTo("fallback");
    }
}
