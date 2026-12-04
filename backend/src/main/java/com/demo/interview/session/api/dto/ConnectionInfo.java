package com.demo.interview.session.api.dto;

/**
 * ConnectionInfo 两条 WebSocket 连接地址。
 *
 * @param eventsUrl 事件通道
 * @param audioUrl  音频通道
 */
public record ConnectionInfo(String eventsUrl, String audioUrl) {
}
