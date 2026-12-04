package com.demo.interview.common.event;

/** closing 播报完成后发布，报告模块据此启动报告任务。 */
public record ClosingCompletedEvent(String sessionId) {
}
