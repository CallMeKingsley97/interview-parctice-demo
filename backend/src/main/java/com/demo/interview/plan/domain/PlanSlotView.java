package com.demo.interview.plan.domain;

import com.demo.interview.common.type.QuestionType;
import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * PlanSlotView 前端与编排器可见的主问题槽视图。
 *
 * @param slotNo        槽号，1 起
 * @param questionType  题型
 * @param focus         考察重点
 * @param competency    能力项
 * @param question      主问题
 * @param profileHook   简历原文钩子，可为 null
 * @param followUpCount 已追问次数 0..2
 * @param openGap       已记录缺口，可为 null
 * @param completed     是否已完成
 * @param questionZh    主问题的中文参考，可为 null。不进入评分和口播 JSON
 */
public record PlanSlotView(
        int slotNo,
        QuestionType questionType,
        String focus,
        String competency,
        String question,
        String profileHook,
        int followUpCount,
        String openGap,
        boolean completed,
        @JsonIgnore String questionZh) {

    public PlanSlotView(int slotNo, QuestionType questionType, String focus, String competency,
                        String question, String profileHook, int followUpCount, String openGap,
                        boolean completed) {
        this(slotNo, questionType, focus, competency, question, profileHook, followUpCount, openGap,
                completed, null);
    }
}
