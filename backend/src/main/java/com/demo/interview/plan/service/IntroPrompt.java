package com.demo.interview.plan.service;

/**
 * 开场槽的固定邀请。口播、落库和开场白共用这一处，避免两处各写一遍。
 */
public final class IntroPrompt {

    /** 第 1 槽口播和 {@code question}。 */
    public static final String QUESTION =
            "Please introduce yourself. Tell me what you do now, one result you can explain, "
                    + "and why you want this role.";

    /** 第 1 槽中文参考。 */
    public static final String QUESTION_ZH =
            "请做一段自我介绍。说说你现在做什么、一件你能讲清楚的结果，以及为什么想来这个岗位。";

    /** 开场白在欢迎句后面追加的英文。 */
    public static final String OPENING_CLAUSE = " We will start with a short introduction.";

    /** 开场白在欢迎句后面追加的中文。 */
    public static final String OPENING_CLAUSE_ZH = "我们先从一段自我介绍开始。";

    private IntroPrompt() {
    }
}
