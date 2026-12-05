package com.demo.interview.plan;

import com.demo.interview.agent.AgentDtos;
import com.demo.interview.common.type.QuestionType;
import com.demo.interview.plan.domain.PlanSlotView;
import com.demo.interview.plan.service.IntroPrompt;
import com.demo.interview.plan.service.PlanValidator;
import com.demo.interview.plan.service.SensitiveWordChecker;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PlanValidator 校验：槽数量/顺序、问句、hook 连续子串、空简历 hook 必须 null、敏感词。
 */
class PlanValidatorTest {

    private final PlanValidator validator = new PlanValidator(new SensitiveWordChecker());

    private static List<PlanSlotView> expectedSlots() {
        return List.of(
                slot(1, QuestionType.INTRODUCTORY),
                slot(2, QuestionType.BEHAVIOURAL),
                slot(3, QuestionType.BEHAVIOURAL),
                slot(4, QuestionType.TECHNICAL));
    }

    private static PlanSlotView slot(int slotNo, QuestionType type) {
        return new PlanSlotView(slotNo, type, "focus", "competency", null, null, 0, null, false);
    }

    private static AgentDtos.PlanResponse response(List<AgentDtos.SlotOutput> slots) {
        return new AgentDtos.PlanResponse("Senior", "Candidate brief", "Role summary",
                new AgentDtos.FitSummary(List.of("strength"), List.of("gap")), slots);
    }

    private static List<AgentDtos.SlotOutput> validSlots(String hook) {
        return List.of(
                new AgentDtos.SlotOutput(1, "Tell me about yourself?", hook),
                new AgentDtos.SlotOutput(2, "How do you handle conflict?", hook),
                new AgentDtos.SlotOutput(3, "Describe a difficult stakeholder.", hook),
                new AgentDtos.SlotOutput(4, "What trade-offs did you make?", hook));
    }

    private static final String RESUME =
            "Led the platform migration to Azure. Built a Python data pipeline serving 2M events daily.";

    @Test
    void validPlanWithContiguousHookPasses() {
        AgentDtos.PlanResponse plan = response(validSlots("platform migration to Azure"));
        PlanValidator.ValidationResult result = validator.validate(plan, expectedSlots(), RESUME);
        assertThat(result.valid()).isTrue();
        assertThat(result.reason()).isNull();
    }

    @Test
    void planWithoutHookPasses() {
        AgentDtos.PlanResponse plan = response(validSlots(null));
        assertThat(validator.validate(plan, expectedSlots(), RESUME).valid()).isTrue();
    }

    @Test
    void hookWhichIsNotAContiguousSubstringFails() {
        AgentDtos.PlanResponse plan = response(validSlots("platform built Azure"));
        PlanValidator.ValidationResult result = validator.validate(plan, expectedSlots(), RESUME);
        assertThat(result.valid()).isFalse();
        assertThat(result.reason()).contains("contiguous");
    }

    @Test
    void emptyResumeRequiresNullHook() {
        AgentDtos.PlanResponse withHook = response(validSlots("platform migration to Azure"));
        PlanValidator.ValidationResult failed = validator.validate(withHook, expectedSlots(), "   ");
        assertThat(failed.valid()).isFalse();
        assertThat(failed.reason()).contains("profileHook must be null");

        AgentDtos.PlanResponse withoutHook = response(validSlots(null));
        assertThat(validator.validate(withoutHook, expectedSlots(), null).valid()).isTrue();
        assertThat(validator.validate(withoutHook, expectedSlots(), "").valid()).isTrue();
    }

    @Test
    void slotCountMismatchFails() {
        AgentDtos.PlanResponse plan = response(List.of(
                new AgentDtos.SlotOutput(1, "Tell me about yourself?", null),
                new AgentDtos.SlotOutput(2, "How do you handle conflict?", null)));
        PlanValidator.ValidationResult result = validator.validate(plan, expectedSlots(), RESUME);
        assertThat(result.valid()).isFalse();
        assertThat(result.reason()).contains("Slot count");
    }

    @Test
    void slotOrderMismatchFails() {
        List<AgentDtos.SlotOutput> reordered = List.of(
                new AgentDtos.SlotOutput(2, "Tell me about yourself?", null),
                new AgentDtos.SlotOutput(1, "How do you handle conflict?", null),
                new AgentDtos.SlotOutput(3, "Describe a difficult stakeholder.", null),
                new AgentDtos.SlotOutput(4, "What trade-offs did you make?", null));
        PlanValidator.ValidationResult result = validator.validate(response(reordered), expectedSlots(), RESUME);
        assertThat(result.valid()).isFalse();
        assertThat(result.reason()).contains("Slot order");
    }

    @Test
    void nonQuestionTextFails() {
        List<AgentDtos.SlotOutput> slots = List.of(
                new AgentDtos.SlotOutput(1, "You will introduce yourself.", null),
                new AgentDtos.SlotOutput(2, "How do you handle conflict?", null),
                new AgentDtos.SlotOutput(3, "Describe a difficult stakeholder.", null),
                new AgentDtos.SlotOutput(4, "What trade-offs did you make?", null));
        PlanValidator.ValidationResult result = validator.validate(response(slots), expectedSlots(), RESUME);
        assertThat(result.valid()).isFalse();
        assertThat(result.reason()).contains("not a question");
    }

    @Test
    void questionStarterWithoutQuestionMarkPasses() {
        List<AgentDtos.SlotOutput> slots = List.of(
                new AgentDtos.SlotOutput(1, "Tell me about your career path.", null),
                new AgentDtos.SlotOutput(2, "Walk me through a hard decision.", null),
                new AgentDtos.SlotOutput(3, "Describe your biggest failure.", null),
                new AgentDtos.SlotOutput(4, "How would you prioritise these trade-offs", null));
        assertThat(validator.validate(response(slots), expectedSlots(), RESUME).valid()).isTrue();
    }

    @Test
    void spokenImperativeAndFullwidthQuestionMarkPass() {
        List<AgentDtos.SlotOutput> slots = List.of(
                new AgentDtos.SlotOutput(1, "Please introduce yourself for this role.", null),
                new AgentDtos.SlotOutput(2, "Explain how you would evaluate faithfulness.", null),
                new AgentDtos.SlotOutput(3, "Share a result you owned.", null),
                new AgentDtos.SlotOutput(4, "你如何评估检索的相关性？", null));
        assertThat(validator.validate(response(slots), expectedSlots(), RESUME).valid()).isTrue();
    }

    @Test
    void oneBadQuestionAsksToRewriteOnlyThatSlot() {
        List<AgentDtos.SlotOutput> slots = List.of(
                new AgentDtos.SlotOutput(1, "Tell me about yourself?", null),
                new AgentDtos.SlotOutput(2, "How do you handle conflict?", null),
                new AgentDtos.SlotOutput(3, "Describe a difficult stakeholder.", null),
                new AgentDtos.SlotOutput(4, "Execution", null));
        PlanValidator.Check check = validator.check(response(slots), expectedSlots(), RESUME);
        assertThat(check.rewriteable()).isTrue();
        assertThat(check.fixes()).containsExactly(new PlanValidator.SlotFix(4, "question is not a question"));
        assertThat(validator.validate(response(slots), expectedSlots(), RESUME).reason())
                .isEqualTo("Slot 4 question is not a question");
    }

    @Test
    void sensitiveWordInQuestionFails() {
        List<AgentDtos.SlotOutput> slots = List.of(
                new AgentDtos.SlotOutput(1, "What is your age?", null),
                new AgentDtos.SlotOutput(2, "How do you handle conflict?", null),
                new AgentDtos.SlotOutput(3, "Describe a difficult stakeholder.", null),
                new AgentDtos.SlotOutput(4, "What trade-offs did you make?", null));
        PlanValidator.ValidationResult result = validator.validate(response(slots), expectedSlots(), RESUME);
        assertThat(result.valid()).isFalse();
        assertThat(result.reason()).contains("Sensitive word");
    }

    @Test
    void sensitiveWordInCandidateBriefOrRoleSummaryFails() {
        AgentDtos.PlanResponse brief = new AgentDtos.PlanResponse("Senior",
                "Married candidate with two children", "Role summary",
                new AgentDtos.FitSummary(List.of(), List.of()), validSlots(null));
        assertThat(validator.validate(brief, expectedSlots(), RESUME).valid()).isFalse();

        AgentDtos.PlanResponse role = new AgentDtos.PlanResponse("Senior", "Candidate brief",
                "Requires nationality check", new AgentDtos.FitSummary(List.of(), List.of()),
                validSlots(null));
        assertThat(validator.validate(role, expectedSlots(), RESUME).valid()).isFalse();
    }

    @Test
    void missingRequiredFieldsFail() {
        assertThat(validator.validate(null, expectedSlots(), RESUME).valid()).isFalse();

        AgentDtos.PlanResponse blankBrief = new AgentDtos.PlanResponse("Senior", " ", "Role",
                new AgentDtos.FitSummary(List.of(), List.of()), validSlots(null));
        assertThat(validator.validate(blankBrief, expectedSlots(), RESUME).valid()).isFalse();

        AgentDtos.PlanResponse blankRole = new AgentDtos.PlanResponse("Senior", "Brief", null,
                new AgentDtos.FitSummary(List.of(), List.of()), validSlots(null));
        assertThat(validator.validate(blankRole, expectedSlots(), RESUME).valid()).isFalse();

        AgentDtos.PlanResponse noFit = new AgentDtos.PlanResponse("Senior", "Brief", "Role",
                null, validSlots(null));
        assertThat(validator.validate(noFit, expectedSlots(), RESUME).valid()).isFalse();
    }

    @Test
    void candidateBriefLongerThanLimitFails() {
        AgentDtos.PlanResponse tooLong = new AgentDtos.PlanResponse("Senior",
                "x".repeat(4001), "Role",
                new AgentDtos.FitSummary(List.of(), List.of()), validSlots(null));
        assertThat(validator.validate(tooLong, expectedSlots(), RESUME).valid()).isFalse();
    }

    @Test
    void applyFillsQuestionAndHookFromAgentResponse() {
        AgentDtos.PlanResponse plan = response(validSlots("platform migration to Azure"));
        List<PlanSlotView> applied = validator.apply(expectedSlots(), plan);
        assertThat(applied).hasSize(4);
        assertThat(applied.get(0).question()).isEqualTo(IntroPrompt.QUESTION);
        assertThat(applied.get(0).profileHook()).isEqualTo("platform migration to Azure");
        assertThat(applied.get(0).slotNo()).isEqualTo(1);
        assertThat(applied.get(0).questionType()).isEqualTo(QuestionType.INTRODUCTORY);
        assertThat(applied.get(0).questionZh()).isEqualTo(IntroPrompt.QUESTION_ZH);
    }

    @Test
    void applyKeepsChineseReferenceAndIgnoresItForTheEnglishQuestionCheck() {
        List<AgentDtos.SlotOutput> slots = List.of(
                new AgentDtos.SlotOutput(1, "Tell me about yourself?", null, "  请介绍一下你自己。  "),
                new AgentDtos.SlotOutput(2, "How do you handle conflict?", null, "   "),
                new AgentDtos.SlotOutput(3, "Describe a difficult stakeholder.", null, null),
                new AgentDtos.SlotOutput(4, "What trade-offs did you make?", null, "你做了哪些取舍？"));
        AgentDtos.PlanResponse plan = response(slots);
        assertThat(validator.validate(plan, expectedSlots(), "").valid()).isTrue();
        List<PlanSlotView> applied = validator.apply(expectedSlots(), plan);
        assertThat(applied.get(0).question()).isEqualTo(IntroPrompt.QUESTION);
        assertThat(applied.get(0).questionZh()).isEqualTo(IntroPrompt.QUESTION_ZH);
        assertThat(applied.get(1).questionZh()).isNull();
        assertThat(applied.get(3).questionZh()).isEqualTo("你做了哪些取舍？");
    }

    @Test
    void applyNormalisesBlankHookToNull() {
        AgentDtos.PlanResponse plan = response(validSlots("   "));
        List<PlanSlotView> applied = validator.apply(expectedSlots(), plan);
        assertThat(applied.get(0).profileHook()).isNull();
    }

    @Test
    void applyReplacesOnlyTheFirstIntroductoryQuestion() {
        List<PlanSlotView> expected = List.of(
                slot(1, QuestionType.INTRODUCTORY),
                slot(2, QuestionType.INTRODUCTORY));
        AgentDtos.PlanResponse plan = response(List.of(
                new AgentDtos.SlotOutput(1, "What project led you here?", null, "你为什么来？"),
                new AgentDtos.SlotOutput(2, "What did you do after that role?", null, "后来呢？")));
        List<PlanSlotView> applied = validator.apply(expected, plan);
        assertThat(applied.get(0).question()).isEqualTo(IntroPrompt.QUESTION);
        assertThat(applied.get(0).questionZh()).isEqualTo(IntroPrompt.QUESTION_ZH);
        assertThat(applied.get(1).question()).isEqualTo("What did you do after that role?");
        assertThat(applied.get(1).questionZh()).isEqualTo("后来呢？");
    }
}
