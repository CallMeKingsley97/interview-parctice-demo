package com.demo.interview.report.api.dto;

/**
 * WorkedWellView 合同第 8 节亮点，引用来自本场 ANSWER 原文。
 *
 * @param summary       亮点说明
 * @param quote         原文引用
 * @param quoteSourceSeq 引用来源转写 seq
 */
public record WorkedWellView(String summary, String quote, Long quoteSourceSeq) {
}
