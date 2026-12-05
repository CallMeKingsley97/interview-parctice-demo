package com.demo.interview.report.service;

import com.demo.interview.agent.AgentClient;
import com.demo.interview.agent.AgentDtos;
import com.demo.interview.common.config.ModelProfiles;
import com.demo.interview.common.json.JsonCodec;
import com.demo.interview.common.type.ReportStatus;
import com.demo.interview.common.type.SessionStatus;
import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.common.type.TranscriptSource;
import com.demo.interview.conversation.domain.TranscriptSegment;
import com.demo.interview.conversation.service.TranscriptService;
import com.demo.interview.plan.domain.PlanSnapshot;
import com.demo.interview.plan.service.PlanQueryService;
import com.demo.interview.realtime.event.SessionEventHub;
import com.demo.interview.report.api.dto.ReportDimensionView;
import com.demo.interview.report.api.dto.ReportMoveView;
import com.demo.interview.report.api.dto.ReportReframeView;
import com.demo.interview.report.api.dto.WorkedWellView;
import com.demo.interview.report.repository.ReportMapper;
import com.demo.interview.session.domain.SessionEntity;
import com.demo.interview.session.repository.SessionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * ReportGenerationService 报告生成主流程：小节兜底、rollup、评分、接地、落库。
 *
 * <p>只把计划快照与本场 ANSWER 转写传给评分 Agent；无回答时不调用评分 Agent。</p>
 */
@Service
public class ReportGenerationService {

    private static final Logger log = LoggerFactory.getLogger(ReportGenerationService.class);
    private static final int MAX_ERROR_CHARS = 480;

    private final ReportMapper reportMapper;
    private final SessionMapper sessionMapper;
    private final TranscriptService transcriptService;
    private final PlanQueryService planQueryService;
    private final SectionSummaryService sectionSummaryService;
    private final SnapshotService snapshotService;
    private final AgentClient agentClient;
    private final DemoReportBuilder demoReportBuilder;
    private final JsonCodec jsonCodec;
    private final SessionEventHub eventHub;

    public ReportGenerationService(ReportMapper reportMapper,
                                   SessionMapper sessionMapper,
                                   TranscriptService transcriptService,
                                   PlanQueryService planQueryService,
                                   SectionSummaryService sectionSummaryService,
                                   SnapshotService snapshotService,
                                   AgentClient agentClient,
                                   DemoReportBuilder demoReportBuilder,
                                   JsonCodec jsonCodec,
                                   SessionEventHub eventHub) {
        this.reportMapper = reportMapper;
        this.sessionMapper = sessionMapper;
        this.transcriptService = transcriptService;
        this.planQueryService = planQueryService;
        this.sectionSummaryService = sectionSummaryService;
        this.snapshotService = snapshotService;
        this.agentClient = agentClient;
        this.demoReportBuilder = demoReportBuilder;
        this.jsonCodec = jsonCodec;
        this.eventHub = eventHub;
    }

    /**
     * 生成报告。无回答直接置 EMPTY，不调用评分 Agent。
     *
     * @param sessionId 会话 ID
     */
    public void generate(String sessionId) {
        SessionEntity session = sessionMapper.findById(sessionId);
        if (session == null) {
            log.warn("Report generation skipped, session not found. sessionId={}", sessionId);
            return;
        }
        List<TranscriptSegment> answers = transcriptService.listAnswers(sessionId);
        if (answers.isEmpty()) {
            finishEmpty(sessionId);
            return;
        }
        try {
            String textModel = ModelProfiles.textModel(session.getConfigSnapshot());
            AgentDtos.RollupResponse rollup = rollup(sessionId, textModel);
            PlanSnapshot plan = planQueryService.loadSnapshot(sessionId);
            AgentDtos.ScoreResponse score = agentClient.score(
                    new AgentDtos.ScoreRequest(plan, toTranscriptItems(answers)), textModel);
            DemoReportBuilder.BuiltReport built = demoReportBuilder.build(score, answers);
            persistReady(session, built, rollup);
        } catch (RuntimeException ex) {
            log.error("Report generation failed, sessionId={}", sessionId, ex);
            fail(sessionId, ex.getMessage());
        }
    }

    private AgentDtos.RollupResponse rollup(String sessionId, String textModel) {
        sectionSummaryService.ensureAll(sessionId);
        List<AgentDtos.SectionItem> sections = sectionSummaryService.toItems(sessionId);
        List<AgentDtos.SnapshotItem> snapshots = new ArrayList<>();
        for (var snapshot : snapshotService.listBySession(sessionId)) {
            if (snapshot.getAnalysisText() != null && !snapshot.getAnalysisText().isBlank()) {
                snapshots.add(new AgentDtos.SnapshotItem(snapshot.getMinuteMark(), snapshot.getAnalysisText()));
            }
        }
        try {
            AgentDtos.RollupResponse response = agentClient.rollup(
                    new AgentDtos.RollupRequest(sections, snapshots), textModel);
            if (response == null) {
                return new AgentDtos.RollupResponse("", "", null, null);
            }
            String camera = nullToEmpty(response.cameraSummary());
            return new AgentDtos.RollupResponse(nullToEmpty(response.sectionRollup()), camera,
                    displayZh(response.sectionRollupZh()),
                    camera.isBlank() ? null : displayZh(response.cameraSummaryZh()));
        } catch (RuntimeException ex) {
            log.warn("Rollup failed, keeping empty summaries. sessionId={}", sessionId, ex);
            return new AgentDtos.RollupResponse("", "", null, null);
        }
    }

    private void persistReady(SessionEntity session, DemoReportBuilder.BuiltReport built,
                              AgentDtos.RollupResponse rollup) {
        OffsetDateTime now = OffsetDateTime.now();
        int updated = reportMapper.updateReady(session.getId(), built.headline(), built.headlineZh(),
                built.summary(), built.summaryZh(),
                built.overallScore(), built.maxScore(),
                jsonCodec.toJson(built.dimensions()), jsonCodec.toJson(built.moves()),
                jsonCodec.toJson(built.reframes()), toJson(built.workedWell()),
                rollup.sectionRollup(), rollup.sectionRollupZh(),
                rollup.cameraSummary(), rollup.cameraSummaryZh(),
                speechMode(session), session.getSpeechModeReason(), transcriptSource(session), now);
        if (updated == 0) {
            log.warn("Report READY update skipped, sessionId={}", session.getId());
            return;
        }
        sessionMapper.updateReportStatus(session.getId(), ReportStatus.READY.name(), now);
        sessionMapper.casSessionStatus(session.getId(), SessionStatus.ENDING.name(),
                SessionStatus.COMPLETED.name(), null, now);
        eventHub.publishReportStatus(session.getId(), ReportStatus.READY);
    }

    private void finishEmpty(String sessionId) {
        OffsetDateTime now = OffsetDateTime.now();
        reportMapper.updateEmpty(sessionId, now);
        sessionMapper.updateReportStatus(sessionId, ReportStatus.EMPTY.name(), now);
        sessionMapper.casSessionStatus(sessionId, SessionStatus.ENDING.name(),
                SessionStatus.COMPLETED.name(), null, now);
        eventHub.publishReportStatus(sessionId, ReportStatus.EMPTY);
    }

    /**
     * 报告置 FAILED，供队列拒绝或生成异常时调用。
     *
     * @param sessionId 会话 ID
     * @param message   可读错误
     */
    public void fail(String sessionId, String message) {
        OffsetDateTime now = OffsetDateTime.now();
        reportMapper.updateFailed(sessionId, truncate(message), now);
        sessionMapper.updateReportStatus(sessionId, ReportStatus.FAILED.name(), now);
        eventHub.publishReportStatus(sessionId, ReportStatus.FAILED);
    }

    private String toJson(WorkedWellView workedWell) {
        return workedWell == null ? null : jsonCodec.toJson(workedWell);
    }

    private static List<AgentDtos.TranscriptItem> toTranscriptItems(List<TranscriptSegment> answers) {
        List<AgentDtos.TranscriptItem> items = new ArrayList<>(answers.size());
        for (TranscriptSegment answer : answers) {
            items.add(new AgentDtos.TranscriptItem(answer.getSeq(), answer.getTurnId(),
                    answer.getSlotNo() == null ? 0 : answer.getSlotNo(), answer.getText()));
        }
        return items;
    }

    private static String speechMode(SessionEntity session) {
        return session.getEffectiveSpeechMode() == null
                ? SpeechMode.B1.name() : session.getEffectiveSpeechMode();
    }

    private static String transcriptSource(SessionEntity session) {
        return SpeechMode.B2.name().equals(session.getEffectiveSpeechMode())
                ? TranscriptSource.B2_REALTIME_MODEL.name() : TranscriptSource.B1_ASR.name();
    }

    private static String truncate(String message) {
        if (message == null || message.isBlank()) {
            return "Report generation failed";
        }
        return message.length() <= MAX_ERROR_CHARS ? message : message.substring(0, MAX_ERROR_CHARS);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String displayZh(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    /**
     * 供查询层反序列化维度数组的类型引用。
     *
     * @return 维度数组类型
     */
    public static Class<ReportDimensionView[]> dimensionArrayType() {
        return ReportDimensionView[].class;
    }

    /**
     * 供查询层反序列化行动数组的类型引用。
     *
     * @return 行动数组类型
     */
    public static Class<ReportMoveView[]> moveArrayType() {
        return ReportMoveView[].class;
    }

    /**
     * 供查询层反序列化改写数组的类型引用。
     *
     * @return 改写数组类型
     */
    public static Class<ReportReframeView[]> reframeArrayType() {
        return ReportReframeView[].class;
    }
}
