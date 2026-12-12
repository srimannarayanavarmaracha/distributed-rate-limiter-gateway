
package com.srimannarayana.ratelimiter.engine;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.srimannarayana.ratelimiter.domain.AlgorithmType;
import com.srimannarayana.ratelimiter.domain.RateLimitRule;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

/** Bounded, process-local fallback. It is intentionally not a distributed substitute for Redis. */
@Component
public class LocalTokenBucketRateLimiterEngine implements RateLimiterEngine {
    private static final class BucketState {
        double tokens;
        long lastRefillNanos;
        BucketState(double tokens, long lastRefillNanos) {
            this.tokens = tokens;
            this.lastRefillNanos = lastRefillNanos;
        }
    }

    private final Cache<String, BucketState> tokenBuckets = Caffeine.newBuilder()
        .maximumSize(50_000).expireAfterAccess(10, TimeUnit.MINUTES).build();
    private final Cache<String, Deque<Long>> slidingWindows = Caffeine.newBuilder()
        .maximumSize(50_000).expireAfterAccess(10, TimeUnit.MINUTES).build();
    private final Clock clock;

    public LocalTokenBucketRateLimiterEngine() { this(Clock.systemUTC()); }
    public LocalTokenBucketRateLimiterEngine(Clock clock) { this.clock = clock; }

    @Override
    public RateLimitDecision tryConsume(String clientKey, RateLimitRule rule) {
        String key = rule.getId() + ":" + rule.getAlgorithm().name() + ":" + clientKey;
        return rule.getAlgorithm() == AlgorithmType.SLIDING_WINDOW
            ? trySlidingWindow(key, rule) : tryTokenBucket(key, rule);
    }

    private RateLimitDecision tryTokenBucket(String key, RateLimitRule rule) {
        long nowNanos = System.nanoTime();
        long nowSeconds = clock.instant().getEpochSecond();
        BucketState state = tokenBuckets.get(key, ignored -> new BucketState(rule.getCapacity(), nowNanos));
        synchronized (state) {
            double elapsed = Math.max(0.0, (nowNanos - state.lastRefillNanos) / 1_000_000_000.0);
            double added = elapsed * rule.getRefillTokensPerSecond();
            if (added > 0) {
                state.tokens = Math.min(rule.getCapacity(), state.tokens + added);
                state.lastRefillNanos = nowNanos;
            }
            if (state.tokens >= 1.0) {
                state.tokens -= 1.0;
                return new RateLimitDecision(true, rule.getCapacity(), (int) Math.floor(state.tokens),
                    nowSeconds + 1, 0, "local-memory", AlgorithmType.TOKEN_BUCKET);
            }
            long retry = rule.getRefillTokensPerSecond() > 0
                ? (long) Math.ceil((1.0 - state.tokens) / rule.getRefillTokensPerSecond()) : 1L;
            return new RateLimitDecision(false, rule.getCapacity(), 0, nowSeconds + retry,
                retry, "local-memory", AlgorithmType.TOKEN_BUCKET);
        }
    }

    private RateLimitDecision trySlidingWindow(String key, RateLimitRule rule) {
        long now = clock.millis();
        long window = Math.max(1_000L, rule.getWindowSeconds() * 1_000L);
        long cutoff = now - window;
        Deque<Long> timestamps = slidingWindows.get(key, ignored -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutoff) timestamps.pollFirst();
            if (timestamps.size() < rule.getCapacity()) {
                timestamps.addLast(now);
                int remaining = rule.getCapacity() - timestamps.size();
                long reset = (now + window + 999) / 1000;
                return new RateLimitDecision(true, rule.getCapacity(), remaining, reset, 0,
                    "local-memory", AlgorithmType.SLIDING_WINDOW);
            }
            long oldest = timestamps.peekFirst() == null ? now : timestamps.peekFirst();
            long waitMs = Math.max(1_000L, oldest + window - now);
            long retry = (waitMs + 999) / 1000;
            return new RateLimitDecision(false, rule.getCapacity(), 0, (now + waitMs + 999) / 1000,
                retry, "local-memory", AlgorithmType.SLIDING_WINDOW);
        }
    }

    public void clear() {
        tokenBuckets.invalidateAll();
        slidingWindows.invalidateAll();
    }
}
