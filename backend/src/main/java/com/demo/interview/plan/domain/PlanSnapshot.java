package com.demo.interview.plan.domain;

import java.util.List;

/**
 * PlanSnapshot 评分与语音通道使用的计划快照。
 *
 * @param seniority      资历
 * @param candidateBrief 候选人简述
 * @param roleSummary    职位摘要
 * @param strengths      匹配优势
 * @param gaps           匹配缺口
 * @param questionCount  主问题数
 * @param slots          槽列表
 */
public record PlanSnapshot(
        String seniority,
        String candidateBrief,
        String roleSummary,
        List<String> strengths,
        List<String> gaps,
        int questionCount,
        List<PlanSlotView> slots) {
}
