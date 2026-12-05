package com.demo.interview.support;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.type.SpeechMode;

import java.util.List;

/**
 * TestProperties 构造 {@link InterviewProperties}，默认值与 {@code application.yml} 对齐，
 * 可按需覆盖单个嵌套 record，供纯单测避免启动 Spring 上下文。
 */
public final class TestProperties {

    private TestProperties() {
    }

    /** 合同 3.2 默认值 + application.yml 内部配置。 */
    public static InterviewProperties defaults() {
        return new InterviewProperties(
                new InterviewProperties.Plan(6, 90, 40, 47000, 3, 0, 4, 8, 32),
                new InterviewProperties.Answer(5000),
                new InterviewProperties.Document(5242880, 20000),
                new InterviewProperties.Speech(SpeechMode.B1, true, true, 8, 16, 128),
                new InterviewProperties.Report(1, 4, 8, 32),
                new InterviewProperties.Session(900000, 90000, 5000),
                new InterviewProperties.Camera(List.of(5, 10, 15), 2097152),
                new InterviewProperties.Ticket(300),
                new InterviewProperties.Capacity(128, 25, 50),
                new InterviewProperties.Conversation(32, 64, 256, 16),
                new InterviewProperties.Ws(256, 256, 90000, 60000),
                new InterviewProperties.Agent("http://localhost:8000", 500,
                        12000, 15000, 25000, 1, 64, ""),
                new InterviewProperties.Azure(
                        new InterviewProperties.Azure.Speech("", ""),
                        new InterviewProperties.Azure.Realtime("", "", "", ""),
                        new InterviewProperties.Azure.Realtime("", "", "", "")),
                "");
    }

    /**
     * 覆盖 Azure 配置。
     *
     * @param defaults 基准值
     * @param azure    新 Azure 配置
     * @return 新属性
     */
    public static InterviewProperties withAzure(InterviewProperties defaults,
                                                InterviewProperties.Azure azure) {
        return new InterviewProperties(defaults.plan(), defaults.answer(), defaults.document(),
                defaults.speech(), defaults.report(), defaults.session(), defaults.camera(),
                defaults.ticket(), defaults.capacity(), defaults.conversation(), defaults.ws(),
                defaults.agent(), azure, defaults.publicBaseUrl());
    }

    /**
     * 覆盖语音配置。
     *
     * @param defaults 基准值
     * @param speech   新语音配置
     * @return 新属性
     */
    public static InterviewProperties withSpeech(InterviewProperties defaults,
                                                 InterviewProperties.Speech speech) {
        return new InterviewProperties(defaults.plan(), defaults.answer(), defaults.document(), speech,
                defaults.report(), defaults.session(), defaults.camera(), defaults.ticket(),
                defaults.capacity(), defaults.conversation(), defaults.ws(), defaults.agent(),
                defaults.azure(), defaults.publicBaseUrl());
    }

    /**
     * 覆盖报告配置。
     *
     * @param defaults 基准值
     * @param report   新报告配置
     * @return 新属性
     */
    public static InterviewProperties withReport(InterviewProperties defaults,
                                                 InterviewProperties.Report report) {
        return new InterviewProperties(defaults.plan(), defaults.answer(), defaults.document(),
                defaults.speech(), report, defaults.session(), defaults.camera(), defaults.ticket(),
                defaults.capacity(), defaults.conversation(), defaults.ws(), defaults.agent(),
                defaults.azure(), defaults.publicBaseUrl());
    }

    /**
     * 覆盖 Agent 配置。
     *
     * @param defaults 基准值
     * @param agent    新 Agent 配置
     * @return 新属性
     */
    public static InterviewProperties withAgent(InterviewProperties defaults,
                                                InterviewProperties.Agent agent) {
        return new InterviewProperties(defaults.plan(), defaults.answer(), defaults.document(),
                defaults.speech(), defaults.report(), defaults.session(), defaults.camera(),
                defaults.ticket(), defaults.capacity(), defaults.conversation(), defaults.ws(), agent,
                defaults.azure(), defaults.publicBaseUrl());
    }

    /**
     * 覆盖计划配置。
     *
     * @param defaults 基准值
     * @param plan     新计划配置
     * @return 新属性
     */
    public static InterviewProperties withPlan(InterviewProperties defaults,
                                               InterviewProperties.Plan plan) {
        return new InterviewProperties(plan, defaults.answer(), defaults.document(),
                defaults.speech(), defaults.report(), defaults.session(), defaults.camera(),
                defaults.ticket(), defaults.capacity(), defaults.conversation(), defaults.ws(),
                defaults.agent(), defaults.azure(), defaults.publicBaseUrl());
    }

    /**
     * 覆盖会话配置。
     *
     * @param defaults 基准值
     * @param session  新会话配置
     * @return 新属性
     */
    public static InterviewProperties withSession(InterviewProperties defaults,
                                                  InterviewProperties.Session session) {
        return new InterviewProperties(defaults.plan(), defaults.answer(), defaults.document(),
                defaults.speech(), defaults.report(), session, defaults.camera(), defaults.ticket(),
                defaults.capacity(), defaults.conversation(), defaults.ws(), defaults.agent(),
                defaults.azure(), defaults.publicBaseUrl());
    }

    /**
     * 覆盖容量配置。
     *
     * @param defaults 基准值
     * @param capacity 新容量配置
     * @return 新属性
     */
    public static InterviewProperties withCapacity(InterviewProperties defaults,
                                                   InterviewProperties.Capacity capacity) {
        return new InterviewProperties(defaults.plan(), defaults.answer(), defaults.document(),
                defaults.speech(), defaults.report(), defaults.session(), defaults.camera(),
                defaults.ticket(), capacity, defaults.conversation(), defaults.ws(), defaults.agent(),
                defaults.azure(), defaults.publicBaseUrl());
    }

    /**
     * 覆盖对话执行器配置。
     *
     * @param defaults     基准值
     * @param conversation 新对话配置
     * @return 新属性
     */
    public static InterviewProperties withConversation(InterviewProperties defaults,
                                                       InterviewProperties.Conversation conversation) {
        return new InterviewProperties(defaults.plan(), defaults.answer(), defaults.document(),
                defaults.speech(), defaults.report(), defaults.session(), defaults.camera(),
                defaults.ticket(), defaults.capacity(), conversation, defaults.ws(), defaults.agent(),
                defaults.azure(), defaults.publicBaseUrl());
    }
}
