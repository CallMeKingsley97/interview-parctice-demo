package com.demo.interview.realtime.config;

import com.demo.interview.realtime.ws.AudioWebSocketHandler;
import com.demo.interview.realtime.ws.EventWebSocketHandler;
import com.demo.interview.realtime.ws.TicketHandshakeInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

/**
 * WebSocketConfig 注册事件/音频两条连接，并挂载 ticket 握手校验。
 *
 * <p>路径严格对齐合同 6.1：
 * {@code /ws/v1/interview/sessions/{sessionId}/events} 与
 * {@code /ws/v1/interview/sessions/{sessionId}/audio}。</p>
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    /** 事件连接路径。 */
    public static final String EVENTS_PATH = "/ws/v1/interview/sessions/{sessionId}/events";

    /** 音频连接路径。 */
    public static final String AUDIO_PATH = "/ws/v1/interview/sessions/{sessionId}/audio";

    private static final int MAX_TEXT_MESSAGE_BYTES = 64 * 1024;
    private static final int MAX_BINARY_MESSAGE_BYTES = 8 * 1024;
    private static final long ASYNC_SEND_TIMEOUT_MS = 10_000L;

    private final EventWebSocketHandler eventWebSocketHandler;
    private final AudioWebSocketHandler audioWebSocketHandler;
    private final TicketHandshakeInterceptor ticketHandshakeInterceptor;

    public WebSocketConfig(EventWebSocketHandler eventWebSocketHandler,
                           AudioWebSocketHandler audioWebSocketHandler,
                           TicketHandshakeInterceptor ticketHandshakeInterceptor) {
        this.eventWebSocketHandler = eventWebSocketHandler;
        this.audioWebSocketHandler = audioWebSocketHandler;
        this.ticketHandshakeInterceptor = ticketHandshakeInterceptor;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(eventWebSocketHandler, EVENTS_PATH)
                .addInterceptors(ticketHandshakeInterceptor)
                .setAllowedOriginPatterns("*");
        registry.addHandler(audioWebSocketHandler, AUDIO_PATH)
                .addInterceptors(ticketHandshakeInterceptor)
                .setAllowedOriginPatterns("*");
    }

    /**
     * WebSocket 容器帧大小与异步发送超时上限。
     *
     * @return 容器工厂
     */
    @Bean
    public ServletServerContainerFactoryBean createWebSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(MAX_TEXT_MESSAGE_BYTES);
        container.setMaxBinaryMessageBufferSize(MAX_BINARY_MESSAGE_BYTES);
        container.setAsyncSendTimeout(ASYNC_SEND_TIMEOUT_MS);
        return container;
    }
}
