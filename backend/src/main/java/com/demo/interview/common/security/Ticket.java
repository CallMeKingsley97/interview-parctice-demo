package com.demo.interview.common.security;

import java.time.Instant;

/** 一次性 WebSocket 连接票据。 */
public record Ticket(String value, String sessionId, TicketChannel channel, Instant expiresAt) {
}
