package com.demo.interview.session.service;

import com.demo.interview.common.config.InterviewProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * ConnectionUrlBuilder 依据 public-base-url 生成两条 WebSocket 地址。
 */
@Component
public class ConnectionUrlBuilder {

    private final InterviewProperties properties;

    public ConnectionUrlBuilder(InterviewProperties properties) {
        this.properties = properties;
    }

    /**
     * 事件通道地址。
     *
     * @param sessionId 会话 ID
     * @return wss/ws 地址
     */
    public String eventsUrl(String sessionId) {
        return baseUrl() + "/ws/v1/interview/sessions/" + sessionId + "/events";
    }

    /**
     * 音频通道地址。
     *
     * @param sessionId 会话 ID
     * @return wss/ws 地址
     */
    public String audioUrl(String sessionId) {
        return baseUrl() + "/ws/v1/interview/sessions/" + sessionId + "/audio";
    }

    private String baseUrl() {
        String configured = properties.publicBaseUrl();
        if (configured != null && !configured.isBlank()) {
            return trimTrailingSlash(configured);
        }
        return "ws://localhost:8080";
    }

    /**
     * 规范化 forward 头或配置值。
     *
     * @param proto 协议
     * @param host  主机
     * @return 基础地址
     */
    public String buildBaseUrl(String proto, String host) {
        if (host == null || host.isBlank()) {
            return baseUrl();
        }
        String scheme = "https".equalsIgnoreCase(proto) ? "wss" : "ws";
        return scheme + "://" + host;
    }

    /**
     * 列出会话两条通道地址。
     *
     * @param sessionId 会话 ID
     * @return [eventsUrl, audioUrl]
     */
    public List<String> both(String sessionId) {
        List<String> urls = new ArrayList<>(2);
        urls.add(eventsUrl(sessionId));
        urls.add(audioUrl(sessionId));
        return urls;
    }

    private static String trimTrailingSlash(String value) {
        String result = value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        if (result.startsWith("https://")) {
            return "wss://" + result.substring("https://".length());
        }
        if (result.startsWith("http://")) {
            return "ws://" + result.substring("http://".length());
        }
        return result;
    }
}
