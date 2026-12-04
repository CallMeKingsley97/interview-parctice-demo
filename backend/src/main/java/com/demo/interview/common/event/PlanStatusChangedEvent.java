package com.demo.interview.common.event;

import com.demo.interview.common.type.PlanStatus;

/** 计划状态变化后发布，事件 WebSocket 转发为 PLAN_STATUS。 */
public record PlanStatusChangedEvent(String sessionId, PlanStatus status, String message) {
}
