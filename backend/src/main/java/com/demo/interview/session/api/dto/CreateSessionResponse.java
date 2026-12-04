package com.demo.interview.session.api.dto;

/**
 * CreateSessionResponse 合同 5.3 创建会话响应。
 *
 * @param sessionId        会话 ID
 * @param sessionStatus    会话状态
 * @param planStatus       计划状态
 * @param speechMode       生效模式
 * @param speechModeReason 模式原因
 * @param connections      连接地址
 * @param tickets          连接票据
 */
public record CreateSessionResponse(String sessionId, String sessionStatus, String planStatus,
                                    String speechMode, String speechModeReason,
                                    ConnectionInfo connections, TicketInfo tickets) {
}
