package com.demo.interview.realtime;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.realtime.session.SessionExecutorRegistry;
import com.demo.interview.support.TestProperties;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SessionExecutorRegistry 3.11.5：同会话严格串行（最大并发=1）、跨会话并行、每会话队列有界拒绝、close 丢弃。
 */
class SessionExecutorRegistryTest {

    private static SessionExecutorRegistry registry(int poolSize, int perSessionQueue) {
        ExecutorService pool = Executors.newFixedThreadPool(poolSize);
        InterviewProperties props = TestProperties.withConversation(TestProperties.defaults(),
                new InterviewProperties.Conversation(poolSize, poolSize, 256, perSessionQueue));
        return new SessionExecutorRegistry(pool, props);
    }

    @Test
    void sameSessionTasksRunSerially() throws Exception {
        SessionExecutorRegistry registry = registry(4, 100);
        List<Integer> order = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger running = new AtomicInteger();
        AtomicInteger maxConcurrent = new AtomicInteger();
        CountDownLatch done = new CountDownLatch(20);
        for (int i = 0; i < 20; i++) {
            int index = i;
            registry.submit("ses_a", () -> {
                int current = running.incrementAndGet();
                maxConcurrent.accumulateAndGet(current, Math::max);
                try {
                    Thread.sleep(2);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                order.add(index);
                running.decrementAndGet();
                done.countDown();
            });
        }
        assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(maxConcurrent.get()).isEqualTo(1);
        assertThat(order).hasSize(20);
        assertThat(order).isSorted();
    }

    @Test
    void differentSessionsRunInParallel() throws Exception {
        SessionExecutorRegistry registry = registry(4, 10);
        CountDownLatch bothStarted = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(2);
        Runnable task = () -> {
            bothStarted.countDown();
            try {
                assertThat(bothStarted.await(3, TimeUnit.SECONDS)).isTrue();
                release.await(3, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            finished.countDown();
        };
        registry.submit("ses_a", task);
        registry.submit("ses_b", task);
        // 两个会话各自占一个 worker 同时开始，说明跨会话并行。
        assertThat(bothStarted.await(3, TimeUnit.SECONDS)).isTrue();
        release.countDown();
        assertThat(finished.await(3, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void perSessionQueueIsBoundedAndDropsOverflow() throws Exception {
        SessionExecutorRegistry registry = registry(1, 2);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger executed = new AtomicInteger();
        // 第一个任务占住 worker。
        registry.submit("ses_a", () -> {
            start.countDown();
            try {
                release.await(3, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            executed.incrementAndGet();
        });
        assertThat(start.await(3, TimeUnit.SECONDS)).isTrue();
        // 容量 2：两个可入队，第三个被丢弃。
        registry.submit("ses_a", executed::incrementAndGet);
        registry.submit("ses_a", executed::incrementAndGet);
        registry.submit("ses_a", executed::incrementAndGet);
        assertThat(registry.queueDepth("ses_a")).isEqualTo(2);
        release.countDown();
        Thread.sleep(200);
        assertThat(executed.get()).isEqualTo(3);
    }

    @Test
    void closeDropsPendingTasksOnTheExistingQueue() throws Exception {
        SessionExecutorRegistry registry = registry(1, 10);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger executed = new AtomicInteger();
        registry.submit("ses_a", () -> {
            start.countDown();
            try {
                release.await(3, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        });
        assertThat(start.await(3, TimeUnit.SECONDS)).isTrue();
        registry.submit("ses_a", executed::incrementAndGet);
        registry.close("ses_a");
        assertThat(registry.queueDepth("ses_a")).isZero();
        release.countDown();
        Thread.sleep(200);
        assertThat(executed.get()).isZero();
    }

    @Test
    void nullTaskIsIgnored() {
        SessionExecutorRegistry registry = registry(1, 10);
        registry.submit("ses_a", null);
        assertThat(registry.queueDepth("ses_a")).isZero();
    }

    @Test
    void failingTaskDoesNotStopDraining() throws Exception {
        SessionExecutorRegistry registry = registry(1, 10);
        AtomicBoolean secondRan = new AtomicBoolean(false);
        CountDownLatch done = new CountDownLatch(1);
        registry.submit("ses_a", () -> {
            throw new IllegalStateException("boom");
        });
        registry.submit("ses_a", () -> {
            secondRan.set(true);
            done.countDown();
        });
        assertThat(done.await(3, TimeUnit.SECONDS)).isTrue();
        assertThat(secondRan.get()).isTrue();
    }
}
