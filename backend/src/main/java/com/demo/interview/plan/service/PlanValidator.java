package com.demo.interview.plan.service;

import com.demo.interview.agent.AgentDtos;
import com.demo.interview.common.type.QuestionType;
import com.demo.interview.plan.domain.PlanSlotView;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * PlanValidator 校验 Agent 计划：槽数量/顺序/题型、问句、hook 连续子串、空简历 null、敏感词与字段完整性。
 */
@Component
public class PlanValidator {

    private static final Set<String> QUESTION_STARTERS = Set.of(
            "what", "how", "why", "tell", "could", "can", "would", "describe", "walk",
            "please", "explain", "share", "outline");
    private static final int MAX_BRIEF_CHARS = 4000;

    private final SensitiveWordChecker sensitiveWordChecker;

    public PlanValidator(SensitiveWordChecker sensitiveWordChecker) {
        this.sensitiveWordChecker = sensitiveWordChecker;
    }

    /**
     * 校验计划响应。
     *
     * @param response    Agent 响应
     * @param expected    后端固定槽
     * @param resumeText  简历原文，可空
     * @return 校验结果，失败时含原因
     */
    public ValidationResult validate(AgentDtos.PlanResponse response, List<PlanSlotView> expected,
                                     String resumeText) {
        return resultOf(check(response, expected, resumeText));
    }

    /**
     * 区分整份重试和只重写问句。结构问题返回 structural；问句不合格放进 fixes。
     *
     * @param response   Agent 响应
     * @param expected   后端固定槽
     * @param resumeText 简历原文，可空
     * @return 检查结果
     */
    public Check check(AgentDtos.PlanResponse response, List<PlanSlotView> expected, String resumeText) {
        if (response == null) {
            return Check.structural("Plan response is empty");
        }
        if (isBlank(response.candidateBrief())) {
            return Check.structural("candidateBrief is empty");
        }
        if (response.candidateBrief().length() > MAX_BRIEF_CHARS) {
            return Check.structural("candidateBrief is too long");
        }
        if (isBlank(response.roleSummary())) {
            return Check.structural("roleSummary is empty");
        }
        if (response.fitSummary() == null
                || response.fitSummary().strengths() == null
                || response.fitSummary().gaps() == null) {
            return Check.structural("fitSummary is incomplete");
        }
        if (response.slots() == null || response.slots().size() != expected.size()) {
            return Check.structural("Slot count does not match the backend plan");
        }
        String resume = resumeText == null ? "" : resumeText;
        boolean emptyResume = resume.isBlank();
        List<SlotFix> fixes = new ArrayList<>();

        for (int index = 0; index < expected.size(); index++) {
            PlanSlotView expectedSlot = expected.get(index);
            AgentDtos.SlotOutput output = response.slots().get(index);
            if (output == null || output.slotNo() != expectedSlot.slotNo()) {
                return Check.structural("Slot order does not match the backend plan");
            }
            if (isBlank(output.question()) || !isQuestion(output.question())) {
                fixes.add(new SlotFix(expectedSlot.slotNo(), "question is not a question"));
                continue;
            }
            if (emptyResume) {
                if (output.profileHook() != null) {
                    return Check.structural("profileHook must be null when resume is empty");
                }
            } else if (output.profileHook() != null && !output.profileHook().isBlank()
                    && !resume.contains(output.profileHook())) {
                return Check.structural("profileHook is not a contiguous resume substring");
            }
            if (sensitiveWordChecker.containsSensitive(output.question())) {
                return Check.structural("Sensitive word detected in slot " + expectedSlot.slotNo());
            }
        }
        if (sensitiveWordChecker.containsSensitive(response.candidateBrief())
                || sensitiveWordChecker.containsSensitive(response.roleSummary())) {
            return Check.structural("Sensitive word detected in plan summary");
        }
        return Check.questions(fixes);
    }

    private static ValidationResult resultOf(Check check) {
        if (check.structuralReason() != null) {
            return ValidationResult.fail(check.structuralReason());
        }
        if (!check.fixes().isEmpty()) {
            SlotFix first = check.fixes().get(0);
            return ValidationResult.fail("Slot " + first.slotNo() + " " + first.reason());
        }
        return ValidationResult.ok();
    }

    /**
     * 组装应用后的槽视图。
     *
     * @param expected 后端固定槽
     * @param response Agent 响应
     * @return 填充问句后的槽
     */
    public List<PlanSlotView> apply(List<PlanSlotView> expected, AgentDtos.PlanResponse response) {
        List<PlanSlotView> applied = new ArrayList<>(expected.size());
        for (int index = 0; index < expected.size(); index++) {
            PlanSlotView base = expected.get(index);
            AgentDtos.SlotOutput output = response.slots().get(index);
            boolean introductory = base.slotNo() == 1 && base.questionType() == QuestionType.INTRODUCTORY;
            applied.add(new PlanSlotView(
                    base.slotNo(),
                    base.questionType(),
                    base.focus(),
                    base.competency(),
                    introductory ? IntroPrompt.QUESTION : output.question(),
                    output.profileHook() == null || output.profileHook().isBlank() ? null : output.profileHook(),
                    base.followUpCount(),
                    base.openGap(),
                    base.completed(),
                    introductory ? IntroPrompt.QUESTION_ZH : displayZh(output.textZh())));
        }
        return applied;
    }

    private static String displayZh(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static boolean isQuestion(String question) {
        String trimmed = question.trim();
        if (trimmed.contains("?") || trimmed.contains("？")) {
            return true;
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        for (String starter : QUESTION_STARTERS) {
            if (lower.startsWith(starter)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /**
     * 校验结果。
     *
     * @param valid  是否通过
     * @param reason 失败原因
     */
    /**
     * 一次计划检查。structuralReason 有值时整份重试；否则 fixes 里的槽只重写问句。
     *
     * @param structuralReason 结构失败原因，通过或仅问句不合格时为 null
     * @param fixes            要重写的槽
     */
    public record Check(String structuralReason, List<SlotFix> fixes) {

        public static Check structural(String reason) {
            return new Check(reason, List.of());
        }

        public static Check questions(List<SlotFix> fixes) {
            return new Check(null, fixes);
        }

        public boolean ok() {
            return structuralReason == null && fixes.isEmpty();
        }

        public boolean rewriteable() {
            return structuralReason == null && !fixes.isEmpty();
        }

        public String reason() {
            if (structuralReason != null) {
                return structuralReason;
            }
            if (fixes.isEmpty()) {
                return null;
            }
            SlotFix first = fixes.get(0);
            return "Slot " + first.slotNo() + " " + first.reason();
        }
    }

    /**
     * 需要重写问句的槽。
     *
     * @param slotNo 槽号
     * @param reason 原因，不含槽号
     */
    public record SlotFix(int slotNo, String reason) {
    }

    public record ValidationResult(boolean valid, String reason) {

        public static ValidationResult ok() {
            return new ValidationResult(true, null);
        }

        public static ValidationResult fail(String reason) {
            return new ValidationResult(false, reason);
        }
    }

    /**
     * 题型辅助：从视图取题型。
     *
     * @param slot 槽
     * @return 题型
     */
    public static QuestionType typeOf(PlanSlotView slot) {
        return slot.questionType();
    }
}
