package com.demo.interview.realtime.ws;

import com.demo.interview.common.error.ApiException;
import com.demo.interview.common.security.TicketChannel;
import com.demo.interview.common.security.TicketService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * TicketHandshakeInterceptor WebSocket 握手前校验一次性 ticket。
 *
 * <p>校验会话、通道、TTL 与一次性使用；失败返回 401 并写
 * {@code X-Error-Code: TICKET_EXPIRED}，不升级连接。</p>
 */
@Component
public class TicketHandshakeInterceptor implements HandshakeInterceptor {

    private static final Logger log = LoggerFactory.getLogger(TicketHandshakeInterceptor.class);

    /** 握手属性：会话 ID。 */
    public static final String ATTR_SESSION_ID = "interview.sessionId";

    /** 握手属性：通道名。 */
    public static final String ATTR_CHANNEL = "interview.channel";

    /** 握手属性：ticket 值。 */
    public static final String ATTR_TICKET = "interview.ticket";

    /** 握手失败响应头。 */
    public static final String HEADER_ERROR_CODE = "X-Error-Code";

    /** 事件通道名。 */
    public static final String CHANNEL_EVENTS = "events";

    /** 音频通道名。 */
    public static final String CHANNEL_AUDIO = "audio";

    private static final Pattern PATH_PATTERN =
            Pattern.compile("^/ws/v1/interview/sessions/([^/]+)/(events|audio)$");

    private final TicketService ticketService;

    public TicketHandshakeInterceptor(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Map<String, Object> attributes) {
        Matcher matcher = PATH_PATTERN.matcher(request.getURI().getPath());
        if (!matcher.matches()) {
            response.setStatusCode(HttpStatus.NOT_FOUND);
            return false;
        }
        String sessionId = matcher.group(1);
        String channelName = matcher.group(2);
        TicketChannel channel = CHANNEL_EVENTS.equals(channelName) ? TicketChannel.EVENTS : TicketChannel.AUDIO;
        String ticket = UriComponentsBuilder.fromUri(request.getURI()).build()
                .getQueryParams().getFirst("ticket");
        try {
            ticketService.consume(ticket, sessionId, channel);
        } catch (ApiException ex) {
            reject(response, HttpStatus.UNAUTHORIZED, "TICKET_EXPIRED");
            log.debug("WebSocket handshake rejected. sessionId={}, channel={}, reason={}",
                    sessionId, channelName, ex.getMessage());
            return false;
        } catch (RuntimeException ex) {
            reject(response, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR");
            log.warn("WebSocket handshake failed. sessionId={}, channel={}", sessionId, channelName, ex);
            return false;
        }
        attributes.put(ATTR_SESSION_ID, sessionId);
        attributes.put(ATTR_CHANNEL, channelName);
        attributes.put(ATTR_TICKET, ticket);
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler wsHandler, Exception exception) {
        // no-op
    }

    private static void reject(ServerHttpResponse response, HttpStatus status, String errorCode) {
        response.setStatusCode(status);
        response.getHeaders().set(HEADER_ERROR_CODE, errorCode);
    }
}
