package com.fincore.gateway.ratelimit;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * Distributed Redis rate limiter for production/Docker deployments.
 * Uses atomic Redis INCR + 60-second TTL per client window.
 */
@Component
@ConditionalOnProperty(name = "fincore.redis.enabled", havingValue = "true")
public class RedisRateLimiter implements RateLimiter {

    private final StringRedisTemplate redisTemplate;

    public RedisRateLimiter(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public RateLimitResult tryConsume(String clientKey, int maxRequestsPerMinute) {
        long minuteBucket = Instant.now().getEpochSecond() / 60;
        String redisKey = "rl:" + clientKey + ":" + minuteBucket;

        Long used = redisTemplate.opsForValue().increment(redisKey);
        if (used != null && used == 1L) {
            redisTemplate.expire(redisKey, Duration.ofSeconds(65));
        }

        long count = used != null ? used : 1L;
        long remaining = Math.max(0, maxRequestsPerMinute - count);
        return new RateLimitResult(count <= maxRequestsPerMinute, remaining);
    }
}
