package com.demo.interview.session.api.dto;

import java.time.OffsetDateTime;

/**
 * StartInterviewResponse 合同 5.6 开始面试响应。
 *
 * @param sessionId     会话 ID
 * @param sessionStatus 会话状态
 * @param startedAt     开始时间
 * @param durationMs    本场时长
 * @param cameraEnabled 是否开启摄像头
 * @param questionCount 主问题数
 */
public record StartInterviewResponse(String sessionId, String sessionStatus, OffsetDateTime startedAt,
                                     long durationMs, boolean cameraEnabled, int questionCount) {
}
