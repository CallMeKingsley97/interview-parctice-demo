package com.demo.interview.plan.service;

import com.demo.interview.agent.AgentClient;
import com.demo.interview.agent.AgentDtos;
import com.demo.interview.agent.AgentException;
import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.config.ModelProfiles;
import com.demo.interview.common.event.PlanStatusChangedEvent;
import com.demo.interview.common.type.PlanStatus;
import com.demo.interview.common.type.QuestionType;
import com.demo.interview.common.type.SessionStatus;
import com.demo.interview.plan.domain.PlanEntity;
import com.demo.interview.plan.repository.PlanMapper;
import com.demo.interview.session.domain.SessionEntity;
import com.demo.interview.session.repository.SessionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * PlanGenerationService 异步生成计划：JD 清洗、固定槽、Agent 首次+3 重试、校验、落库与状态事件。
 */
@Service
public class PlanGenerationService {

    private static final Logger log = LoggerFactory.getLogger(PlanGenerationService.class);

    private final PlanMapper planMapper;
    private final SessionMapper sessionMapper;
    private final PlanService planService;
    private final JdSanitizer jdSanitizer;
    private final AgentClient agentClient;
    private final InterviewProperties properties;
    private final Executor planExecutor;
    private final ApplicationEventPublisher eventPublisher;

    public PlanGenerationService(PlanMapper planMapper,
                                 SessionMapper sessionMapper,
                                 @Lazy PlanService planService,
                                 JdSanitizer jdSanitizer,
                                 AgentClient agentClient,
                                 InterviewProperties properties,
                                 @Qualifier("planExecutor") Executor planExecutor,
                                 ApplicationEventPublisher eventPublisher) {
        this.planMapper = planMapper;
        this.sessionMapper = sessionMapper;
        this.planService = planService;
        this.jdSanitizer = jdSanitizer;
        this.agentClient = agentClient;
        this.properties = properties;
        this.planExecutor = planExecutor;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 提交异步计划任务。
     *
     * @param sessionId   会话 ID
     * @param planVersion 版本
     */
    public void submit(String sessionId, int planVersion) {
        try {
            planExecutor.execute(() -> generate(sessionId, planVersion));
        } catch (RejectedExecutionException ex) {
            log.error("Plan queue rejected task, sessionId={}", sessionId);
            markFailed(sessionId, planVersion, "Plan queue is full");
        }
    }

    /**
     * 生成计划。
     *
     * @param sessionId   会话 ID
     * @param planVersion 版本
     */
    public void generate(String sessionId, int planVersion) {
        SessionEntity session = sessionMapper.findById(sessionId);
        PlanEntity plan = planMapper.findByVersion(sessionId, planVersion);
        if (session == null || plan == null) {
            log.warn("Plan generation skipped, missing rows, sessionId={}", sessionId);
            return;
        }
        if (!jdSanitizer.hasRoleOrSkill(session.getJdText())) {
            markInvalidJob(sessionId, planVersion);
            return;
        }
        List<QuestionType> types = parseTypes(session.getQuestionTypes());
        int questionCount = plannedCount(session);
        List<AgentDtos.SlotInput> inputs = new ArrayList<>(questionCount);
        int slotNo = 1;
        int behavioural = 0;
        int technical = 0;
        for (QuestionType type : SlotPlanner.plan(java.util.EnumSet.copyOf(types), questionCount)) {
            int occurrence = switch (type) {
                case BEHAVIOURAL -> behavioural++;
                case TECHNICAL -> technical++;
                default -> 0;
            };
            inputs.add(new AgentDtos.SlotInput(slotNo, type,
                    RoleDuties.focus(type, occurrence, session.getJdText()),
                    RoleDuties.competency(type, occurrence, session.getJdText())));
            slotNo++;
        }
        List<AgentDtos.SlotRewrite> rewrites = List.of();
        AgentDtos.PlanResponse kept = null;

        int attempts = Math.max(1, properties.plan().maxRetries() + 1);
        String lastError = "Plan generation failed";
        for (int attempt = 1; attempt <= attempts; attempt++) {
            if (aborted(sessionId)) {
                return;
            }
            AgentDtos.PlanRequest request = new AgentDtos.PlanRequest(
                    session.getJobTitle(), session.getCompany(), session.getJdText(), session.getResumeText(),
                    session.getLanguage(), inputs, rewrites);
            try {
                AgentDtos.PlanResponse response = agentClient.plan(request,
                        ModelProfiles.textModel(session.getConfigSnapshot()));
                AgentDtos.PlanResponse merged = PlanRewrite.merge(kept, response, rewrites);
                PlanValidator.Check check = planService.checkPlan(request, merged);
                if (check.ok() && planService.applyPlan(sessionId, plan, request, merged)) {
                    return;
                }
                if (aborted(sessionId)) {
                    return;
                }
                lastError = check.reason() == null ? "Plan validation failed" : check.reason();
                if (check.rewriteable()) {
                    kept = merged;
                    rewrites = PlanRewrite.notes(merged, check.fixes());
                    log.info("Plan will rewrite slots. sessionId={}, slots={}", sessionId, rewrites);
                } else {
                    kept = null;
                    rewrites = List.of();
                }
            } catch (AgentException ex) {
                if (aborted(sessionId)) {
                    return;
                }
                lastError = ex.getMessage();
                if (!ex.retryable()) {
                    break;
                }
            }
            if (aborted(sessionId)) {
                return;
            }
            log.warn("Plan attempt failed, sessionId={}, attempt={}, error={}", sessionId, attempt, lastError);
            if (attempt < attempts && !park(backoffMillis(attempt))) {
                lastError = "Plan generation interrupted";
                break;
            }
        }
        if (aborted(sessionId)) {
            return;
        }
        markFailed(sessionId, planVersion, lastError);
    }

    /**
     * 发布计划状态事件。
     *
     * @param sessionId 会话 ID
     * @param status    状态
     * @param message   说明
     */
    public void publishStatus(String sessionId, PlanStatus status, String message) {
        eventPublisher.publishEvent(new PlanStatusChangedEvent(sessionId, status, message));
    }

    @Transactional
    protected void markInvalidJob(String sessionId, int planVersion) {
        OffsetDateTime now = OffsetDateTime.now();
        planMapper.casStatus(sessionId, planVersion, PlanStatus.GENERATING.name(),
                PlanStatus.INVALID_JOB.name(), "INVALID_JOB", "JD has no responsibilities or skills", now);
        sessionMapper.updatePlanStatus(sessionId, PlanStatus.INVALID_JOB.name(), now);
        publishStatus(sessionId, PlanStatus.INVALID_JOB, "JD has no responsibilities or skills");
    }

    @Transactional
    protected void markFailed(String sessionId, int planVersion, String message) {
        OffsetDateTime now = OffsetDateTime.now();
        planMapper.casStatus(sessionId, planVersion, PlanStatus.GENERATING.name(),
                PlanStatus.FAILED.name(), "PLAN_FAILED", truncate(message), now);
        sessionMapper.updatePlanStatus(sessionId, PlanStatus.FAILED.name(), now);
        publishStatus(sessionId, PlanStatus.FAILED, truncate(message));
    }

    /**
     * 第 1 次失败后再等基数，之后 2 倍、4 倍。基数为 0 时不等待，单测用这个跳过睡眠。
     *
     * @param attempt 刚失败的是第几次，从 1 开始
     * @return 等待毫秒
     */
    private long backoffMillis(int attempt) {
        long base = Math.max(0L, properties.plan().retryBackoffMs());
        if (base == 0 || attempt < 1) {
            return 0L;
        }
        int shift = Math.min(attempt - 1, 3);
        return base << shift;
    }

    /**
     * @param millis 等待毫秒
     * @return 没被中断时返回 true
     */
    private static boolean park(long millis) {
        if (millis <= 0) {
            return true;
        }
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("Plan retry backoff interrupted");
            return false;
        }
    }

    private boolean aborted(String sessionId) {
        SessionEntity current = sessionMapper.findById(sessionId);
        return current == null || SessionStatus.ABORTED.name().equals(current.getSessionStatus());
    }

    private int plannedCount(SessionEntity session) {
        Integer stored = session.getQuestionCount();
        if (stored != null && stored > 0) {
            return stored;
        }
        long duration = session.getDurationMs() == null || session.getDurationMs() <= 0
                ? properties.session().durationMs() : session.getDurationMs();
        return QuestionBudget.initialCount(duration,
                properties.plan().minQuestions(), properties.plan().questionSeconds());
    }

    private static List<QuestionType> parseTypes(String questionTypes) {
        List<QuestionType> types = new ArrayList<>();
        if (questionTypes == null || questionTypes.isBlank()) {
            return types;
        }
        for (String token : questionTypes.split(",")) {
            if (!token.isBlank()) {
                types.add(QuestionType.valueOf(token.trim()));
            }
        }
        return types;
    }

    private static String truncate(String message) {
        if (message == null) {
            return null;
        }
        return message.length() <= 480 ? message : message.substring(0, 480);
    }
}
