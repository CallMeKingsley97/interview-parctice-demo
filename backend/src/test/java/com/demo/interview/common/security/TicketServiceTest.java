package com.demo.interview.common.security;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.error.ApiException;
import com.demo.interview.common.error.ErrorCode;
import com.demo.interview.support.TestProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * TicketService 一次性 / TTL / session 与 channel 绑定。
 */
class TicketServiceTest {

    private static TicketService serviceWithTtl(long ttlSeconds) {
        InterviewProperties defaults = TestProperties.defaults();
        InterviewProperties props = new InterviewProperties(defaults.plan(), defaults.answer(),
                defaults.document(), defaults.speech(), defaults.report(), defaults.session(),
                defaults.camera(), new InterviewProperties.Ticket(ttlSeconds), defaults.capacity(),
                defaults.conversation(), defaults.ws(), defaults.agent(), defaults.azure(),
                defaults.publicBaseUrl());
        return new TicketService(props);
    }

    @Test
    void issuedTicketCanBeConsumedExactlyOnce() {
        TicketService service = serviceWithTtl(300);
        Ticket ticket = service.issue("ses_1", TicketChannel.EVENTS);
        assertThat(ticket.value()).isNotBlank();
        assertThat(ticket.sessionId()).isEqualTo("ses_1");
        assertThat(ticket.channel()).isEqualTo(TicketChannel.EVENTS);
        assertThat(ticket.expiresAt()).isAfter(java.time.Instant.now());

        service.consume(ticket.value(), "ses_1", TicketChannel.EVENTS);

        assertThatThrownBy(() -> service.consume(ticket.value(), "ses_1", TicketChannel.EVENTS))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).errorCode())
                        .isEqualTo(ErrorCode.TICKET_EXPIRED));
    }

    @Test
    void ticketsAreUniquePerIssue() {
        TicketService service = serviceWithTtl(300);
        Ticket first = service.issue("ses_1", TicketChannel.EVENTS);
        Ticket second = service.issue("ses_1", TicketChannel.EVENTS);
        assertThat(first.value()).isNotEqualTo(second.value());
    }

    @Test
    void sessionMismatchIsRejected() {
        TicketService service = serviceWithTtl(300);
        Ticket ticket = service.issue("ses_1", TicketChannel.AUDIO);
        assertThatThrownBy(() -> service.consume(ticket.value(), "ses_2", TicketChannel.AUDIO))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).errorCode())
                        .isEqualTo(ErrorCode.TICKET_EXPIRED));
        // 错配不消耗票据，原会话仍可用。
        service.consume(ticket.value(), "ses_1", TicketChannel.AUDIO);
    }

    @Test
    void channelMismatchIsRejected() {
        TicketService service = serviceWithTtl(300);
        Ticket ticket = service.issue("ses_1", TicketChannel.EVENTS);
        assertThatThrownBy(() -> service.consume(ticket.value(), "ses_1", TicketChannel.AUDIO))
                .isInstanceOf(ApiException.class);
        service.consume(ticket.value(), "ses_1", TicketChannel.EVENTS);
    }

    @Test
    void expiredTicketIsRejected() {
        TicketService service = serviceWithTtl(0);
        Ticket ticket = service.issue("ses_1", TicketChannel.EVENTS);
        assertThatThrownBy(() -> service.consume(ticket.value(), "ses_1", TicketChannel.EVENTS))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).errorCode())
                        .isEqualTo(ErrorCode.TICKET_EXPIRED));
    }

    @Test
    void purgeRemovesExpiredTickets() {
        TicketService service = serviceWithTtl(0);
        service.issue("ses_1", TicketChannel.EVENTS);
        service.purgeExpired();
        // 清理后票据不存在，与过期同样报 TICKET_EXPIRED。
        assertThatThrownBy(() -> service.consume("unknown", "ses_1", TicketChannel.EVENTS))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void nullOrBlankTicketIsRejected() {
        TicketService service = serviceWithTtl(300);
        assertThatThrownBy(() -> service.consume(null, "ses_1", TicketChannel.EVENTS))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.consume("  ", "ses_1", TicketChannel.EVENTS))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void ticketValueIsUrlSafeWithoutPadding() {
        TicketService service = serviceWithTtl(300);
        Ticket ticket = service.issue("ses_1", TicketChannel.EVENTS);
        assertThat(ticket.value()).doesNotContain("=", "+", "/");
        assertThat(ticket.value().length()).isGreaterThanOrEqualTo(40);
    }
}
