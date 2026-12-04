package com.demo.interview.report.api.dto;

/**
 * EmptyReportView 无回答空态，禁止产生分数或引用。
 *
 * @param emptyReason 空态原因，固定 NO_ANSWERS
 */
public record EmptyReportView(String emptyReason) {
}
