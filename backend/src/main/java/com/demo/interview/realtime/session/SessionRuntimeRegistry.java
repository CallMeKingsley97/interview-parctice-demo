package com.demo.interview.realtime.session;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

/**
 * SessionRuntimeRegistry 会话运行时注册表。
 */
@Component
public class SessionRuntimeRegistry {

    private final ConcurrentHashMap<String, SessionRuntime> runtimes = new ConcurrentHashMap<>();

    /**
     * 获取或创建会话运行时。
     *
     * @param sessionId 会话 ID
     * @return 运行时
     */
    public SessionRuntime getOrCreate(String sessionId) {
        return runtimes.computeIfAbsent(sessionId, SessionRuntime::new);
    }

    /**
     * 获取会话运行时。
     *
     * @param sessionId 会话 ID
     * @return 运行时，不存在返回 null
     */
    public SessionRuntime get(String sessionId) {
        return runtimes.get(sessionId);
    }

    /**
     * 移除会话运行时。
     *
     * @param sessionId 会话 ID
     * @return 被移除的运行时，不存在返回 null
     */
    public SessionRuntime remove(String sessionId) {
        return runtimes.remove(sessionId);
    }

    /**
     * 当前活跃运行时数量。
     *
     * @return 数量
     */
    public int size() {
        return runtimes.size();
    }
}
