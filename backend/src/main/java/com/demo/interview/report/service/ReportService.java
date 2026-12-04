package com.demo.interview.report.service;

import com.demo.interview.common.error.ApiException;
import com.demo.interview.common.error.ErrorCode;
import com.demo.interview.common.event.ClosingCompletedEvent;
import com.demo.interview.common.event.SessionEndingEvent;
import com.demo.interview.common.json.JsonCodec;
import com.demo.interview.common.type.ReportStatus;
import com.demo.interview.realtime.event.SessionEventHub;
import com.demo.interview.report.api.dto.EmptyReportView;
import com.demo.interview.report.api.dto.ReportDimensionView;
import com.demo.interview.report.api.dto.ReportEnvelope;
import com.demo.interview.report.api.dto.ReportMoveView;
import com.demo.interview.report.api.dto.ReportReframeView;
import com.demo.interview.report.api.dto.ReportView;
import com.demo.interview.report.api.dto.WorkedWellView;
import com.demo.interview.report.domain.ReportEntity;
import com.demo.interview.report.repository.ReportMapper;
import com.demo.interview.session.domain.SessionEntity;
import com.demo.interview.session.repository.SessionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * ReportService 报告状态机与查询：closing 完成或失败重试时排程生成。
 */
@Service
public class ReportService {

    private static final Logger log = LoggerFactory.getLogger(ReportService.class);
    private static final String EMPTY_REASON_NO_ANSWERS = "NO_ANSWERS";

    private final ReportMapper reportMapper;
    private final SessionMapper sessionMapper;
    private final ReportGenerationService generationService;
    private final JsonCodec jsonCodec;
    private final Executor reportExecutor;
    private final SessionEventHub eventHub;

    public ReportService(ReportMapper reportMapper,
                         SessionMapper sessionMapper,
                         ReportGenerationService generationService,
                         JsonCodec jsonCodec,
                         @Qualifier("reportExecutor") Executor reportExecutor,
                         SessionEventHub eventHub) {
        this.reportMapper = reportMapper;
        this.sessionMapper = sessionMapper;
        this.generationService = generationService;
        this.jsonCodec = jsonCodec;
        this.reportExecutor = reportExecutor;
        this.eventHub = eventHub;
    }

    /**
     * closing 播报完成：启动报告生成。
     *
     * @param event closing 完成事件
     */
    @EventListener
    public void onClosingCompleted(ClosingCompletedEvent event) {
        start(event.sessionId());
    }

    /**
     * 失败重试：POST /end 以 reportOnly 事件重新排程。
     *
     * @param event 会话结束事件
     */
    @EventListener
    public void onSessionEnding(SessionEndingEvent event) {
        if (event.reportOnly()) {
            start(event.sessionId());
        }
    }

    /**
     * 排程报告生成，READY/EMPTY/GENERATING 幂等跳过。
     *
     * @param sessionId 会话 ID
     */
    public void start(String sessionId) {
        SessionEntity session = sessionMapper.findById(sessionId);
        if (session == null) {
            log.warn("Report start skipped, session not found. sessionId={}", sessionId);
            return;
        }
        OffsetDateTime now = OffsetDateTime.now();
        ReportEntity existing = reportMapper.findBySessionId(sessionId);
        if (existing == null) {
            ReportEntity entity = new ReportEntity();
            entity.setSessionId(sessionId);
            entity.setStatus(ReportStatus.GENERATING.name());
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            try {
                reportMapper.insert(entity);
            } catch (DuplicateKeyException ex) {
                log.debug("Report row already created concurrently, sessionId={}", sessionId);
                return;
            }
        } else {
            String status = existing.getStatus();
            if (ReportStatus.GENERATING.name().equals(status)
                    || ReportStatus.READY.name().equals(status)
                    || ReportStatus.EMPTY.name().equals(status)) {
                return;
            }
            if (reportMapper.casStatus(sessionId, status, ReportStatus.GENERATING.name(), now) == 0) {
                return;
            }
        }
        sessionMapper.updateReportStatus(sessionId, ReportStatus.GENERATING.name(), now);
        eventHub.publishReportStatus(sessionId, ReportStatus.GENERATING);
        try {
            reportExecutor.execute(() -> generationService.generate(sessionId));
        } catch (RejectedExecutionException ex) {
            log.error("Report queue rejected task, sessionId={}", sessionId);
            generationService.fail(sessionId, "Report queue is full");
        }
    }

    /**
     * 查询 review，始终返回统一外壳。
     *
     * @param sessionId 会话 ID
     * @return 报告外壳
     */
    public ReportEnvelope get(String sessionId) {
        SessionEntity session = sessionMapper.findById(sessionId);
        if (session == null) {
            throw new ApiException(ErrorCode.SESSION_NOT_FOUND, "Session not found: " + sessionId);
        }
        ReportEntity report = reportMapper.findBySessionId(sessionId);
        String status = report == null ? session.getReportStatus() : report.getStatus();
        if (status == null) {
            status = ReportStatus.NONE.name();
        }
        return new ReportEnvelope(sessionId, status, body(report, status));
    }

    private Object body(ReportEntity report, String status) {
        if (ReportStatus.READY.name().equals(status)) {
            return report == null ? null : toView(report);
        }
        if (ReportStatus.EMPTY.name().equals(status)) {
            return new EmptyReportView(EMPTY_REASON_NO_ANSWERS);
        }
        if (ReportStatus.FAILED.name().equals(status)) {
            String message = report == null || report.getErrorMessage() == null
                    ? "Report generation failed" : report.getErrorMessage();
            return new ReportEnvelope.FailureReport(message, true);
        }
        return null;
    }

    private ReportView toView(ReportEntity report) {
        List<ReportDimensionView> dimensions = parseList(report.getDimensions(), ReportDimensionView[].class);
        List<ReportMoveView> moves = parseList(report.getMoves(), ReportMoveView[].class);
        List<ReportReframeView> reframes = parseList(report.getReframes(), ReportReframeView[].class);
        WorkedWellView workedWell = parseObject(report.getWorkedWell(), WorkedWellView.class);
        return new ReportView(report.getHeadline(), report.getSummary(), report.getOverallScore(),
                report.getMaxScore() == null ? 10 : report.getMaxScore(), dimensions, moves, reframes,
                workedWell, nullToEmpty(report.getSectionRollup()), nullToEmpty(report.getCameraSummary()),
                report.getSpeechMode(), report.getSpeechModeReason(), report.getTranscriptSource(),
                report.getHeadlineZh(), report.getSummaryZh(),
                report.getSectionRollupZh(), report.getCameraSummaryZh());
    }

    private <T> List<T> parseList(String json, Class<T[]> type) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            T[] values = jsonCodec.fromJson(json, type);
            return values == null ? List.of() : List.of(values);
        } catch (RuntimeException ex) {
            log.warn("Failed to parse report list JSON", ex);
            return List.of();
        }
    }

    private <T> T parseObject(String json, Class<T> type) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return jsonCodec.fromJson(json, type);
        } catch (RuntimeException ex) {
            log.warn("Failed to parse report object JSON", ex);
            return null;
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
