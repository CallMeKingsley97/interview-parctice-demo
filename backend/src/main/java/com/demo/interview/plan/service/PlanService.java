package com.demo.interview.plan.service;

import com.demo.interview.agent.AgentClient;
import com.demo.interview.agent.AgentDtos;
import com.demo.interview.common.config.ModelProfiles;
import com.demo.interview.common.error.ApiException;
import com.demo.interview.common.error.ErrorCode;
import com.demo.interview.common.event.PlanStatusChangedEvent;
import com.demo.interview.common.json.JsonCodec;
import com.demo.interview.common.type.PlanStatus;
import com.demo.interview.common.type.QuestionType;
import com.demo.interview.common.type.SessionStatus;
import com.demo.interview.plan.domain.PlanEntity;
import com.demo.interview.plan.domain.PlanSlotEntity;
import com.demo.interview.plan.domain.PlanSlotView;
import com.demo.interview.plan.repository.PlanMapper;
import com.demo.interview.plan.repository.PlanSlotMapper;
import com.demo.interview.session.domain.SessionEntity;
import com.demo.interview.session.repository.SessionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * PlanService 计划状态 CAS、Retry 排程与槽位 CAS 更新。
 */
@Service
public class PlanService {

    private static final Logger log = LoggerFactory.getLogger(PlanService.class);

    private final PlanMapper planMapper;
    private final PlanSlotMapper planSlotMapper;
    private final SessionMapper sessionMapper;
    private final PlanGenerationService generationService;
    private final PlanValidator planValidator;
    private final JsonCodec jsonCodec;
    private final AgentClient agentClient;

    public PlanService(PlanMapper planMapper,
                       PlanSlotMapper planSlotMapper,
                       SessionMapper sessionMapper,
                       PlanGenerationService generationService,
                       PlanValidator planValidator,
                       JsonCodec jsonCodec,
                       AgentClient agentClient) {
        this.planMapper = planMapper;
        this.planSlotMapper = planSlotMapper;
        this.sessionMapper = sessionMapper;
        this.generationService = generationService;
        this.planValidator = planValidator;
        this.jsonCodec = jsonCodec;
        this.agentClient = agentClient;
    }

    /**
     * 排程计划生成。
     *
     * @param sessionId   会话 ID
     * @param planVersion 计划版本
     */
    public void scheduleGenerate(String sessionId, int planVersion) {
        generationService.submit(sessionId, planVersion);
    }

    /**
     * Retry 计划：仅 FAILED 可重试；GENERATING 幂等 202。
     *
     * @param sessionId 会话 ID
     */
    public void retry(String sessionId) {
        SessionEntity session = requireSession(sessionId);
        if (SessionStatus.ABORTED.name().equals(session.getSessionStatus())) {
            throw new ApiException(ErrorCode.SESSION_NOT_ACTIVE, "Session has ended");
        }
        String planStatus = session.getPlanStatus();
        if (PlanStatus.INVALID_JOB.name().equals(planStatus)) {
            throw new ApiException(ErrorCode.INVALID_JOB, "The job description is not usable");
        }
        if (PlanStatus.GENERATING.name().equals(planStatus)) {
            return;
        }
        if (!PlanStatus.FAILED.name().equals(planStatus)) {
            throw new ApiException(ErrorCode.PLAN_NOT_READY, "Interview plan is not retryable");
        }
        int nextVersion = planMapper.maxVersion(sessionId) + 1;
        OffsetDateTime now = OffsetDateTime.now();
        PlanEntity latest = planMapper.findLatest(sessionId);
        int updated = latest == null ? 0 : planMapper.casStatus(sessionId, latest.getPlanVersion(),
                PlanStatus.FAILED.name(), PlanStatus.GENERATING.name(), null, null, now);
        if (latest == null || updated == 0) {
            sessionMapper.updatePlanStatus(sessionId, PlanStatus.GENERATING.name(), now);
        } else {
            PlanEntity fresh = new PlanEntity();
            fresh.setSessionId(sessionId);
            fresh.setPlanVersion(nextVersion);
            fresh.setQuestionCount(session.getQuestionCount());
            fresh.setStatus(PlanStatus.GENERATING.name());
            fresh.setCreatedAt(now);
            fresh.setUpdatedAt(now);
            planMapper.insert(fresh);
            sessionMapper.updatePlanStatus(sessionId, PlanStatus.GENERATING.name(), now);
        }
        scheduleGenerate(sessionId, nextVersion);
    }

    /**
     * 完成一个槽。
     *
     * @param sessionId 会话 ID
     * @param slotNo    槽号
     * @return 是否本次完成
     */
    public boolean completeSlot(String sessionId, int slotNo) {
        return planSlotMapper.completeSlot(sessionId, slotNo, OffsetDateTime.now()) > 0;
    }

    /**
     * CAS 增加追问次数，首次写 openGap。
     *
     * @param sessionId     会话 ID
     * @param slotNo        槽号
     * @param expectedCount 期望当前次数
     * @param gap           缺口
     * @return 成功返回 true
     */
    public boolean incrementFollowUpCount(String sessionId, int slotNo, int expectedCount,
                                          com.demo.interview.common.type.FollowGap gap) {
        return planSlotMapper.incrementFollowUpCount(sessionId, slotNo, expectedCount,
                gap == null ? null : gap.name(), OffsetDateTime.now()) > 0;
    }

    /**
     * 读取当前生效计划槽。
     *
     * @param sessionId 会话 ID
     * @return 槽视图
     */
    public List<PlanSlotView> listSlots(String sessionId) {
        PlanEntity plan = planMapper.findLatest(sessionId);
        if (plan == null) {
            return List.of();
        }
        List<PlanSlotEntity> slots = planSlotMapper.listByVersion(sessionId, plan.getPlanVersion());
        List<PlanSlotView> views = new ArrayList<>(slots.size());
        for (PlanSlotEntity slot : slots) {
            views.add(new PlanSlotView(
                    slot.getSlotNo(),
                    QuestionType.valueOf(slot.getQuestionType()),
                    slot.getFocus(),
                    slot.getCompetency(),
                    slot.getQuestion(),
                    slot.getProfileHook(),
                    slot.getFollowUpCount() == null ? 0 : slot.getFollowUpCount(),
                    slot.getOpenGap(),
                    Boolean.TRUE.equals(slot.getCompleted()),
                    slot.getQuestionZh()));
        }
        return views;
    }

    /**
     * 依据会话勾选题型构造固定槽。
     *
     * @param questionTypes 题型
     * @return 固定槽
     */
    public List<PlanSlotView> buildFixedSlots(List<QuestionType> questionTypes, int count) {
        List<QuestionType> ordered = SlotPlanner.plan(EnumSet.copyOf(questionTypes), count);
        List<PlanSlotView> slots = new ArrayList<>(ordered.size());
        for (int index = 0; index < ordered.size(); index++) {
            int slotNo = index + 1;
            QuestionType type = ordered.get(index);
            slots.add(new PlanSlotView(slotNo, type,
                    CompetencyCatalog.focus(type, slotNo), CompetencyCatalog.competency(type, slotNo),
                    null, null, 0, null, false));
        }
        return slots;
    }

    /**
     * 窗口未开时补一道主问题。失败返回 null，调用方收尾，不重试。
     *
     * @param sessionId 会话 ID
     * @return 新槽；生成或校验失败时返回 null
     */
    public PlanSlotView appendNextSlot(String sessionId) {
        SessionEntity session = sessionMapper.findById(sessionId);
        PlanEntity plan = planMapper.findLatest(sessionId);
        if (session == null || plan == null) {
            return null;
        }
        List<QuestionType> selected = parseTypes(session.getQuestionTypes());
        if (selected.isEmpty()) {
            return null;
        }
        int nextNo = planSlotMapper.listByVersion(sessionId, plan.getPlanVersion()).size() + 1;
        List<QuestionType> sequence = SlotPlanner.plan(EnumSet.copyOf(selected), nextNo);
        if (sequence.size() < nextNo) {
            return null;
        }
        QuestionType type = sequence.get(nextNo - 1);
        int occurrence = 0;
        for (int index = 0; index < nextNo - 1; index++) {
            if (sequence.get(index) == type) {
                occurrence++;
            }
        }
        String focus = RoleDuties.focus(type, occurrence, session.getJdText());
        String competency = RoleDuties.competency(type, occurrence, session.getJdText());
        AgentDtos.PlanRequest request = new AgentDtos.PlanRequest(
                session.getJobTitle(), session.getCompany(), session.getJdText(), session.getResumeText(),
                session.getLanguage(),
                List.of(new AgentDtos.SlotInput(nextNo, type, focus, competency)));
        AgentDtos.PlanResponse response;
        try {
            response = agentClient.plan(request, ModelProfiles.textModel(session.getConfigSnapshot()));
        } catch (RuntimeException ex) {
            log.warn("Continuation plan failed. sessionId={}", sessionId, ex);
            return null;
        }
        PlanSlotView expected = new PlanSlotView(nextNo, type, focus, competency, null, null, 0, null, false);
        PlanValidator.ValidationResult validation = planValidator.validate(
                response, List.of(expected), session.getResumeText());
        if (!validation.valid()) {
            log.warn("Continuation plan invalid. sessionId={}, reason={}", sessionId, validation.reason());
            return null;
        }
        PlanSlotView applied = planValidator.apply(List.of(expected), response).get(0);
        OffsetDateTime now = OffsetDateTime.now();
        PlanSlotEntity entity = new PlanSlotEntity();
        entity.setSessionId(sessionId);
        entity.setPlanVersion(plan.getPlanVersion());
        entity.setSlotNo(applied.slotNo());
        entity.setQuestionType(applied.questionType().name());
        entity.setFocus(applied.focus());
        entity.setCompetency(applied.competency());
        entity.setQuestion(applied.question());
        entity.setQuestionZh(applied.questionZh());
        entity.setProfileHook(applied.profileHook());
        entity.setFollowUpCount(0);
        entity.setCompleted(false);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        planSlotMapper.insert(entity);
        planMapper.updateQuestionCount(sessionId, plan.getPlanVersion(), nextNo, now);
        sessionMapper.updateQuestionCount(sessionId, nextNo, now);
        return applied;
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

    /**
     * 发布计划状态事件。
     *
     * @param sessionId 会话 ID
     * @param status    状态
     * @param message   说明
     */
    public void publishPlanStatus(String sessionId, PlanStatus status, String message) {
        generationService.publishStatus(sessionId, status, message);
    }

    /**
     * 校验并落库生成的计划。
     *
     * @param sessionId 会话 ID
     * @param plan      计划行
     * @param request   计划请求
     * @param response  Agent 响应
     * @return 是否成功
     */
    public boolean applyPlan(String sessionId, PlanEntity plan, AgentDtos.PlanRequest request,
                             AgentDtos.PlanResponse response) {
        SessionEntity current = sessionMapper.findById(sessionId);
        if (current == null || !SessionStatus.CREATED.name().equals(current.getSessionStatus())) {
            log.info("Plan apply skipped, session is not CREATED, sessionId={}", sessionId);
            return false;
        }
        List<PlanSlotView> expected = slotsFromRequest(request);
        PlanValidator.ValidationResult validation = planValidator.validate(response, expected, request.resumeText());
        if (!validation.valid()) {
            log.warn("Plan validation failed, sessionId={}, reason={}", sessionId, validation.reason());
            return false;
        }
        List<PlanSlotView> applied = planValidator.apply(expected, response);
        OffsetDateTime now = OffsetDateTime.now();
        String fitSummary = jsonCodec.toJson(response.fitSummary());
        planMapper.updateContent(sessionId, plan.getPlanVersion(), response.seniority(),
                response.candidateBrief(), response.roleSummary(), fitSummary,
                PlanStatus.READY.name(), null, null, now);
        for (PlanSlotView slot : applied) {
            PlanSlotEntity entity = new PlanSlotEntity();
            entity.setSessionId(sessionId);
            entity.setPlanVersion(plan.getPlanVersion());
            entity.setSlotNo(slot.slotNo());
            entity.setQuestionType(slot.questionType().name());
            entity.setFocus(slot.focus());
            entity.setCompetency(slot.competency());
            entity.setQuestion(slot.question());
            entity.setQuestionZh(slot.questionZh());
            entity.setProfileHook(slot.profileHook());
            entity.setFollowUpCount(0);
            entity.setCompleted(false);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            planSlotMapper.insert(entity);
        }
        sessionMapper.updatePlanStatus(sessionId, PlanStatus.READY.name(), now);
        generationService.publishStatus(sessionId, PlanStatus.READY, null);
        return true;
    }

    /**
     * 用请求里已经排好的考察点做校验，避免落库时又按槽号重算。
     *
     * @param request 计划请求
     * @param response Agent 响应
     * @return 检查结果
     */
    public PlanValidator.Check checkPlan(AgentDtos.PlanRequest request, AgentDtos.PlanResponse response) {
        return planValidator.check(response, slotsFromRequest(request), request.resumeText());
    }

    private static List<PlanSlotView> slotsFromRequest(AgentDtos.PlanRequest request) {
        List<PlanSlotView> slots = new ArrayList<>();
        if (request == null || request.slots() == null) {
            return slots;
        }
        for (AgentDtos.SlotInput input : request.slots()) {
            slots.add(new PlanSlotView(input.slotNo(), input.type(), input.focus(), input.competency(),
                    null, null, 0, null, false));
        }
        return slots;
    }

    /**
     * 读取槽对应题型（供重试/校验）。
     *
     * @param request 计划请求
     * @return 题型列表
     */
    public static List<QuestionType> toTypes(AgentDtos.PlanRequest request) {
        List<QuestionType> types = new ArrayList<>();
        if (request == null || request.slots() == null) {
            return types;
        }
        for (AgentDtos.SlotInput slot : request.slots()) {
            types.add(slot.type());
        }
        return types;
    }

    private SessionEntity requireSession(String sessionId) {
        SessionEntity session = sessionMapper.findById(sessionId);
        if (session == null) {
            throw new ApiException(ErrorCode.SESSION_NOT_FOUND, "Session not found: " + sessionId);
        }
        return session;
    }
}
