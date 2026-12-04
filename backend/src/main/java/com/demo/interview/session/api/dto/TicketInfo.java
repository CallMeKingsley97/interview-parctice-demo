package com.demo.interview.session.api.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.Instant;

/**
 * TicketInfo 一次性连接票据。
 *
 * @param eventsTicket 事件通道票据
 * @param audioTicket  音频通道票据
 * @param expiresAt    过期时间
 */
public record TicketInfo(String eventsTicket, String audioTicket,
                         @JsonFormat(shape = JsonFormat.Shape.STRING) Instant expiresAt) {
}
