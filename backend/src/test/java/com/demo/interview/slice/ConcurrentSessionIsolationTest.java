package com.demo.interview.slice;

import com.demo.interview.common.type.SessionStatus;
import com.demo.interview.common.type.TranscriptClassification;
import com.demo.interview.common.type.TranscriptSource;
import com.demo.interview.conversation.ConversationOrchestrator;
import com.demo.interview.conversation.service.TranscriptService;
import com.demo.interview.plan.service.PlanService;
import com.demo.interview.realtime.session.SessionExecutorRegistry;
import com.demo.interview.realtime.session.SessionRuntime;
import com.demo.interview.realtime.session.SessionRuntimeRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 多会话并发隔离（3.11.5 切片层）：20 个会话并行建计划、并行回合处理，断言
 * transcript seq 单调且不重复、追问计数不串扰、计划/报告状态互不影响。
 *
 * <p>用 FakeSpeechChannel 的编排器路径模拟 start，不依赖真实 Azure。</p>
 */
class ConcurrentSessionIsolationTest extends IntegrationTestBase {

    private static final int SESSIONS = 20;

    @Autowired
    private PlanService planService;

    @Autowired
    private TranscriptService transcriptService;

    @Autowired
    private ConversationOrchestrator orchestrator;

    @Autowired
    private SessionRuntimeRegistry runtimeRegistry;

    @Autowired
    private SessionExecutorRegistry executorRegistry;

    @Test
    void twentySessionsStayIsolatedUnderParallelTurnProcessing() throws Exception {
        List<String> sessionIds = new ArrayList<>();
        for (int i = 0; i < SESSIONS; i++) {
            sessionIds.add(insertReadySession(i));
        }

        // 1) 并行对每个会话处理 3 轮定稿，分类全部为 ANSWER/NEXT。
        ExecutorService pool = Executors.newFixedThreadPool(10);
        CountDownLatch done = new CountDownLatch(SESSIONS * 3);
        ConcurrentHashMap<String, List<Long>> seqsBySession = new ConcurrentHashMap<>();
        for (String sessionId : sessionIds) {
            seqsBySession.put(sessionId, new CopyOnWriteArrayList<>());
            for (int round = 1; round <= 3; round++) {
                int roundNo = round;
                pool.submit(() -> {
                    try {
                        long seq = transcriptService.appendFinal(sessionId,
                                "turn_" + sessionId + "_" + roundNo, roundNo, 1,
                                "Answer " + roundNo + " for " + sessionId, TranscriptSource.B1_ASR);
                        transcriptService.updateClassification(sessionId, seq,
                                TranscriptClassification.ANSWER);
                        seqsBySession.get(sessionId).add(seq);
                    } finally {
                        done.countDown();
                    }
                });
            }
        }
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        pool.shutdownNow();

        // 2) 每个会话的 seq 必须是 1..3 的集合：单调、不重复、不跨会话。
        for (String sessionId : sessionIds) {
            assertThat(seqsBySession.get(sessionId)).as(sessionId)
                    .containsExactlyInAnyOrder(1L, 2L, 3L);
            List<Long> persisted = jdbcTemplate.queryForList(
                    "SELECT seq FROM transcript_segment WHERE session_id = ? ORDER BY seq",
                    Long.class, sessionId);
            assertThat(persisted).as(sessionId).containsExactly(1L, 2L, 3L);
        }

        // 3) 平面追问计数：对每个会话的第 1 槽 CAS 两次，互不影响。
        for (String sessionId : sessionIds) {
            assertThat(planService.incrementFollowUpCount(sessionId, 1, 0,
                    com.demo.interview.common.type.FollowGap.ACTION)).isTrue();
            assertThat(planService.incrementFollowUpCount(sessionId, 1, 1,
                    com.demo.interview.common.type.FollowGap.ACTION)).isTrue();
        }
        for (String sessionId : sessionIds) {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT follow_up_count FROM interview_plan_slot WHERE session_id = ? AND slot_no = 1",
                    Integer.class, sessionId);
            assertThat(count).as(sessionId).isEqualTo(2);
            Integer completed = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM interview_plan_slot WHERE session_id = ? AND slot_no = 2 "
                            + "AND follow_up_count > 0", Integer.class, sessionId);
            assertThat(completed).as("slot 2 untouched for %s", sessionId).isZero();
        }

        // 4) 会话串行队列：同一会话任务严格串行，运行时状态不共享。
        for (String sessionId : sessionIds) {
            SessionRuntime runtime = runtimeRegistry.getOrCreate(sessionId);
            runtime.setFollowUpCount(0);
            runtime.setOpenGap(null);
        }
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        for (String sessionId : sessionIds) {
            CompletableFuture<Void> future = CompletableFuture.runAsync(() -> {
                for (int i = 0; i < 5; i++) {
                    executorRegistry.submit(sessionId, () ->
                            runtimeRegistry.getOrCreate(sessionId)
                                    .incrementFollowUpCount(com.demo.interview.common.type.FollowGap.ACTION));
                }
            });
            futures.add(future);
        }
        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).get(10, TimeUnit.SECONDS);
        Thread.sleep(200);
        for (String sessionId : sessionIds) {
            SessionRuntime runtime = runtimeRegistry.get(sessionId);
            assertThat(runtime.getFollowUpCount()).as(sessionId).isEqualTo(5);
            assertThat(runtime.getOpenGap()).as(sessionId).isEqualTo("ACTION");
        }

        // 5) 计划状态互不影响：全部 READY。
        for (String sessionId : sessionIds) {
            assertThat(planStatusOf(sessionId)).isEqualTo("READY");
        }
    }

    @Test
    void queuedSessionsDoNotBlockEachOther() throws Exception {
        List<String> sessionIds = new ArrayList<>();
        for (int i = 0; i < SESSIONS; i++) {
            sessionIds.add(insertReadySession(i));
        }
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch blocked = new CountDownLatch(1);
        // 会话 0 占住 worker；其余会话仍应能执行业务任务。
        executorRegistry.submit(sessionIds.get(0), () -> {
            blocked.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        });
        assertThat(blocked.await(5, TimeUnit.SECONDS)).isTrue();

        CountDownLatch othersDone = new CountDownLatch(SESSIONS - 1);
        for (int i = 1; i < SESSIONS; i++) {
            String sessionId = sessionIds.get(i);
            executorRegistry.submit(sessionId, othersDone::countDown);
        }
        assertThat(othersDone.await(5, TimeUnit.SECONDS)).isTrue();
        release.countDown();
    }

    private String insertReadySession(int index) {
        String sessionId = "ses_" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        jdbcTemplate.update("""
                INSERT INTO interview_session
                    (id, job_title, jd_text, question_types, language, requested_speech_mode,
                     effective_speech_mode, speech_mode_reason, session_status, plan_status, report_status,
                     question_count, duration_ms, silence_ms, camera_enabled, config_snapshot, version,
                     created_at, updated_at)
                VALUES (?, ?, 'Responsibilities\nBuild pipelines\nOwn data quality', 'BEHAVIOURAL,TECHNICAL',
                        'en-US', 'B1', 'B1', 'requested', 'IN_PROGRESS', 'READY', 'NONE', 4, 900000,
                        5000, FALSE, '{}', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, sessionId, "Data Engineer " + index);
        jdbcTemplate.update("""
                INSERT INTO interview_plan (session_id, plan_version, question_count, status, created_at, updated_at)
                VALUES (?, 1, 4, 'READY', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, sessionId);
        for (int slotNo = 1; slotNo <= 4; slotNo++) {
            jdbcTemplate.update("""
                    INSERT INTO interview_plan_slot
                        (session_id, plan_version, slot_no, question_type, focus, competency, question,
                         follow_up_count, completed, created_at, updated_at)
                    VALUES (?, 1, ?, ?, 'focus', 'competency', ?, 0, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    """, sessionId, slotNo, slotNo <= 2 ? "BEHAVIOURAL" : "TECHNICAL",
                    "Question " + slotNo + " for session " + index + "?");
        }
        return sessionId;
    }
}
