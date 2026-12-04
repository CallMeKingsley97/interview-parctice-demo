package com.demo.interview.agent;

/**
 * AgentException Agent 调用失败，带任务名、可重试与超时标记。
 */
public class AgentException extends RuntimeException {

    private final String task;
    private final boolean retryable;
    private final boolean timeout;

    public AgentException(String task, String message, boolean retryable, boolean timeout) {
        super(message);
        this.task = task;
        this.retryable = retryable;
        this.timeout = timeout;
    }

    public AgentException(String task, String message, boolean retryable, boolean timeout, Throwable cause) {
        super(message, cause);
        this.task = task;
        this.retryable = retryable;
        this.timeout = timeout;
    }

    public String task() {
        return task;
    }

    public boolean retryable() {
        return retryable;
    }

    public boolean timeout() {
        return timeout;
    }
}
