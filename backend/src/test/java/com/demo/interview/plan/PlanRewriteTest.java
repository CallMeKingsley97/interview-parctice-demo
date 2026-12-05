package com.demo.interview.plan;

import com.demo.interview.agent.AgentDtos;
import com.demo.interview.plan.service.PlanRewrite;
import com.demo.interview.plan.service.PlanValidator;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 重写只替换被点名的槽，已经通过的问句留下。
 */
class PlanRewriteTest {

    @Test
    void mergeKeepsAcceptedQuestions() {
        AgentDtos.PlanResponse kept = plan(List.of(
                new AgentDtos.SlotOutput(1, "Tell me about yourself?", null, "介绍一下你自己？"),
                new AgentDtos.SlotOutput(2, "Execution", null, "执行")));
        AgentDtos.PlanResponse incoming = plan(List.of(
                new AgentDtos.SlotOutput(1, "A different introduction?", null, "另一句"),
                new AgentDtos.SlotOutput(2, "Explain how you would evaluate faithfulness.", null, "你如何评估？")));
        List<AgentDtos.SlotRewrite> rewrites = List.of(
                new AgentDtos.SlotRewrite(2, "question is not a question", "Execution"));

        AgentDtos.PlanResponse merged = PlanRewrite.merge(kept, incoming, rewrites);

        assertThat(merged.slots().get(0).question()).isEqualTo("Tell me about yourself?");
        assertThat(merged.slots().get(0).textZh()).isEqualTo("介绍一下你自己？");
        assertThat(merged.slots().get(1).question()).isEqualTo("Explain how you would evaluate faithfulness.");
        assertThat(merged.candidateBrief()).isEqualTo("Candidate brief");
    }

    @Test
    void notesCarryTheRejectedSentence() {
        AgentDtos.PlanResponse kept = plan(List.of(
                new AgentDtos.SlotOutput(6, "Execution", null)));
        List<AgentDtos.SlotRewrite> notes = PlanRewrite.notes(kept,
                List.of(new PlanValidator.SlotFix(6, "question is not a question")));
        assertThat(notes).containsExactly(
                new AgentDtos.SlotRewrite(6, "question is not a question", "Execution"));
    }

    private static AgentDtos.PlanResponse plan(List<AgentDtos.SlotOutput> slots) {
        return new AgentDtos.PlanResponse("mid", "Candidate brief", "Role summary",
                new AgentDtos.FitSummary(List.of("strength"), List.of("gap")), slots);
    }
}
