package com.demo.interview.agent;

import org.springframework.stereotype.Component;

/**
 * AgentRetryPolicy 统一退避策略：200ms 固定退避，只对可重试错误生效。
 */
@Component
public class AgentRetryPolicy {

    private static final long BACKOFF_MILLIS = 200L;

    /**
     * 执行带重试的调用。
     *
     * @param attempts 总尝试次数（首次 + 重试）
     * @param action   调用
     * @param <T>      返回类型
     * @return 调用结果
     */
    public <T> T execute(int attempts, ThrowingSupplier<T> action) {
        AgentException last = null;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                return action.get();
            } catch (AgentException ex) {
                last = ex;
                if (!ex.retryable() || attempt == attempts) {
                    throw ex;
                }
                sleep(BACKOFF_MILLIS);
            }
        }
        throw last == null ? new AgentException("unknown", "Agent call failed", false, false) : last;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AgentException("unknown", "Interrupted while backing off", false, false, ex);
        }
    }

    /**
     * 可抛 AgentException 的调用。
     *
     * @param <T> 返回类型
     */
    @FunctionalInterface
    public interface ThrowingSupplier<T> {
        T get();
    }
}
