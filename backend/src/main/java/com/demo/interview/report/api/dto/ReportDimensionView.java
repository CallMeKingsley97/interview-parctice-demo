package com.demo.interview.report.api.dto;

/**
 * ReportDimensionView 合同第 8 节维度评分。
 *
 * @param key   维度 key
 * @param label 展示名
 * @param score 0-10
 * @param reason   评分理由
 * @param reasonZh 理由的简体中文，可空
 */
public record ReportDimensionView(String key, String label, int score, String reason, String reasonZh) {
}
