package com.fincore.gateway.ratelimit;

public interface RateLimiter {

    record RateLimitResult(boolean allowed, long remaining) {}

    RateLimitResult tryConsume(String clientKey, int maxRequestsPerMinute);
}
