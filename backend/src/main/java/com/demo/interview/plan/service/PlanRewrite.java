package com.demo.interview.plan.service;

import com.demo.interview.agent.AgentDtos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 问句不合格时留下已经通过的槽，下一轮只替换被点名的槽。
 */
public final class PlanRewrite {

    private PlanRewrite() {
    }

    /**
     * 用新响应里被点名的槽替换旧响应，其余槽和摘要留下。
     *
     * @param kept     上一轮响应，可空
     * @param incoming 这一轮响应
     * @param rewrites 要替换的槽
     * @return 合并后的响应
     */
    public static AgentDtos.PlanResponse merge(AgentDtos.PlanResponse kept, AgentDtos.PlanResponse incoming,
                                               List<AgentDtos.SlotRewrite> rewrites) {
        if (kept == null || incoming == null || incoming.slots() == null
                || kept.slots() == null || rewrites == null || rewrites.isEmpty()) {
            return incoming;
        }
        Set<Integer> replace = new HashSet<>();
        for (AgentDtos.SlotRewrite rewrite : rewrites) {
            replace.add(rewrite.slotNo());
        }
        Map<Integer, AgentDtos.SlotOutput> keptByNo = new HashMap<>();
        for (AgentDtos.SlotOutput slot : kept.slots()) {
            if (slot != null) {
                keptByNo.put(slot.slotNo(), slot);
            }
        }
        List<AgentDtos.SlotOutput> slots = new ArrayList<>(incoming.slots().size());
        for (AgentDtos.SlotOutput next : incoming.slots()) {
            if (next != null && replace.contains(next.slotNo())) {
                slots.add(next);
                continue;
            }
            AgentDtos.SlotOutput previous = next == null ? null : keptByNo.get(next.slotNo());
            slots.add(previous != null ? previous : next);
        }
        return new AgentDtos.PlanResponse(
                kept.seniority(), kept.candidateBrief(), kept.roleSummary(), kept.fitSummary(), slots);
    }

    /**
     * 把不合格的槽写成下一轮要带上的重写说明。
     *
     * @param kept  上一轮响应
     * @param fixes 要重写的槽
     * @return 重写说明
     */
    public static List<AgentDtos.SlotRewrite> notes(AgentDtos.PlanResponse kept, List<PlanValidator.SlotFix> fixes) {
        List<AgentDtos.SlotRewrite> notes = new ArrayList<>();
        if (fixes == null) {
            return notes;
        }
        for (PlanValidator.SlotFix fix : fixes) {
            String previous = "";
            if (kept != null && kept.slots() != null) {
                for (AgentDtos.SlotOutput slot : kept.slots()) {
                    if (slot != null && slot.slotNo() == fix.slotNo() && slot.question() != null) {
                        previous = slot.question();
                    }
                }
            }
            notes.add(new AgentDtos.SlotRewrite(fix.slotNo(), fix.reason(), previous));
        }
        return notes;
    }
}
