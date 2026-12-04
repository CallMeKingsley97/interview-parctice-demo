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
