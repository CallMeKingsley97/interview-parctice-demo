package com.demo.interview.plan;

import com.demo.interview.plan.service.JdSanitizer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * JdSanitizer 判定 INVALID_JOB：只有标题/元数据的 JD 不得调用 Agent。
 */
class JdSanitizerTest {

    private final JdSanitizer sanitizer = new JdSanitizer();

    @Test
    void jobWithSkillsSectionIsValid() {
        String jd = """
                Senior R&D Test Engineer
                Company: NEXBRIDGE RECRUITMENT PTE. LTD.
                Employment: Permanent, Full Time
                Level: Senior Executive
                Minimum experience: 3 years
                Skills
                Experimental design
                GD&T
                Reliability testing
                """;
        assertThat(sanitizer.hasRoleOrSkill(jd)).isTrue();
    }

    @Test
    void jobWithResponsibilitiesSectionIsValid() {
        String jd = """
                Data Engineer
                Company: ACME
                Responsibilities
                Build pipelines
                Own data quality
                """;
        assertThat(sanitizer.hasRoleOrSkill(jd)).isTrue();
    }

    @Test
    void jobWithTwoDescriptiveLinesAndNoSectionIsValid() {
        String jd = """
                Data Engineer
                Company: ACME
                You will build reliable pipelines for analytics.
                You will own the data quality roadmap.
                """;
        assertThat(sanitizer.hasRoleOrSkill(jd)).isTrue();
    }

    @Test
    void titleAndMetadataOnlyIsInvalid() {
        String jd = """
                Delivery Driver
                Company: ACME LOGISTICS
                Employment: Permanent
                Level: Entry
                Minimum experience: 1 year
                Location: Singapore
                """;
        assertThat(sanitizer.hasRoleOrSkill(jd)).isFalse();
    }

    @Test
    void shortJobTitleOnlyIsInvalid() {
        assertThat(sanitizer.hasRoleOrSkill("Sales")).isFalse();
        assertThat(sanitizer.hasRoleOrSkill("Customer Service Officer")).isFalse();
    }

    @Test
    void nullIsInvalid() {
        assertThat(sanitizer.hasRoleOrSkill(null)).isFalse();
    }

    @Test
    void normaliseUnifiesLineEndings() {
        assertThat(sanitizer.normalize("a\r\nb\rc\n")).isEqualTo("a\nb\nc");
    }
}
