package com.demo.interview.realtime.audio;

import com.demo.interview.common.config.InterviewProperties;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * AudioFrameLimiter 每会话上行音频令牌桶：默认 25 帧/秒、突发 50 帧。
 *
 * <p>桶按会话隔离，只使用 {@link ConcurrentHashMap} 与单桶同步，不存在全局业务锁。
 * 超限帧直接丢弃并计数，由调用方决定是否记录指标。</p>
 */
@Component
public class AudioFrameLimiter {

    private final double framesPerSecond;
    private final double burst;

    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public AudioFrameLimiter(InterviewProperties properties) {
        this.framesPerSecond = Math.max(1, properties.capacity().audioFramesPerSecond());
        this.burst = Math.max(1, properties.capacity().audioBurst());
    }

    /**
     * 尝试为会话获取一帧额度。
     *
     * @param sessionId 会话 ID
     * @return 允许返回 true；超限返回 false
     */
    public boolean tryAcquire(String sessionId) {
        Bucket bucket = buckets.computeIfAbsent(sessionId, key -> new Bucket(burst, System.nanoTime()));
        boolean allowed;
        synchronized (bucket) {
            long now = System.nanoTime();
            double elapsedSeconds = (now - bucket.lastRefillNanos) / 1_000_000_000.0d;
            if (elapsedSeconds > 0) {
                bucket.tokens = Math.min(burst, bucket.tokens + elapsedSeconds * framesPerSecond);
                bucket.lastRefillNanos = now;
            }
            if (bucket.tokens >= 1.0d) {
                bucket.tokens -= 1.0d;
                allowed = true;
            } else {
                allowed = false;
            }
        }
        if (allowed) {
            bucket.accepted.incrementAndGet();
        } else {
            bucket.dropped.incrementAndGet();
        }
        return allowed;
    }

    /**
     * 会话已接受的帧数。
     *
     * @param sessionId 会话 ID
     * @return 帧数
     */
    public long acceptedCount(String sessionId) {
        Bucket bucket = buckets.get(sessionId);
        return bucket == null ? 0L : bucket.accepted.get();
    }

    /**
     * 会话被限流丢弃的帧数。
     *
     * @param sessionId 会话 ID
     * @return 帧数
     */
    public long droppedCount(String sessionId) {
        Bucket bucket = buckets.get(sessionId);
        return bucket == null ? 0L : bucket.dropped.get();
    }

    /**
     * 记录一个非法帧（长度不是 1280 字节）。
     *
     * @param sessionId 会话 ID
     */
    public void recordInvalid(String sessionId) {
        buckets.computeIfAbsent(sessionId, key -> new Bucket(burst, System.nanoTime()))
                .invalid.incrementAndGet();
    }

    /**
     * 会话非法帧数量。
     *
     * @param sessionId 会话 ID
     * @return 帧数
     */
    public long invalidCount(String sessionId) {
        Bucket bucket = buckets.get(sessionId);
        return bucket == null ? 0L : bucket.invalid.get();
    }

    /**
     * 会话结束后清理令牌桶。
     *
     * @param sessionId 会话 ID
     */
    public void cleanup(String sessionId) {
        buckets.remove(sessionId);
    }

    private static final class Bucket {
        private double tokens;
        private long lastRefillNanos;
        private final AtomicLong accepted = new AtomicLong();
        private final AtomicLong dropped = new AtomicLong();
        private final AtomicLong invalid = new AtomicLong();

        private Bucket(double tokens, long lastRefillNanos) {
            this.tokens = tokens;
            this.lastRefillNanos = lastRefillNanos;
        }
    }
}
