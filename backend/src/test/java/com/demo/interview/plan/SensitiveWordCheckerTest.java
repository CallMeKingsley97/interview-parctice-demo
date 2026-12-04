package com.demo.interview.plan;

import com.demo.interview.plan.service.SensitiveWordChecker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SensitiveWordChecker 词边界匹配（CR-004 回归）：age/race 不得误命中 manage/language/trace/storage。
 */
class SensitiveWordCheckerTest {

    private final SensitiveWordChecker checker = new SensitiveWordChecker();

    @ParameterizedTest
    @ValueSource(strings = {
            "Tell me how you manage a release under pressure.",
            "What languages and frameworks do you use?",
            "Walk me through how you trace a production incident.",
            "How do you plan storage capacity for a data platform?"
    })
    void substringsInsideLongerWordsDoNotMatch(String text) {
        assertThat(checker.containsSensitive(text)).as(text).isFalse();
        assertThat(checker.firstMatch(text)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "How old are you? Please state your age.",
            "What is your date of birth?",
            "Describe your marital status.",
            "What race do you identify with?",
            "Tell me about your disability."
    })
    void sensitiveTermsMatchOnWordBoundaries(String text) {
        assertThat(checker.containsSensitive(text)).as(text).isTrue();
        assertThat(checker.firstMatch(text)).isNotNull();
    }

    @Test
    void matchingIsCaseInsensitive() {
        assertThat(checker.containsSensitive("Your AGE is not relevant")).isTrue();
        assertThat(checker.containsSensitive("Your Marital Status is private")).isTrue();
        assertThat(checker.containsSensitive("Religion should not be asked")).isTrue();
    }

    @Test
    void multiWordPhraseMatchesAsAWholeBoundary() {
        assertThat(checker.containsSensitive("Please confirm date of birth before the call")).isTrue();
        assertThat(checker.containsSensitive("We do not ask dateofbirth here")).isFalse();
    }

    @Test
    void firstMatchReturnsTheMatchedTerm() {
        assertThat(checker.firstMatch("Your age and nationality are irrelevant"))
                .isIn("age", "nationality");
    }

    @Test
    void nullAndBlankAreSafe() {
        assertThat(checker.containsSensitive(null)).isFalse();
        assertThat(checker.containsSensitive("   ")).isFalse();
        assertThat(checker.firstMatch(null)).isNull();
    }

    @Test
    void ordinaryInterviewTextIsNotSensitive() {
        String text = "Tell me about a time you managed a difficult stakeholder and how you measured the outcome.";
        assertThat(checker.containsSensitive(text)).isFalse();
    }
}
