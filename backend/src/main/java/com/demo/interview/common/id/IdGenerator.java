package com.demo.interview.common.id;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * 时间有序的短 ID：前缀 + 毫秒时间戳 + SecureRandom 随机串。
 *
 * <p>ID 不承载业务含义；随机串保证单进程内碰撞概率可忽略。</p>
 */
@Component
public class IdGenerator {

    private static final String SESSION_PREFIX = "ses_";
    private static final String TURN_PREFIX = "turn_";
    private static final String REQUEST_PREFIX = "req_";
    private static final String EVENT_PREFIX = "evt_";
    private static final String AUDIO_PREFIX = "aud_";
    private static final int RANDOM_BYTES = 9;

    private final SecureRandom random = new SecureRandom();

    public String sessionId() {
        return next(SESSION_PREFIX);
    }

    public String turnId() {
        return next(TURN_PREFIX);
    }

    public String requestId() {
        return next(REQUEST_PREFIX);
    }

    public String eventId() {
        return next(EVENT_PREFIX);
    }

    public String audioId() {
        return next(AUDIO_PREFIX);
    }

    private String next(String prefix) {
        byte[] bytes = new byte[RANDOM_BYTES];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return prefix + Long.toString(System.currentTimeMillis(), 36) + token;
    }
}
