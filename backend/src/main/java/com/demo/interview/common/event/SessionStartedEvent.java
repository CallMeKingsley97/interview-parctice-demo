package com.demo.interview.common.event;

/** 会话进入 IN_PROGRESS 后发布，供编排器开始开场与第一题。 */
public record SessionStartedEvent(String sessionId) {
}
