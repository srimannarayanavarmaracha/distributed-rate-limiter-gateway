package com.srimannarayana.ratelimiter.engine;

import com.srimannarayana.ratelimiter.domain.AlgorithmType;

public record RateLimitDecision(
    boolean allowed,
    int limit,
    int remaining,
    long resetEpochSeconds,
    long retryAfterSeconds,
    String backend,
    AlgorithmType algorithm
) {}
