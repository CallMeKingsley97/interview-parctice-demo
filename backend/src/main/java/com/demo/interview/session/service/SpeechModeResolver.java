package com.demo.interview.session.service;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.type.SpeechMode;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * SpeechModeResolver 处理 requested / server_default / allow-client-override / b2-enabled。
 */
@Component
public class SpeechModeResolver {

    private final InterviewProperties properties;

    public SpeechModeResolver(InterviewProperties properties) {
        this.properties = properties;
    }

    /**
     * 解析初始请求模式。
     *
     * @param requested 客户端请求值，可空
     * @return 解析结果
     */
    public Resolved resolve(String requested) {
        return withoutAzureSpeech(resolveRequested(requested));
    }

    /**
     * 设置页应预选的模式。与 {@link #resolve(String)} 对空请求的结果一致。
     *
     * @return 生效的默认模式
     */
    public SpeechMode pageDefault() {
        return resolve(null).effective();
    }

    /**
     * Azure Speech 的 key 和 region 是否都已配置。
     *
     * @return 配置完整返回 true
     */
    public boolean b1Available() {
        return speechConfigured();
    }

    private Resolved resolveRequested(String requested) {
        SpeechMode defaultMode = properties.speech().defaultMode();
        if (requested == null || requested.isBlank()) {
            return new Resolved(defaultMode, defaultMode, "server_default");
        }
        SpeechMode parsed = parse(requested);
        if (!properties.speech().allowClientOverride()) {
            return new Resolved(parsed, defaultMode, "server_default");
        }
        if (parsed == SpeechMode.B2 && !properties.speech().b2Enabled()) {
            // 显式请求 B2 但开关关闭：按合同 §10.2 视为降级到 B1，reason=fallback。
            return new Resolved(parsed, SpeechMode.B1, "fallback");
        }
        return new Resolved(parsed, parsed, "requested");
    }

    /**
     * 本地没有 Azure Speech 凭据、并且 B2 开着时，不把生效模式留在 B1。
     * 原因用 server_default：fallback 在页面上表示已经改走 B1。
     */
    private Resolved withoutAzureSpeech(Resolved resolved) {
        if (resolved.effective() == SpeechMode.B1 && !speechConfigured() && properties.speech().b2Enabled()) {
            return new Resolved(resolved.requested(), SpeechMode.B2, "server_default");
        }
        return resolved;
    }

    private boolean speechConfigured() {
        InterviewProperties.Azure azure = properties.azure();
        InterviewProperties.Azure.Speech speech = azure == null ? null : azure.speech();
        return speech != null && notBlank(speech.key()) && notBlank(speech.region());
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static SpeechMode parse(String requested) {
        try {
            return SpeechMode.valueOf(requested.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new com.demo.interview.common.error.ApiException(
                    com.demo.interview.common.error.ErrorCode.INVALID_ARGUMENT,
                    "Unsupported speechMode: " + requested);
        }
    }

    /**
     * 解析结果。
     *
     * @param requested 请求模式
     * @param effective 生效模式
     * @param reason    原因
     */
    public record Resolved(SpeechMode requested, SpeechMode effective, String reason) {
    }
}
