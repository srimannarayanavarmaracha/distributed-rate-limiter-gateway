package com.srimannarayana.ratelimiter.engine;

import com.srimannarayana.ratelimiter.domain.RateLimitRule;

public interface RateLimiterEngine {
    RateLimitDecision tryConsume(String clientKey, RateLimitRule rule);
}
