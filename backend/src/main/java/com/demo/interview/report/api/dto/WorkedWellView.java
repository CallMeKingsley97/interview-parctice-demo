package com.demo.interview.report.api.dto;

/**
 * WorkedWellView 合同第 8 节亮点，引用来自本场 ANSWER 原文。
 *
 * @param summary        亮点说明
 * @param quote          原文引用
 * @param quoteSourceSeq 引用来源转写 seq
 * @param summaryZh      亮点说明的简体中文，可空
 */
public record WorkedWellView(String summary, String quote, Long quoteSourceSeq, String summaryZh) {
}
