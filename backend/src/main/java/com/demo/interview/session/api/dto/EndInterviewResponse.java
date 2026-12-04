package com.demo.interview.session.api.dto;

/**
 * EndInterviewResponse 合同 5.7 结束面试响应。
 *
 * @param sessionId    会话 ID
 * @param sessionStatus 会话状态
 * @param reportStatus  报告状态
 */
public record EndInterviewResponse(String sessionId, String sessionStatus, String reportStatus) {
}
