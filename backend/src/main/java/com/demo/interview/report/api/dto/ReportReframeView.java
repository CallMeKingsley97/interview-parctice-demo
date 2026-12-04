package com.demo.interview.report.api.dto;

/**
 * ReportReframeView 合同第 8 节改写建议，引用来自本场 ANSWER 原文。
 *
 * @param problem       问题
 * @param whatYouSaid   原话
 * @param sayItLikeThis   改写建议，英文，供候选人照着说
 * @param problemZh       问题说明的简体中文，可空
 * @param sayItLikeThisZh 改写建议的简体中文，可空
 */
public record ReportReframeView(String problem, String whatYouSaid, String sayItLikeThis,
                                String problemZh, String sayItLikeThisZh) {
}
