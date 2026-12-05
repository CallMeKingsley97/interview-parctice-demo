package com.demo.interview.plan.service;

import com.demo.interview.common.type.QuestionType;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 从 JD 的职责段取出考察点。开场槽仍用固定的自我介绍角度。没有职责段时退回按槽号准备的角度。
 */
public final class RoleDuties {

    private static final int MAX_CHARS = 180;
    private static final Pattern SECTION = Pattern.compile(
            "(?i)^(responsibilities|duties|岗位职责|工作职责|职责)\\s*[:：]?\\s*$");
    private static final Pattern OTHER_SECTION = Pattern.compile(
            "^(?:[A-Za-z][A-Za-z /]{0,40}|[\\u4e00-\\u9fff]{2,12})\\s*[:：]\\s*$");

    private RoleDuties() {
    }

    /**
     * 按该题型已经出现的次数取一条职责。{@code occurrence} 从 0 起。
     *
     * @param type       题型
     * @param occurrence 该题型中的序号
     * @param jdText     职位描述
     * @return 考察重点
     */
    public static String focus(QuestionType type, int occurrence, String jdText) {
        if (type == QuestionType.INTRODUCTORY) {
            return CompetencyCatalog.focus(type, 1);
        }
        List<String> duties = duties(jdText);
        if (duties.isEmpty()) {
            return CompetencyCatalog.focus(type, occurrence + 1);
        }
        return duties.get(Math.floorMod(occurrence, duties.size()));
    }

    /**
     * 能力项取职责的第一小句。没有职责时退回目录。
     *
     * @param type       题型
     * @param occurrence 该题型中的序号
     * @param jdText     职位描述
     * @return 能力项
     */
    public static String competency(QuestionType type, int occurrence, String jdText) {
        if (type == QuestionType.INTRODUCTORY) {
            return CompetencyCatalog.competency(type, 1);
        }
        List<String> duties = duties(jdText);
        if (duties.isEmpty()) {
            return CompetencyCatalog.competency(type, occurrence + 1);
        }
        String duty = duties.get(Math.floorMod(occurrence, duties.size()));
        int cut = duty.length();
        for (int i = 0; i < duty.length(); i++) {
            char c = duty.charAt(i);
            if (c == ',' || c == '.' || c == ';' || c == '，' || c == '。') {
                cut = i;
                break;
            }
        }
        String phrase = duty.substring(0, Math.min(cut, 48)).trim();
        if (phrase.length() < 3) {
            return CompetencyCatalog.competency(type, occurrence + 1);
        }
        return phrase;
    }

    /**
     * 读取职责段里的句子。
     *
     * @param jdText 职位描述
     * @return 职责，没有该段时为空
     */
    public static List<String> duties(String jdText) {
        if (jdText == null || jdText.isBlank()) {
            return List.of();
        }
        List<String> found = new ArrayList<>();
        boolean inSection = false;
        for (String raw : jdText.split("\\R")) {
            String line = raw.trim();
            if (SECTION.matcher(line).matches()) {
                inSection = true;
                continue;
            }
            if (!inSection) {
                continue;
            }
            if (line.isEmpty() || OTHER_SECTION.matcher(line).matches()) {
                if (!found.isEmpty()) {
                    break;
                }
                inSection = line.isEmpty() && found.isEmpty();
                if (!line.isEmpty()) {
                    inSection = false;
                }
                continue;
            }
            String duty = line.replaceFirst("^[-*•]\\s*", "").trim();
            if (duty.length() > MAX_CHARS) {
                duty = duty.substring(0, MAX_CHARS).trim();
            }
            if (!duty.isEmpty()) {
                found.add(duty);
            }
        }
        return List.copyOf(found);
    }
}
