package com.demo.interview.session.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.OffsetDateTime;

/**
 * SessionViewResponse 合同 5.4 查询会话响应；不返回计划正文与简历全文。
 *
 * @param sessionId        会话 ID
 * @param jobTitle         职位标题
 * @param company          公司
 * @param sessionStatus    会话状态
 * @param planStatus       计划状态
 * @param reportStatus     报告状态
 * @param speechMode       生效模式
 * @param speechModeReason 模式原因
 * @param questionCount    主问题数
 * @param createdAt        创建时间
 * @param updatedAt        更新时间
 * @param planMessage      计划失败或岗位无效时的错误说明，其余状态省略
 */
public record SessionViewResponse(String sessionId, String jobTitle, String company,
                                  String sessionStatus, String planStatus, String reportStatus,
                                  String speechMode, String speechModeReason, int questionCount,
                                  OffsetDateTime createdAt, OffsetDateTime updatedAt,
                                  @JsonInclude(JsonInclude.Include.NON_NULL) String planMessage) {
}
