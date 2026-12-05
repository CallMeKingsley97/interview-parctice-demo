package com.demo.interview.session;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.error.ApiException;
import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.session.service.SpeechModeResolver;
import com.demo.interview.support.TestProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * SpeechModeResolver：requested / server_default / allow-client-override / b2-enabled，
 * 含 CR-005 回归：显式 B2 且 b2-enabled=false → B1 + reason=fallback。
 */
class SpeechModeResolverTest {

    private static SpeechModeResolver resolver(SpeechMode defaultMode, boolean allowOverride,
                                               boolean b2Enabled) {
        return resolver(defaultMode, allowOverride, b2Enabled, true);
    }

    private static SpeechModeResolver resolver(SpeechMode defaultMode, boolean allowOverride,
                                               boolean b2Enabled, boolean speechConfigured) {
        InterviewProperties props = TestProperties.withSpeech(TestProperties.defaults(),
                new InterviewProperties.Speech(defaultMode, allowOverride, b2Enabled, 8, 16, 128));
        if (speechConfigured) {
            props = TestProperties.withAzure(props, new InterviewProperties.Azure(
                    new InterviewProperties.Azure.Speech("test-key", "westus"),
                    props.azure().realtime(),
                    props.azure().realtimeRemote()));
        }
        return new SpeechModeResolver(props);
    }

    @Test
    void blankRequestUsesServerDefault() {
        SpeechModeResolver.Resolved resolved = resolver(SpeechMode.B1, true, true).resolve(null);
        assertThat(resolved.requested()).isEqualTo(SpeechMode.B1);
        assertThat(resolved.effective()).isEqualTo(SpeechMode.B1);
        assertThat(resolved.reason()).isEqualTo("server_default");
    }

    @Test
    void explicitValidRequestIsHonoured() {
        SpeechModeResolver.Resolved resolved = resolver(SpeechMode.B1, true, true).resolve("B2");
        assertThat(resolved.requested()).isEqualTo(SpeechMode.B2);
        assertThat(resolved.effective()).isEqualTo(SpeechMode.B2);
        assertThat(resolved.reason()).isEqualTo("requested");
    }

    @Test
    void requestIsCaseInsensitive() {
        assertThat(resolver(SpeechMode.B1, true, true).resolve("b2").effective())
                .isEqualTo(SpeechMode.B2);
    }

    @Test
    void overrideDisabledFallsBackToServerDefault() {
        SpeechModeResolver.Resolved resolved = resolver(SpeechMode.B1, false, true).resolve("B2");
        assertThat(resolved.requested()).isEqualTo(SpeechMode.B2);
        assertThat(resolved.effective()).isEqualTo(SpeechMode.B1);
        assertThat(resolved.reason()).isEqualTo("server_default");
    }

    @Test
    void cr005ExplicitB2WithSwitchOffReturnsB1AndFallbackReason() {
        SpeechModeResolver.Resolved resolved = resolver(SpeechMode.B1, true, false).resolve("B2");
        assertThat(resolved.requested()).isEqualTo(SpeechMode.B2);
        assertThat(resolved.effective()).isEqualTo(SpeechMode.B1);
        assertThat(resolved.reason()).isEqualTo("fallback");
    }

    @Test
    void b2SwitchOffDoesNotAffectExplicitB1() {
        SpeechModeResolver.Resolved resolved = resolver(SpeechMode.B1, true, false).resolve("B1");
        assertThat(resolved.effective()).isEqualTo(SpeechMode.B1);
        assertThat(resolved.reason()).isEqualTo("requested");
    }

    @Test
    void unconfiguredB1UsesB2WhenB2Enabled() {
        SpeechModeResolver.Resolved resolved = resolver(SpeechMode.B1, true, true, false).resolve("B1");
        assertThat(resolved.requested()).isEqualTo(SpeechMode.B1);
        assertThat(resolved.effective()).isEqualTo(SpeechMode.B2);
        assertThat(resolved.reason()).isEqualTo("server_default");
    }

    @Test
    void unconfiguredBlankDefaultUsesB2() {
        SpeechModeResolver.Resolved resolved = resolver(SpeechMode.B1, true, true, false).resolve(null);
        assertThat(resolved.requested()).isEqualTo(SpeechMode.B1);
        assertThat(resolved.effective()).isEqualTo(SpeechMode.B2);
        assertThat(resolved.reason()).isEqualTo("server_default");
    }

    @Test
    void unconfiguredB1StaysB1WhenB2Disabled() {
        SpeechModeResolver.Resolved resolved = resolver(SpeechMode.B1, true, false, false).resolve("B1");
        assertThat(resolved.effective()).isEqualTo(SpeechMode.B1);
        assertThat(resolved.reason()).isEqualTo("requested");
    }

    @Test
    void pageDefaultFollowsEffectiveMode() {
        assertThat(resolver(SpeechMode.B2, true, true, false).pageDefault()).isEqualTo(SpeechMode.B2);
        assertThat(resolver(SpeechMode.B1, true, true, true).pageDefault()).isEqualTo(SpeechMode.B1);
        assertThat(resolver(SpeechMode.B1, true, true, false).pageDefault()).isEqualTo(SpeechMode.B2);
        assertThat(resolver(SpeechMode.B1, true, true, true).b1Available()).isTrue();
        assertThat(resolver(SpeechMode.B1, true, true, false).b1Available()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"B3", "realtime", "  ", ""})
    void invalidOrBlankRequestIsRejectedOrDefaults(String requested) {
        SpeechModeResolver resolver = resolver(SpeechMode.B1, true, true);
        if (requested.isBlank()) {
            assertThat(resolver.resolve(requested).effective()).isEqualTo(SpeechMode.B1);
        } else {
            assertThatThrownBy(() -> resolver.resolve(requested))
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> assertThat(((ApiException) ex).errorCode().name())
                            .isEqualTo("INVALID_ARGUMENT"));
        }
    }
}
