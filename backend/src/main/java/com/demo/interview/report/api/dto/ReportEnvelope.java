package com.demo.interview.report.api.dto;

/**
 * ReportEnvelope 查询 review 的统一外壳，report 形状由 reportStatus 决定。
 *
 * @param sessionId    会话 ID
 * @param reportStatus 报告状态
 * @param report       READY 为 {@link ReportView}，EMPTY 为 {@link EmptyReportView}，
 *                     FAILED 为 {@link FailureReport}，其余为 null
 */
public record ReportEnvelope(String sessionId, String reportStatus, Object report) {

    /**
     * FailureReport FAILED 状态的可读错误。
     *
     * @param message   错误说明
     * @param retryable 是否可重试
     */
    public record FailureReport(String message, boolean retryable) {
    }
}
