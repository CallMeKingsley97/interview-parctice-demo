package com.demo.interview.plan;

import com.demo.interview.common.type.QuestionType;
import com.demo.interview.plan.service.CompetencyCatalog;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 专业题角度只描述这个岗位的工作，不绑定软件设计或排障。
 */
class CompetencyCatalogTest {

    @Test
    void technicalAnglesDescribeThisRole() {
        assertThat(CompetencyCatalog.focus(QuestionType.TECHNICAL, 1))
                .isEqualTo("A decision this role has to make");
        assertThat(CompetencyCatalog.focus(QuestionType.TECHNICAL, 2))
                .isEqualTo("How this role's work gets done");
        assertThat(CompetencyCatalog.competency(QuestionType.TECHNICAL, 1)).isEqualTo("Judgment");
        assertThat(CompetencyCatalog.competency(QuestionType.TECHNICAL, 2)).isEqualTo("Execution");
        assertThat(CompetencyCatalog.focus(QuestionType.TECHNICAL, 3))
                .isEqualTo(CompetencyCatalog.focus(QuestionType.TECHNICAL, 1));
        assertThat(CompetencyCatalog.focus(QuestionType.TECHNICAL, 1))
                .isNotEqualTo(CompetencyCatalog.focus(QuestionType.TECHNICAL, 2));
    }

    @Test
    void technicalAnglesDoNotNameSoftwareWork() {
        String combined = CompetencyCatalog.focus(QuestionType.TECHNICAL, 1)
                + CompetencyCatalog.focus(QuestionType.TECHNICAL, 2)
                + CompetencyCatalog.competency(QuestionType.TECHNICAL, 1)
                + CompetencyCatalog.competency(QuestionType.TECHNICAL, 2);
        assertThat(combined).doesNotContain("System design").doesNotContain("Debugging");
    }

    @Test
    void behaviouralAnglesStayPut() {
        assertThat(CompetencyCatalog.focus(QuestionType.BEHAVIOURAL, 1))
                .isEqualTo("Collaboration under pressure");
        assertThat(CompetencyCatalog.focus(QuestionType.BEHAVIOURAL, 2))
                .isEqualTo("Ownership of an outcome");
        assertThat(CompetencyCatalog.competency(QuestionType.BEHAVIOURAL, 1)).isEqualTo("Teamwork");
        assertThat(CompetencyCatalog.competency(QuestionType.BEHAVIOURAL, 2)).isEqualTo("Accountability");
    }
}
