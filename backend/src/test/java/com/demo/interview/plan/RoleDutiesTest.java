package com.demo.interview.plan;

import com.demo.interview.common.type.QuestionType;
import com.demo.interview.plan.service.CompetencyCatalog;
import com.demo.interview.plan.service.RoleDuties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 行为题和专业题的考察点来自 JD 职责，用完再从头。开场槽不拿职责。
 */
class RoleDutiesTest {

    private static final String JD = """
            Skills:
            Large Language Models

            Responsibilities:
            Build LLM applications, including RAG pipelines and tool-calling agents.
            Design hybrid retrieval over vector databases, and evaluate faithfulness and relevance.
            Fine-tune and serve models for document question answering and internal assistants.

            Employment: Full Time
            """;

    @Test
    void dutiesComeFromTheResponsibilitiesSection() {
        assertThat(RoleDuties.duties(JD)).containsExactly(
                "Build LLM applications, including RAG pipelines and tool-calling agents.",
                "Design hybrid retrieval over vector databases, and evaluate faithfulness and relevance.",
                "Fine-tune and serve models for document question answering and internal assistants.");
    }

    @Test
    void technicalSlotsWalkTheDuties() {
        assertThat(RoleDuties.focus(QuestionType.TECHNICAL, 0, JD))
                .startsWith("Build LLM applications");
        assertThat(RoleDuties.focus(QuestionType.TECHNICAL, 1, JD))
                .startsWith("Design hybrid retrieval");
        assertThat(RoleDuties.focus(QuestionType.TECHNICAL, 3, JD))
                .startsWith("Build LLM applications");
        assertThat(RoleDuties.competency(QuestionType.TECHNICAL, 0, JD))
                .isEqualTo("Build LLM applications");
    }

    @Test
    void introductorySlotStaysOnTheFixedAngle() {
        assertThat(RoleDuties.focus(QuestionType.INTRODUCTORY, 0, JD))
                .isEqualTo(CompetencyCatalog.focus(QuestionType.INTRODUCTORY, 1));
    }

    @Test
    void missingSectionFallsBackToTheCatalog() {
        assertThat(RoleDuties.focus(QuestionType.TECHNICAL, 1, "Build things."))
                .isEqualTo(CompetencyCatalog.focus(QuestionType.TECHNICAL, 2));
    }
}
