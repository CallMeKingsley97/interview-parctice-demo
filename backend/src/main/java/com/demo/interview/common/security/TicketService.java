package com.demo.interview.common.security;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.error.ApiException;
import com.demo.interview.common.error.ErrorCode;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 内存一次性 ticket：SecureRandom 32 字节 Base64URL，绑定 sessionId + channel，TTL 读配置。
 *
 * <p>{@link #consume} 使用 CAS 保证一次性；过期、复用、session/channel 错配统一抛
 * {@link ErrorCode#TICKET_EXPIRED}。</p>
 */
@Component
public class TicketService {

    private static final int TICKET_BYTES = 32;

    private final SecureRandom random = new SecureRandom();
    private final Map<String, Entry> tickets = new ConcurrentHashMap<>();
    private final long ttlSeconds;

    public TicketService(InterviewProperties properties) {
        this.ttlSeconds = properties.ticket().ttlSeconds();
    }

    public Ticket issue(String sessionId, TicketChannel channel) {
        evictExpired();
        byte[] bytes = new byte[TICKET_BYTES];
        random.nextBytes(bytes);
        String value = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = Instant.now().plusSeconds(ttlSeconds);
        tickets.put(value, new Entry(new Ticket(value, sessionId, channel, expiresAt)));
        return new Ticket(value, sessionId, channel, expiresAt);
    }

    /**
     * 原子消费 ticket：成功返回；任何不匹配都视为票据无效。
     */
    public void consume(String ticket, String sessionId, TicketChannel channel) {
        if (ticket == null || ticket.isBlank()) {
            throw rejected("Ticket missing");
        }
        Entry entry = tickets.get(ticket);
        if (entry == null) {
            throw rejected("Ticket unknown or already used");
        }
        Ticket value = entry.ticket;
        if (!value.sessionId().equals(sessionId) || value.channel() != channel) {
            throw rejected("Ticket does not match session or channel");
        }
        if (!value.expiresAt().isAfter(Instant.now())) {
            tickets.remove(ticket, entry);
            throw rejected("Ticket expired");
        }
        if (!entry.used.compareAndSet(false, true)) {
            tickets.remove(ticket, entry);
            throw rejected("Ticket already used");
        }
        tickets.remove(ticket, entry);
    }

    /**
     * 清理已过期票据，由连接 watchdog 周期调用。
     */
    public void purgeExpired() {
        evictExpired();
    }

    private ApiException rejected(String message) {
        return new ApiException(ErrorCode.TICKET_EXPIRED, message, Map.of());
    }

    private void evictExpired() {
        Instant now = Instant.now();
        tickets.entrySet().removeIf(entry -> !entry.getValue().ticket.expiresAt().isAfter(now));
    }

    private static final class Entry {

        private final Ticket ticket;
        private final AtomicBoolean used = new AtomicBoolean(false);

        private Entry(Ticket ticket) {
            this.ticket = ticket;
        }
    }
}
