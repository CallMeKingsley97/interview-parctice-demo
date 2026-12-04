package com.demo.interview.common.event;

/**
 * 会话进入 ENDING 后发布。
 *
 * @param reportOnly true 表示仅重试报告任务，不再重复播放 closing
 */
public record SessionEndingEvent(String sessionId, boolean reportOnly) {
}
