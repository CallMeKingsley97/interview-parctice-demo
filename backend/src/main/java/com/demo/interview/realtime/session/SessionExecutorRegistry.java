package com.demo.interview.realtime.session;

import com.demo.interview.common.config.InterviewProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * SessionExecutorRegistry 每会话串行执行器。
 *
 * <p>每个 session 拥有一个有界 MPSC 队列与 running 标志；worker 来自全局
 * {@code conversationExecutor}。同一 session 同时最多一个任务，不同 session 完全并行。
 * 控制动作（PING/PONG/BARGE_IN/cancelTurn）不进入本队列。</p>
 */
@Component
public class SessionExecutorRegistry {

    private static final Logger log = LoggerFactory.getLogger(SessionExecutorRegistry.class);

    private final Executor conversationExecutor;
    private final int perSessionQueueCapacity;
    private final ConcurrentHashMap<String, SessionQueue> queues = new ConcurrentHashMap<>();

    public SessionExecutorRegistry(@Qualifier("conversationExecutor") Executor conversationExecutor,
                                   InterviewProperties properties) {
        this.conversationExecutor = conversationExecutor;
        this.perSessionQueueCapacity = Math.max(1, properties.conversation().perSessionQueue());
    }

    /**
     * 提交会话任务；同会话严格串行。
     *
     * @param sessionId 会话 ID
     * @param task      任务
     */
    public void submit(String sessionId, Runnable task) {
        if (task == null) {
            return;
        }
        SessionQueue queue = queues.computeIfAbsent(sessionId,
                key -> new SessionQueue(perSessionQueueCapacity));
        if (queue.closed) {
            log.debug("Session queue already closed, dropping task. sessionId={}", sessionId);
            return;
        }
        if (!queue.tasks.offer(task)) {
            log.error("Per-session queue is full, dropping task. sessionId={}, capacity={}",
                    sessionId, perSessionQueueCapacity);
            return;
        }
        schedule(sessionId, queue);
    }

    /**
     * 当前会话排队任务数。
     *
     * @param sessionId 会话 ID
     * @return 队列深度
     */
    public int queueDepth(String sessionId) {
        SessionQueue queue = queues.get(sessionId);
        return queue == null ? 0 : queue.tasks.size();
    }

    /**
     * 关闭并清空会话队列；已提交但未执行的任务不再执行。
     *
     * @param sessionId 会话 ID
     */
    public void close(String sessionId) {
        SessionQueue queue = queues.remove(sessionId);
        if (queue != null) {
            queue.closed = true;
            queue.tasks.clear();
        }
    }

    private void schedule(String sessionId, SessionQueue queue) {
        if (!queue.running.compareAndSet(false, true)) {
            return;
        }
        try {
            conversationExecutor.execute(() -> drain(sessionId, queue));
        } catch (RejectedExecutionException ex) {
            queue.running.set(false);
            log.error("Conversation executor rejected task. sessionId={}", sessionId, ex);
        }
    }

    private void drain(String sessionId, SessionQueue queue) {
        for (;;) {
            Runnable task = queue.tasks.poll();
            if (task == null) {
                queue.running.set(false);
                if (queue.tasks.isEmpty() || !queue.running.compareAndSet(false, true)) {
                    return;
                }
                continue;
            }
            try {
                task.run();
            } catch (RuntimeException ex) {
                log.error("Session task failed. sessionId={}", sessionId, ex);
            }
        }
    }

    private static final class SessionQueue {
        private final ArrayBlockingQueue<Runnable> tasks;
        private final AtomicBoolean running = new AtomicBoolean(false);
        private volatile boolean closed;

        private SessionQueue(int capacity) {
            this.tasks = new ArrayBlockingQueue<>(capacity);
        }
    }
}
