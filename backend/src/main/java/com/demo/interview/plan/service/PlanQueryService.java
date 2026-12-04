package com.demo.interview.plan.service;

import com.demo.interview.common.type.PlanStatus;
import com.demo.interview.common.type.QuestionType;
import com.demo.interview.plan.domain.PlanEntity;
import com.demo.interview.plan.domain.PlanSlotEntity;
import com.demo.interview.plan.domain.PlanSlotView;
import com.demo.interview.plan.domain.PlanSnapshot;
import com.demo.interview.plan.repository.PlanMapper;
import com.demo.interview.plan.repository.PlanSlotMapper;
import com.demo.interview.common.json.JsonCodec;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * PlanQueryService 读取计划快照与槽视图。
 */
@Service
public class PlanQueryService {

    private final PlanMapper planMapper;
    private final PlanSlotMapper planSlotMapper;
    private final JsonCodec jsonCodec;

    public PlanQueryService(PlanMapper planMapper, PlanSlotMapper planSlotMapper, JsonCodec jsonCodec) {
        this.planMapper = planMapper;
        this.planSlotMapper = planSlotMapper;
        this.jsonCodec = jsonCodec;
    }

    /**
     * 读取计划快照。
     *
     * @param sessionId 会话 ID
     * @return 快照
     */
    public PlanSnapshot loadSnapshot(String sessionId) {
        PlanEntity plan = planMapper.findLatest(sessionId);
        List<PlanSlotView> slots = listSlots(sessionId);
        if (plan == null) {
            return new PlanSnapshot(null, null, null, List.of(), List.of(), 0, slots);
        }
        FitSummary fit = parseFit(plan.getFitSummary());
        return new PlanSnapshot(plan.getSeniority(), plan.getCandidateBrief(), plan.getRoleSummary(),
                fit.strengths(), fit.gaps(),
                plan.getQuestionCount() == null ? slots.size() : plan.getQuestionCount(), slots);
    }

    /**
     * 列出当前计划槽。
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
            views.add(new PlanSlotView(slot.getSlotNo(), QuestionType.valueOf(slot.getQuestionType()),
                    slot.getFocus(), slot.getCompetency(), slot.getQuestion(), slot.getProfileHook(),
                    slot.getFollowUpCount() == null ? 0 : slot.getFollowUpCount(), slot.getOpenGap(),
                    Boolean.TRUE.equals(slot.getCompleted()), slot.getQuestionZh()));
        }
        return views;
    }

    /**
     * 读取当前计划行。
     *
     * @param sessionId 会话 ID
     * @return 计划行或 null
     */
    public PlanEntity findPlan(String sessionId) {
        return planMapper.findLatest(sessionId);
    }

    /**
     * 计划是否 READY。
     *
     * @param sessionId 会话 ID
     * @return READY 返回 true
     */
    public boolean isReady(String sessionId) {
        PlanEntity plan = planMapper.findLatest(sessionId);
        return plan != null && PlanStatus.READY.name().equals(plan.getStatus());
    }

    private FitSummary parseFit(String fitSummaryJson) {
        if (fitSummaryJson == null || fitSummaryJson.isBlank()) {
            return new FitSummary(List.of(), List.of());
        }
        try {
            FitSummary fit = jsonCodec.fromJson(fitSummaryJson, FitSummary.class);
            return fit == null ? new FitSummary(List.of(), List.of()) : fit;
        } catch (RuntimeException ex) {
            return new FitSummary(List.of(), List.of());
        }
    }

    /**
     * 匹配摘要。
     *
     * @param strengths 优势
     * @param gaps      缺口
     */
    public record FitSummary(List<String> strengths, List<String> gaps) {
    }
}
