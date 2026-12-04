package com.demo.interview.conversation;

/**
 * 当前题回答的静音合并计时。识别器负责断句，这里只负责「这一题什么时候提交」。
 */
public interface AnswerSilenceScheduler {

    /**
     * 在静音窗口之后执行提交。同一会话后一次预约会使更早的代次失效，由调用方核对代次。
     *
     * @param sessionId  会话 ID
     * @param generation 预约时的静音代次
     * @param delayMs    延迟毫秒
     * @param task       到期任务
     */
    void schedule(String sessionId, int generation, long delayMs, Runnable task);
}
