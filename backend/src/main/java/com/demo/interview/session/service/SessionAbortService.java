package com.demo.interview.session.service;

import com.demo.interview.common.type.PlanStatus;
import com.demo.interview.common.type.SessionStatus;
import com.demo.interview.conversation.service.TranscriptSequencer;
import com.demo.interview.plan.domain.PlanEntity;
import com.demo.interview.plan.repository.PlanMapper;
import com.demo.interview.realtime.audio.AudioFrameLimiter;
import com.demo.interview.realtime.event.SessionEventHub;
import com.demo.interview.realtime.session.SessionExecutorRegistry;
import com.demo.interview.realtime.session.SessionRuntime;
import com.demo.interview.realtime.session.SessionRuntimeRegistry;
import com.demo.interview.session.domain.SessionEntity;
import com.demo.interview.session.repository.SessionMapper;
import com.demo.interview.speech.SpeechChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;

/**
 * SessionAbortService 把已经离开的会话收成 {@code ABORTED}，并停掉还在排队的出题。
 *
 * <p>不发布结束事件，因此不会生成报告。正在进行的那一次模型调用停不掉，
 * 出题循环在下一轮看到 {@code ABORTED} 后不再重试。</p>
 */
@Service
public class SessionAbortService {

    private static final Logger log = LoggerFactory.getLogger(SessionAbortService.class);

    static final String PLAN_ERROR_CODE = "SESSION_ABORTED";
    static final String PLAN_ERROR_MESSAGE = "Session aborted";

    private final SessionMapper sessionMapper;
    private final PlanMapper planMapper;
    private final SessionEventHub eventHub;
    private final SessionRuntimeRegistry runtimeRegistry;
    private final SessionExecutorRegistry executorRegistry;
    private final TranscriptSequencer transcriptSequencer;
    private final AudioFrameLimiter audioFrameLimiter;

    public SessionAbortService(SessionMapper sessionMapper,
                               PlanMapper planMapper,
                               SessionEventHub eventHub,
                               SessionRuntimeRegistry runtimeRegistry,
                               SessionExecutorRegistry executorRegistry,
                               TranscriptSequencer transcriptSequencer,
                               AudioFrameLimiter audioFrameLimiter) {
        this.sessionMapper = sessionMapper;
        this.planMapper = planMapper;
        this.eventHub = eventHub;
        this.runtimeRegistry = runtimeRegistry;
        this.executorRegistry = executorRegistry;
        this.transcriptSequencer = transcriptSequencer;
        this.audioFrameLimiter = audioFrameLimiter;
    }

    /**
     * 宽限到期后收场。事件通道仍连着的 {@code CREATED} 不收，避免检查页还开着就被中止。
     *
     * @param sessionId 会话 ID
     * @return 这次确实把会话收成了 ABORTED
     */
    public boolean abort(String sessionId) {
        SessionEntity session = sessionMapper.findById(sessionId);
        if (session == null) {
            return false;
        }
        String status = session.getSessionStatus();
        OffsetDateTime now = OffsetDateTime.now();
        if (SessionStatus.CREATED.name().equals(status)) {
            if (eventHub.hasConnection(sessionId, SessionEventHub.CHANNEL_EVENTS)) {
                return false;
            }
            int updated = sessionMapper.casSessionStatus(sessionId, SessionStatus.CREATED.name(),
                    SessionStatus.ABORTED.name(), now, now);
            if (updated == 0) {
                return false;
            }
            failGeneratingPlan(sessionId, now);
            release(sessionId);
            log.info("Aborted absent session before start, sessionId={}", sessionId);
            return true;
        }
        if (SessionStatus.IN_PROGRESS.name().equals(status)) {
            int updated = sessionMapper.casSessionStatus(sessionId, SessionStatus.IN_PROGRESS.name(),
                    SessionStatus.ABORTED.name(), now, now);
            if (updated == 0) {
                return false;
            }
            release(sessionId);
            log.info("Aborted interview after missed heartbeat, sessionId={}", sessionId);
            return true;
        }
        return false;
    }

    private void failGeneratingPlan(String sessionId, OffsetDateTime now) {
        PlanEntity plan = planMapper.findLatest(sessionId);
        if (plan == null || !PlanStatus.GENERATING.name().equals(plan.getStatus())) {
            return;
        }
        int updated = planMapper.casStatus(sessionId, plan.getPlanVersion(),
                PlanStatus.GENERATING.name(), PlanStatus.FAILED.name(),
                PLAN_ERROR_CODE, PLAN_ERROR_MESSAGE, now);
        if (updated > 0) {
            sessionMapper.updatePlanStatus(sessionId, PlanStatus.FAILED.name(), now);
        }
    }

    private void release(String sessionId) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime != null) {
            SpeechChannel channel = runtime.setSpeechChannel(null);
            if (channel != null) {
                try {
                    channel.close();
                } catch (RuntimeException ex) {
                    log.debug("Failed to close speech channel. sessionId={}", sessionId, ex);
                }
            }
        }
        eventHub.closeSession(sessionId);
        runtimeRegistry.remove(sessionId);
        executorRegistry.close(sessionId);
        transcriptSequencer.cleanup(sessionId);
        audioFrameLimiter.cleanup(sessionId);
    }
}
