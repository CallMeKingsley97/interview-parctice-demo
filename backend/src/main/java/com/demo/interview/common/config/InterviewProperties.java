package com.demo.interview.common.config;

import com.demo.interview.common.type.SpeechMode;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * 集中配置：合同 3.2 的对外语义项与内部容量/线程池/WS/Azure/Agent 项。
 *
 * <p>全部键以 {@code interview.} 为前缀绑定，默认值见 {@code application.yml}。</p>
 */
@ConfigurationProperties(prefix = "interview")
public record InterviewProperties(
        Plan plan,
        Answer answer,
        Document document,
        Speech speech,
        Report report,
        Session session,
        Camera camera,
        Ticket ticket,
        Capacity capacity,
        Conversation conversation,
        Ws ws,
        Agent agent,
        Azure azure,
        String publicBaseUrl) {

    /**
     * 计划生成：按时长算题数、Agent 超时/重试与线程池。
     *
     * @param minQuestions        初始题数下限
     * @param questionSeconds     每道主问题的预算秒数，用来算初始题数
     * @param minQuestionSeconds  一道题所占的最少秒数，用来算含续题的上限
     * @param retryBackoffMs     计划失败后第一次再试前的等待；之后按 2、4 倍拉开
     */
    public record Plan(int minQuestions, int questionSeconds, int minQuestionSeconds,
                       long timeoutMs, int maxRetries, long retryBackoffMs,
                       int poolCore, int poolMax, int poolQueue) {
    }

    /** 回答判停静音窗口。 */
    public record Answer(long silenceMs) {
    }

    /** 文件解析上限。 */
    public record Document(long maxBytes, int maxChars) {
    }

    /** 语音通道选择与 B1 TTS 线程池。 */
    public record Speech(SpeechMode defaultMode, boolean allowClientOverride, boolean b2Enabled,
                         int ttsPoolCore, int ttsPoolMax, int ttsPoolQueue) {
    }

    /** 报告生成：接地重试与线程池。 */
    public record Report(int maxGroundingRetries, int poolCore, int poolMax, int poolQueue) {
    }

    /**
     * 单场面试时长、结束前提前收题的剩余时间，以及检查页还在出题时的离开宽限。
     *
     * @param createdAbsentMs 计划仍在生成时，创建后或事件通道断开后没有查询也没有心跳的等待
     */
    public record Session(long durationMs, long wrapUpMs, long createdAbsentMs) {
    }

    /** 截图时刻与大小上限。 */
    public record Camera(List<Integer> snapshotMinutes, long maxSnapshotBytes) {
    }

    /** WebSocket ticket 有效期。 */
    public record Ticket(long ttlSeconds) {
    }

    /** 单实例容量参数。 */
    public record Capacity(int maxActiveSessions, int audioFramesPerSecond, int audioBurst) {
    }

    /** 会话回合执行器与单会话队列。 */
    public record Conversation(int poolCore, int poolMax, int poolQueue, int perSessionQueue) {
    }

    /** WebSocket 连接级有界 outbox 与空闲超时。 */
    public record Ws(int eventOutbox, int audioOutbox, long eventIdleMs, long audioIdleMs) {
    }

    /** Python Agent 内网 HTTP 客户端配置。 */
    public record Agent(String baseUrl, long connectTimeoutMs,
                        long dialogueReadTimeoutMs, long summaryReadTimeoutMs,
                        long reportReadTimeoutMs, int dialogueMaxRetries,
                        int maxConcurrentCalls, String internalToken) {
    }

    /**
     * Azure 语音服务配置；凭据缺失时不影响启动与单测。
     * {@code realtime} 是本地 B2，{@code realtimeRemote} 是远端 B2。
     */
    public record Azure(Speech speech, Realtime realtime, Realtime realtimeRemote) {

        /** B1：Azure Speech SDK。 */
        public record Speech(String key, String region) {
        }

        /** B2：Realtime WebSocket。本地和远端各一份。 */
        public record Realtime(String endpoint, String apiKey, String deployment, String apiVersion) {
        }
    }
}
