package com.demo.interview.report.api.dto;

/**
 * ReportMoveView 合同第 8 节行动建议。
 *
 * @param text         建议正文
 * @param dimensionKey 关联维度 key
 */
public record ReportMoveView(String text, String dimensionKey) {
}
