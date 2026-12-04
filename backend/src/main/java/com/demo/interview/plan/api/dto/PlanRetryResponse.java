package com.demo.interview.plan.api.dto;

/**
 * PlanRetryResponse 合同 5.5 Retry 计划响应。
 *
 * @param sessionId  会话 ID
 * @param planStatus 计划状态
 */
public record PlanRetryResponse(String sessionId, String planStatus) {
}
