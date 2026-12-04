package com.demo.interview.plan.service;

import com.demo.interview.common.type.QuestionType;

import java.util.ArrayList;
import java.util.List;

/**
 * CompetencyCatalog 按题型与序号固定 focus / competency，不接受 Agent 改写。
 */
public final class CompetencyCatalog {

    private CompetencyCatalog() {
    }

    /**
     * 取重点。
     *
     * @param type   题型
     * @param slotNo 槽号
     * @return 考察重点
     */
    public static String focus(QuestionType type, int slotNo) {
        return switch (type) {
            case INTRODUCTORY -> "Career background and motivation";
            case BEHAVIOURAL -> behaviouralFocus(slotNo);
            case TECHNICAL -> technicalFocus(slotNo);
        };
    }

    /**
     * 取能力项。
     *
     * @param type   题型
     * @param slotNo 槽号
     * @return 能力项
     */
    public static String competency(QuestionType type, int slotNo) {
        return switch (type) {
            case INTRODUCTORY -> "Communication";
            case BEHAVIOURAL -> behaviouralCompetency(slotNo);
            case TECHNICAL -> technicalCompetency(slotNo);
        };
    }

    private static String behaviouralFocus(int slotNo) {
        return switch (slotNo % 2) {
            case 1 -> "Collaboration under pressure";
            default -> "Ownership of an outcome";
        };
    }

    private static String behaviouralCompetency(int slotNo) {
        return switch (slotNo % 2) {
            case 1 -> "Teamwork";
            default -> "Accountability";
        };
    }

    private static String technicalFocus(int slotNo) {
        return switch (slotNo % 2) {
            case 1 -> "A decision this role has to make";
            default -> "How this role's work gets done";
        };
    }

    private static String technicalCompetency(int slotNo) {
        return switch (slotNo % 2) {
            case 1 -> "Judgment";
            default -> "Execution";
        };
    }

    /**
     * 组合默认重点列表（供测试或诊断使用）。
     *
     * @param type  题型
     * @param count 数量
     * @return 列表
     */
    public static List<String> focusList(QuestionType type, int count) {
        List<String> values = new ArrayList<>(count);
        for (int slotNo = 1; slotNo <= count; slotNo++) {
            values.add(focus(type, slotNo));
        }
        return values;
    }
}
