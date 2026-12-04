package com.demo.interview.conversation;

import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

/**
 * 用面试调度器推迟当前题的回答提交。新的预约会取消同一会话还没触发的上一次。
 */
@Component
public class ScheduledAnswerSilence implements AnswerSilenceScheduler {

    private final ThreadPoolTaskScheduler scheduler;
    private final ConcurrentHashMap<String, ScheduledFuture<?>> pending = new ConcurrentHashMap<>();

    public ScheduledAnswerSilence(ThreadPoolTaskScheduler interviewTaskScheduler) {
        this.scheduler = interviewTaskScheduler;
    }

    @Override
    public void schedule(String sessionId, int generation, long delayMs, Runnable task) {
        if (task == null || sessionId == null || generation < 0) {
            return;
        }
        long delay = Math.max(0L, delayMs);
        ScheduledFuture<?> next = scheduler.schedule(task, Instant.now().plusMillis(delay));
        ScheduledFuture<?> previous = pending.put(sessionId, next);
        if (previous != null && previous != next) {
            previous.cancel(false);
        }
    }
}
