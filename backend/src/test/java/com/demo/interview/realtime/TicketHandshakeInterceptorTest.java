package com.demo.interview.realtime;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.security.Ticket;
import com.demo.interview.common.security.TicketChannel;
import com.demo.interview.common.security.TicketService;
import com.demo.interview.realtime.ws.TicketHandshakeInterceptor;
import com.demo.interview.support.TestProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.socket.WebSocketHandler;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * WebSocket 握手 ticket 校验（合同 6.2）：一次性、TTL、session/channel 绑定、非法路径 404。
 */
class TicketHandshakeInterceptorTest {

    private static final String EVENTS_PATH = "/ws/v1/interview/sessions/ses_1/events";
    private static final String AUDIO_PATH = "/ws/v1/interview/sessions/ses_1/audio";

    private final TicketService ticketService = new TicketService(TestProperties.defaults());
    private final TicketHandshakeInterceptor interceptor = new TicketHandshakeInterceptor(ticketService);

    private Map<String, Object> handshake(String path, String query) {
        Map<String, Object> attributes = new HashMap<>();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        if (query != null) {
            request.setQueryString(query);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean accepted = new Boot3Adapter(interceptor).before(request, response, attributes);
        return Map.of("accepted", accepted, "status", response.getStatus(),
                "errorCode", String.valueOf(response.getHeader("X-Error-Code")), "attributes", attributes);
    }

    @Test
    void validEventsTicketIsAccepted() {
        Ticket ticket = ticketService.issue("ses_1", TicketChannel.EVENTS);
        Map<String, Object> result = handshake(EVENTS_PATH, "ticket=" + ticket.value());
        assertThat((Boolean) result.get("accepted")).isTrue();
        @SuppressWarnings("unchecked")
        Map<String, Object> attributes = (Map<String, Object>) result.get("attributes");
        assertThat(attributes.get(TicketHandshakeInterceptor.ATTR_SESSION_ID)).isEqualTo("ses_1");
        assertThat(attributes.get(TicketHandshakeInterceptor.ATTR_CHANNEL)).isEqualTo("events");
    }

    @Test
    void validAudioTicketIsAccepted() {
        Ticket ticket = ticketService.issue("ses_1", TicketChannel.AUDIO);
        Map<String, Object> result = handshake(AUDIO_PATH, "ticket=" + ticket.value());
        assertThat((Boolean) result.get("accepted")).isTrue();
    }

    @Test
    void ticketIsSingleUseAcrossHandshakes() {
        Ticket ticket = ticketService.issue("ses_1", TicketChannel.EVENTS);
        Map<String, Object> first = handshake(EVENTS_PATH, "ticket=" + ticket.value());
        Map<String, Object> second = handshake(EVENTS_PATH, "ticket=" + ticket.value());
        assertThat((Boolean) first.get("accepted")).isTrue();
        assertThat((Boolean) second.get("accepted")).isFalse();
        assertThat(second.get("status")).isEqualTo(401);
        assertThat(second.get("errorCode")).isEqualTo("TICKET_EXPIRED");
    }

    @Test
    void channelMismatchIsRejected() {
        Ticket ticket = ticketService.issue("ses_1", TicketChannel.AUDIO);
        Map<String, Object> result = handshake(EVENTS_PATH, "ticket=" + ticket.value());
        assertThat((Boolean) result.get("accepted")).isFalse();
        assertThat(result.get("status")).isEqualTo(401);
    }

    @Test
    void missingTicketIsRejected() {
        Map<String, Object> result = handshake(EVENTS_PATH, null);
        assertThat((Boolean) result.get("accepted")).isFalse();
        assertThat(result.get("status")).isEqualTo(401);
    }

    @Test
    void unknownPathIsNotFound() {
        Map<String, Object> result = handshake("/ws/v1/interview/sessions/ses_1/unknown", null);
        assertThat((Boolean) result.get("accepted")).isFalse();
        assertThat(result.get("status")).isEqualTo(404);
    }

    /**
     * Spring 7 的 HandshakeInterceptor 使用 ServerHttpRequest/ServerHttpResponse；
     * 这里用轻量适配器把 Mock 请求桥接到接口，避免依赖完整容器。
     */
    private static final class Boot3Adapter {

        private final TicketHandshakeInterceptor target;

        private Boot3Adapter(TicketHandshakeInterceptor target) {
            this.target = target;
        }

        boolean before(MockHttpServletRequest request, MockHttpServletResponse response,
                       Map<String, Object> attributes) {
            ServerHttpRequest serverRequest = new org.springframework.http.server.ServletServerHttpRequest(request);
            ServerHttpResponse serverResponse = new org.springframework.http.server.ServletServerHttpResponse(response);
            return target.beforeHandshake(serverRequest, serverResponse,
                    mock(WebSocketHandler.class), attributes);
        }
    }
}
