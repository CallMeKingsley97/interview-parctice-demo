package com.demo.interview.session.service;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.error.ApiException;
import com.demo.interview.common.error.ErrorCode;
import com.demo.interview.common.event.SessionEndingEvent;
import com.demo.interview.common.event.SessionStartedEvent;
import com.demo.interview.common.id.IdGenerator;
import com.demo.interview.common.json.JsonCodec;
import com.demo.interview.common.security.Ticket;
import com.demo.interview.common.security.TicketChannel;
import com.demo.interview.common.security.TicketService;
import com.demo.interview.common.type.PlanStatus;
import com.demo.interview.common.type.QuestionType;
import com.demo.interview.common.type.ReportStatus;
import com.demo.interview.common.type.SessionStatus;
import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.plan.domain.PlanEntity;
import com.demo.interview.plan.repository.PlanMapper;
import com.demo.interview.plan.service.PlanService;
import com.demo.interview.plan.service.QuestionBudget;
import com.demo.interview.session.api.dto.ConnectionInfo;
import com.demo.interview.session.api.dto.CreateSessionRequest;
import com.demo.interview.session.api.dto.CreateSessionResponse;
import com.demo.interview.session.api.dto.EndInterviewResponse;
import com.demo.interview.session.api.dto.SessionViewResponse;
import com.demo.interview.session.api.dto.StartInterviewResponse;
import com.demo.interview.session.api.dto.TicketInfo;
import com.demo.interview.session.domain.SessionEntity;
import com.demo.interview.session.repository.SessionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * SessionService 会话创建、查询、开始、结束与状态迁移。
 */
@Service
public class SessionService {

    private static final Logger log = LoggerFactory.getLogger(SessionService.class);
    private static final Set<SessionStatus> ACTIVE_STATUSES =
            Set.of(SessionStatus.CREATED, SessionStatus.IN_PROGRESS, SessionStatus.ENDING);

    private final SessionMapper sessionMapper;
    private final PlanMapper planMapper;
    private final PlanService planService;
    private final IdGenerator idGenerator;
    private final JsonCodec jsonCodec;
    private final TicketService ticketService;
    private final ConnectionUrlBuilder connectionUrlBuilder;
    private final SpeechModeResolver speechModeResolver;
    private final ModelCatalog modelCatalog;
    private final SessionViewAssembler viewAssembler;
    private final InterviewProperties properties;
    private final ApplicationEventPublisher eventPublisher;
    private final SessionPresence presence;

    public SessionService(SessionMapper sessionMapper,
                          PlanMapper planMapper,
                          PlanService planService,
                          IdGenerator idGenerator,
                          JsonCodec jsonCodec,
                          TicketService ticketService,
                          ConnectionUrlBuilder connectionUrlBuilder,
                          SpeechModeResolver speechModeResolver,
                          ModelCatalog modelCatalog,
                          SessionViewAssembler viewAssembler,
                          InterviewProperties properties,
                          ApplicationEventPublisher eventPublisher,
                          SessionPresence presence) {
        this.sessionMapper = sessionMapper;
        this.planMapper = planMapper;
        this.planService = planService;
        this.idGenerator = idGenerator;
        this.jsonCodec = jsonCodec;
        this.ticketService = ticketService;
        this.connectionUrlBuilder = connectionUrlBuilder;
        this.speechModeResolver = speechModeResolver;
        this.modelCatalog = modelCatalog;
        this.viewAssembler = viewAssembler;
        this.properties = properties;
        this.eventPublisher = eventPublisher;
        this.presence = presence;
    }

    /**
     * 创建会话与初始计划行，签发双 ticket。
     *
     * @param request 创建请求
     * @return 创建响应
     */
    @Transactional
    public CreateSessionResponse create(CreateSessionRequest request) {
        if (request == null || request.jobTitle() == null || request.jobTitle().isBlank()) {
            throw new ApiException(ErrorCode.INVALID_ARGUMENT, "jobTitle is required");
        }
        if (request.jdText() == null || request.jdText().isBlank()) {
            throw new ApiException(ErrorCode.INVALID_ARGUMENT, "jdText is required");
        }
        List<QuestionType> questionTypes = normaliseQuestionTypes(request.questionTypes());
        if (sessionMapper.countActive() >= properties.capacity().maxActiveSessions()) {
            throw new ApiException(ErrorCode.INTERNAL_ERROR, "Session capacity is exhausted", 503);
        }

        String sessionId = idGenerator.sessionId();
        OffsetDateTime now = OffsetDateTime.now();
        SpeechModeResolver.Resolved mode = speechModeResolver.resolve(request.speechMode());
        if (explicitLocalSpeech(request.b2Profile()) && mode.effective() == SpeechMode.B1) {
            throw new ApiException(ErrorCode.INVALID_ARGUMENT, "B1 is not available when the speech line is local");
        }
        String textModel = modelCatalog.requireText(request.textModel());
        String b2Profile = modelCatalog.requireB2(request.b2Profile(), mode.effective());

        SessionEntity session = new SessionEntity();
        session.setId(sessionId);
        session.setJobTitle(request.jobTitle().trim());
        session.setCompany(blankToNull(request.company()));
        session.setJdText(request.jdText());
        session.setResumeText(blankToNull(request.resumeText()));
        session.setQuestionTypes(questionTypes.stream().map(Enum::name).collect(Collectors.joining(",")));
        session.setLanguage(blankToDefault(request.language(), "en-US"));
        session.setRequestedSpeechMode(mode.requested().name());
        session.setEffectiveSpeechMode(mode.effective().name());
        session.setSpeechModeReason(mode.reason());
        session.setSessionStatus(SessionStatus.CREATED.name());
        session.setPlanStatus(PlanStatus.GENERATING.name());
        session.setReportStatus(ReportStatus.NONE.name());
        long durationMs = SessionDuration.resolveMillis(request.durationMinutes(), properties.session().durationMs());
        int questionCount = QuestionBudget.initialCount(durationMs,
                properties.plan().minQuestions(), properties.plan().questionSeconds());
        session.setQuestionCount(questionCount);
        session.setDurationMs(durationMs);
        session.setSilenceMs((int) properties.answer().silenceMs());
        session.setCameraEnabled(Boolean.TRUE.equals(request.cameraEnabled()));
        session.setConfigSnapshot(jsonCodec.toJson(configSnapshot(questionCount, durationMs, textModel, b2Profile)));
        session.setVersion(0);
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        sessionMapper.insert(session);

        PlanEntity plan = new PlanEntity();
        plan.setSessionId(sessionId);
        plan.setPlanVersion(1);
        plan.setQuestionCount(questionCount);
        plan.setStatus(PlanStatus.GENERATING.name());
        plan.setCreatedAt(now);
        plan.setUpdatedAt(now);
        planMapper.insert(plan);

        Ticket eventsTicket = ticketService.issue(sessionId, TicketChannel.EVENTS);
        Ticket audioTicket = ticketService.issue(sessionId, TicketChannel.AUDIO);

        // 事务提交后排程初始计划（plan_version=1）；失败仅记日志，不影响创建响应。
        schedulePlanGenerationAfterCommit(sessionId);

        return new CreateSessionResponse(
                sessionId,
                session.getSessionStatus(),
                session.getPlanStatus(),
                session.getEffectiveSpeechMode(),
                session.getSpeechModeReason(),
                new ConnectionInfo(connectionUrlBuilder.eventsUrl(sessionId), connectionUrlBuilder.audioUrl(sessionId)),
                new TicketInfo(eventsTicket.value(), audioTicket.value(), eventsTicket.expiresAt()));
    }

    /**
     * 查询会话。
     *
     * @param sessionId 会话 ID
     * @return 视图
     */
    public SessionViewResponse get(String sessionId) {
        SessionEntity session = getRequired(sessionId);
        if (SessionStatus.CREATED.name().equals(session.getSessionStatus())) {
            presence.seenCreated(sessionId);
        }
        return viewAssembler.toView(session, planMessage(session));
    }

    private String planMessage(SessionEntity session) {
        String status = session.getPlanStatus();
        if (!PlanStatus.FAILED.name().equals(status) && !PlanStatus.INVALID_JOB.name().equals(status)) {
            return null;
        }
        PlanEntity plan = planMapper.findLatest(session.getId());
        if (plan == null) {
            return null;
        }
        return plan.getErrorMessage();
    }

    /**
     * 查询会话行，不存在返回 null。
     *
     * @param sessionId 会话 ID
     * @return 会话行或 null
     */
    public SessionEntity find(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        return sessionMapper.findById(sessionId);
    }

    /**
     * 查询会话行，不存在抛 SESSION_NOT_FOUND。
     *
     * @param sessionId 会话 ID
     * @return 会话行
     */
    public SessionEntity getRequired(String sessionId) {
        SessionEntity session = find(sessionId);
        if (session == null) {
            throw new ApiException(ErrorCode.SESSION_NOT_FOUND, "Session not found: " + sessionId);
        }
        return session;
    }

    /**
     * 开始面试：计划 READY 且会话 CREATED，CAS 到 IN_PROGRESS。
     *
     * @param sessionId 会话 ID
     * @return 开始响应
     */
    public StartInterviewResponse start(String sessionId) {
        SessionEntity session = getRequired(sessionId);
        if (SessionStatus.IN_PROGRESS.name().equals(session.getSessionStatus())
                || SessionStatus.ENDING.name().equals(session.getSessionStatus())
                || SessionStatus.COMPLETED.name().equals(session.getSessionStatus())) {
            if (SessionStatus.IN_PROGRESS.name().equals(session.getSessionStatus())) {
                presence.armInProgress(sessionId);
            }
            return new StartInterviewResponse(session.getId(), session.getSessionStatus(),
                    session.getStartedAt(), session.getDurationMs(),
                    Boolean.TRUE.equals(session.getCameraEnabled()),
                    session.getQuestionCount() == null ? 0 : session.getQuestionCount());
        }
        if (!SessionStatus.CREATED.name().equals(session.getSessionStatus())) {
            throw new ApiException(ErrorCode.SESSION_NOT_STARTABLE, "Session is not startable");
        }
        if (PlanStatus.FAILED.name().equals(session.getPlanStatus())) {
            throw new ApiException(ErrorCode.PLAN_FAILED, "Interview plan failed");
        }
        if (!PlanStatus.READY.name().equals(session.getPlanStatus())) {
            throw new ApiException(ErrorCode.PLAN_NOT_READY, "Interview plan is not ready");
        }

        OffsetDateTime now = OffsetDateTime.now();
        int updated = sessionMapper.casStart(session.getId(), SessionStatus.CREATED.name(),
                SessionStatus.IN_PROGRESS.name(), now, session.getVersion(), now);
        if (updated == 0) {
            SessionEntity latest = getRequired(sessionId);
            if (SessionStatus.IN_PROGRESS.name().equals(latest.getSessionStatus())) {
                presence.armInProgress(sessionId);
                return new StartInterviewResponse(latest.getId(), latest.getSessionStatus(),
                        latest.getStartedAt(), latest.getDurationMs(),
                        Boolean.TRUE.equals(latest.getCameraEnabled()),
                        latest.getQuestionCount() == null ? 0 : latest.getQuestionCount());
            }
            throw new ApiException(ErrorCode.SESSION_NOT_STARTABLE, "Session changed before start");
        }
        eventPublisher.publishEvent(new SessionStartedEvent(sessionId));
        presence.armInProgress(sessionId);
        return new StartInterviewResponse(sessionId, SessionStatus.IN_PROGRESS.name(), now,
                session.getDurationMs(), Boolean.TRUE.equals(session.getCameraEnabled()),
                session.getQuestionCount() == null ? 0 : session.getQuestionCount());
    }

    /**
     * 结束面试：IN_PROGRESS 或 FAILED -> ENDING；ENDING/COMPLETED 幂等返回。
     *
     * @param sessionId 会话 ID
     * @return 结束响应
     */
    public EndInterviewResponse end(String sessionId) {
        SessionEntity session = getRequired(sessionId);
        String status = session.getSessionStatus();
        if (SessionStatus.ENDING.name().equals(status) || SessionStatus.COMPLETED.name().equals(status)) {
            presence.cancel(sessionId);
            if (ReportStatus.FAILED.name().equals(session.getReportStatus())) {
                eventPublisher.publishEvent(new SessionEndingEvent(sessionId, true));
            }
            return new EndInterviewResponse(sessionId, status, session.getReportStatus());
        }
        if (SessionStatus.FAILED.name().equals(status)) {
            // 语音通道在开始时失败会把进行中的会话打成 FAILED。结束按钮仍要能收尾并生成报告。
            return endFromFailed(sessionId);
        }
        if (!SessionStatus.IN_PROGRESS.name().equals(status)) {
            throw new ApiException(ErrorCode.SESSION_NOT_ACTIVE, "Session is not active");
        }
        OffsetDateTime now = OffsetDateTime.now();
        int updated = sessionMapper.casSessionStatus(sessionId, SessionStatus.IN_PROGRESS.name(),
                SessionStatus.ENDING.name(), now, now);
        if (updated == 0) {
            SessionEntity latest = getRequired(sessionId);
            return new EndInterviewResponse(sessionId, latest.getSessionStatus(), latest.getReportStatus());
        }
        presence.cancel(sessionId);
        sessionMapper.updateReportStatus(sessionId, ReportStatus.GENERATING.name(), now);
        eventPublisher.publishEvent(new SessionEndingEvent(sessionId, false));
        return new EndInterviewResponse(sessionId, SessionStatus.ENDING.name(), ReportStatus.GENERATING.name());
    }

    private EndInterviewResponse endFromFailed(String sessionId) {
        OffsetDateTime now = OffsetDateTime.now();
        int updated = sessionMapper.casSessionStatus(sessionId, SessionStatus.FAILED.name(),
                SessionStatus.ENDING.name(), now, now);
        if (updated == 0) {
            SessionEntity latest = getRequired(sessionId);
            return new EndInterviewResponse(sessionId, latest.getSessionStatus(), latest.getReportStatus());
        }
        presence.cancel(sessionId);
        sessionMapper.updateReportStatus(sessionId, ReportStatus.GENERATING.name(), now);
        eventPublisher.publishEvent(new SessionEndingEvent(sessionId, false));
        return new EndInterviewResponse(sessionId, SessionStatus.ENDING.name(), ReportStatus.GENERATING.name());
    }

    /**
     * 将会话置为 ENDING（最后一槽完成时调用，幂等）。
     *
     * @param sessionId 会话 ID
     */
    public void markEnding(String sessionId) {
        OffsetDateTime now = OffsetDateTime.now();
        int updated = sessionMapper.casSessionStatus(sessionId, SessionStatus.IN_PROGRESS.name(),
                SessionStatus.ENDING.name(), now, now);
        if (updated > 0) {
            presence.cancel(sessionId);
            log.info("Session moved to ENDING, sessionId={}", sessionId);
        }
    }

    /**
     * 置为 COMPLETED。
     *
     * @param sessionId 会话 ID
     */
    public void complete(String sessionId) {
        presence.cancel(sessionId);
        OffsetDateTime now = OffsetDateTime.now();
        sessionMapper.casSessionStatus(sessionId, SessionStatus.ENDING.name(),
                SessionStatus.COMPLETED.name(), now, now);
    }

    /**
     * 置为 FAILED。
     *
     * @param sessionId 会话 ID
     */
    public void fail(String sessionId) {
        presence.cancel(sessionId);
        OffsetDateTime now = OffsetDateTime.now();
        sessionMapper.casSessionStatus(sessionId, SessionStatus.IN_PROGRESS.name(),
                SessionStatus.FAILED.name(), now, now);
        sessionMapper.casSessionStatus(sessionId, SessionStatus.ENDING.name(),
                SessionStatus.FAILED.name(), now, now);
    }

    /**
     * 更新计划状态。
     *
     * @param sessionId 会话 ID
     * @param status    计划状态
     * @param message   可读说明
     */
    public void updatePlanStatus(String sessionId, PlanStatus status, String message) {
        sessionMapper.updatePlanStatus(sessionId, status.name(), OffsetDateTime.now());
    }

    /**
     * 更新报告状态。
     *
     * @param sessionId 会话 ID
     * @param status    报告状态
     */
    public void updateReportStatus(String sessionId, ReportStatus status) {
        sessionMapper.updateReportStatus(sessionId, status.name(), OffsetDateTime.now());
    }

    /**
     * 记录本场 B2 降级为 B1。
     *
     * @param sessionId 会话 ID
     */
    public void recordSpeechFallback(String sessionId) {
        sessionMapper.updateSpeechFallback(sessionId, SpeechMode.B1.name(), "fallback", OffsetDateTime.now());
    }

    /**
     * 在当前事务提交后排程初始计划生成（plan_version=1）。
     *
     * <p>在事务内注册 afterCommit 回调：创建事务只写 session + 初始 plan 行，
     * 保持短事务；排程发生在提交后，避免异步线程读到未提交行。排程异常只记录
     * 日志，不回滚已创建的会话。</p>
     *
     * @param sessionId 会话 ID
     */
    private void schedulePlanGenerationAfterCommit(String sessionId) {
        Runnable schedule = () -> {
            presence.armCreated(sessionId);
            try {
                planService.scheduleGenerate(sessionId, 1);
            } catch (RuntimeException ex) {
                log.error("Failed to schedule plan generation after session creation. sessionId={}",
                        sessionId, ex);
            }
        };
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            schedule.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                schedule.run();
            }
        });
    }

    private Map<String, Object> configSnapshot(int questionCount, long durationMs, String textModel, String b2Profile) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("questionCount", questionCount);
        snapshot.put("durationMs", durationMs);
        snapshot.put("silenceMs", properties.answer().silenceMs());
        snapshot.put("snapshotMinutes", properties.camera().snapshotMinutes());
        snapshot.put("ticketTtlSeconds", properties.ticket().ttlSeconds());
        snapshot.put("textModel", textModel);
        snapshot.put("b2Profile", b2Profile);
        return snapshot;
    }

    private static List<QuestionType> normaliseQuestionTypes(List<QuestionType> requested) {
        if (requested == null || requested.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_ARGUMENT, "At least one questionType is required");
        }
        List<QuestionType> ordered = new ArrayList<>();
        for (QuestionType type : List.of(QuestionType.INTRODUCTORY, QuestionType.BEHAVIOURAL, QuestionType.TECHNICAL)) {
            if (requested.contains(type)) {
                ordered.add(type);
            }
        }
        if (ordered.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_ARGUMENT, "Unsupported questionType");
        }
        return ordered;
    }

    private static boolean explicitLocalSpeech(String b2Profile) {
        return b2Profile != null && "local".equalsIgnoreCase(b2Profile.trim());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
