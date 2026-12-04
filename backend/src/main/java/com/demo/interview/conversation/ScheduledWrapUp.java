package com.demo.interview.conversation;

import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * 用面试调度器推迟收尾窗口。一场只预约一次。
 */
@Component
public class ScheduledWrapUp implements WrapUpScheduler {

    private final ThreadPoolTaskScheduler scheduler;

    public ScheduledWrapUp(ThreadPoolTaskScheduler interviewTaskScheduler) {
        this.scheduler = interviewTaskScheduler;
    }

    @Override
    public void schedule(String sessionId, long delayMs, Runnable task) {
        if (task == null || sessionId == null) {
            return;
        }
        long delay = Math.max(0L, delayMs);
        scheduler.schedule(task, Instant.now().plusMillis(delay));
    }
}
