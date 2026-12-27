package com.fincore.gateway.ratelimit;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Zero-Docker fallback rate limiter using an in-memory fixed-minute window.
 */
@Component
@ConditionalOnProperty(name = "fincore.redis.enabled", havingValue = "false", matchIfMissing = true)
public class InMemoryRateLimiter implements RateLimiter {

    private record WindowCounter(long minuteEpoch, AtomicLong count) {}

    private final ConcurrentHashMap<String, WindowCounter> counters = new ConcurrentHashMap<>();

    @Override
    public RateLimitResult tryConsume(String clientKey, int maxRequestsPerMinute) {
        long currentMinute = Instant.now().getEpochSecond() / 60;
        WindowCounter counter = counters.compute(clientKey, (k, existing) -> {
            if (existing == null || existing.minuteEpoch() != currentMinute) {
                return new WindowCounter(currentMinute, new AtomicLong(0));
            }
            return existing;
        });

        long used = counter.count().incrementAndGet();
        long remaining = Math.max(0, maxRequestsPerMinute - used);
        return new RateLimitResult(used <= maxRequestsPerMinute, remaining);
    }
}
