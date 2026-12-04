package com.demo.interview.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 全局有界线程池：所有队列容量明确，拒绝策略为 {@link ThreadPoolExecutor.AbortPolicy}。
 */
@Configuration
public class ExecutorConfig {

    private static final int SHUTDOWN_AWAIT_SECONDS = 10;

    /** 会话回合 worker 池。 */
    @Bean
    public ThreadPoolTaskExecutor conversationExecutor(InterviewProperties properties) {
        InterviewProperties.Conversation conversation = properties.conversation();
        return buildExecutor("interview-conversation-", conversation.poolCore(),
                conversation.poolMax(), conversation.poolQueue());
    }

    /** 异步计划生成池。 */
    @Bean
    public ThreadPoolTaskExecutor planExecutor(InterviewProperties properties) {
        InterviewProperties.Plan plan = properties.plan();
        return buildExecutor("interview-plan-", plan.poolCore(), plan.poolMax(), plan.poolQueue());
    }

    /** 报告、回答小节与截图分析池。 */
    @Bean
    public ThreadPoolTaskExecutor reportExecutor(InterviewProperties properties) {
        InterviewProperties.Report report = properties.report();
        return buildExecutor("interview-report-", report.poolCore(), report.poolMax(), report.poolQueue());
    }

    /** B1 同步合成/缓冲池。 */
    @Bean
    public ThreadPoolTaskExecutor ttsExecutor(InterviewProperties properties) {
        InterviewProperties.Speech speech = properties.speech();
        return buildExecutor("interview-tts-", speech.ttsPoolCore(), speech.ttsPoolMax(),
                speech.ttsPoolQueue());
    }

    /** 连接 watchdog、ticket 过期清理等周期任务。 */
    @Bean
    public ThreadPoolTaskScheduler interviewTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("interview-scheduler-");
        scheduler.setDaemon(true);
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(SHUTDOWN_AWAIT_SECONDS);
        return scheduler;
    }

    private ThreadPoolTaskExecutor buildExecutor(String threadNamePrefix, int corePoolSize,
                                                 int maxPoolSize, int queueCapacity) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(maxPoolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix(threadNamePrefix);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(SHUTDOWN_AWAIT_SECONDS);
        return executor;
    }
}
