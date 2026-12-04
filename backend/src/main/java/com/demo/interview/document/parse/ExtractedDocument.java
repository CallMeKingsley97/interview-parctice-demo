package com.demo.interview.document.parse;

/**
 * ExtractedDocument Tika 解析结果。
 *
 * @param text      提取文本
 * @param truncated 是否超限截断
 * @param mimeType  识别出的 MIME
 */
public record ExtractedDocument(String text, boolean truncated, String mimeType) {
}
