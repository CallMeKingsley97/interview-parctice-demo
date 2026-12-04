package com.demo.interview.plan.service;

import com.demo.interview.common.type.QuestionType;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * SlotPlanner 按合同 4.5 纯文本排槽：题型与顺序固定，模型不参与。
 */
public final class SlotPlanner {

    private SlotPlanner() {
    }

    /**
     * 生成槽题型序列。
     *
     * @param selected 用户勾选题型
     * @param count    主问题数
     * @return 按槽号排列的题型
     */
    public static List<QuestionType> plan(Set<QuestionType> selected, int count) {
        if (count <= 0) {
            return List.of();
        }
        Set<QuestionType> types = selected == null || selected.isEmpty()
                ? EnumSet.noneOf(QuestionType.class)
                : EnumSet.copyOf(selected);
        List<QuestionType> result = new ArrayList<>(count);

        boolean hasIntro = types.contains(QuestionType.INTRODUCTORY);
        boolean hasBehavioural = types.contains(QuestionType.BEHAVIOURAL);
        boolean hasTechnical = types.contains(QuestionType.TECHNICAL);

        if (!hasIntro && !hasBehavioural && !hasTechnical) {
            return result;
        }
        if (hasIntro && !hasBehavioural && !hasTechnical) {
            for (int i = 0; i < count; i++) {
                result.add(QuestionType.INTRODUCTORY);
            }
            return result;
        }
        if (hasIntro) {
            result.add(QuestionType.INTRODUCTORY);
            List<QuestionType> formal = formalSequence(hasBehavioural, hasTechnical, count - 1);
            result.addAll(formal);
            return result;
        }
        result.addAll(formalSequence(hasBehavioural, hasTechnical, count));
        return result;
    }

    private static List<QuestionType> formalSequence(boolean behavioural, boolean technical, int count) {
        List<QuestionType> result = new ArrayList<>(Math.max(0, count));
        if (count <= 0) {
            return result;
        }
        if (behavioural && !technical) {
            for (int i = 0; i < count; i++) {
                result.add(QuestionType.BEHAVIOURAL);
            }
            return result;
        }
        if (technical && !behavioural) {
            for (int i = 0; i < count; i++) {
                result.add(QuestionType.TECHNICAL);
            }
            return result;
        }
        int behaviouralCount = (int) Math.ceil(count / 2.0);
        for (int i = 0; i < behaviouralCount; i++) {
            result.add(QuestionType.BEHAVIOURAL);
        }
        for (int i = behaviouralCount; i < count; i++) {
            result.add(QuestionType.TECHNICAL);
        }
        return result;
    }
}
