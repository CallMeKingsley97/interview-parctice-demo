package com.demo.interview.conversation;

/**
 * 收尾窗口的一次预约。到期后的动作由调用方放进会话串行队列。
 */
public interface WrapUpScheduler {

    /**
     * 在延迟之后执行一次。
     *
     * @param sessionId 会话 ID
     * @param delayMs   延迟毫秒，小于 0 时按 0
     * @param task      到期任务
     */
    void schedule(String sessionId, long delayMs, Runnable task);
}
