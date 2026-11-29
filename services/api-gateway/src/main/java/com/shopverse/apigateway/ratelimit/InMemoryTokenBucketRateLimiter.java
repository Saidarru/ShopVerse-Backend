package com.shopverse.apigateway.ratelimit;

import com.shopverse.apigateway.config.AiRateLimitProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

/**
 * High-performance, bounded, in-memory token bucket rate limiter for API Gateway.
 *
 * Operational Design:
 * - Single-instance in-memory rate limiting designed for the host 8 GB RAM operational constraint.
 * - Keyed strictly by authenticated user ID (never client-supplied IP/headers).
 * - Per-bucket synchronization ensures thread safety with zero cross-user lock contention.
 * - Bounded memory map (capped at maxTrackedUsers) with automatic idle bucket eviction to prevent OOM.
 * - Note: Rate limits are maintained in-memory per gateway instance and reset upon gateway restart.
 */
@Component
public class InMemoryTokenBucketRateLimiter {

    private static final Logger log = LoggerFactory.getLogger(InMemoryTokenBucketRateLimiter.class);

    private final AiRateLimitProperties properties;
    private final ConcurrentHashMap<String, TokenBucket> buckets = new ConcurrentHashMap<>();

    public InMemoryTokenBucketRateLimiter(AiRateLimitProperties properties) {
        this.properties = properties != null ? properties : new AiRateLimitProperties();
    }

    /**
     * Attempts to consume 1 token for the specified user and route type.
     *
     * @param userId    authenticated user ID
     * @param routeType category (CUSTOMER_CHAT, CUSTOMER_MCP, ADMIN_AI)
     * @return ConsumptionResult indicating whether request was allowed and retry-after seconds if rejected
     */
    public ConsumptionResult tryConsume(String userId, RouteType routeType) {
        if (!properties.isEnabled()) {
            return ConsumptionResult.ALLOWED;
        }

        String safeUser = (userId != null && !userId.isBlank()) ? userId : "anonymous";
        String bucketKey = routeType.name() + ":" + safeUser;

        // Memory bounding: If bucket count exceeds maxTrackedUsers, evict idle buckets
        if (buckets.size() > properties.getMaxTrackedUsers()) {
            evictIdleBuckets();
        }

        int capacity;
        int tokensPerMinute;
        switch (routeType) {
            case CUSTOMER_MCP -> {
                capacity = properties.getCustomerMcpCapacity();
                tokensPerMinute = properties.getCustomerMcpTokensPerMinute();
            }
            case ADMIN_AI -> {
                capacity = properties.getAdminCapacity();
                tokensPerMinute = properties.getAdminTokensPerMinute();
            }
            case CUSTOMER_CHAT -> {
                capacity = properties.getCustomerChatCapacity();
                tokensPerMinute = properties.getCustomerChatTokensPerMinute();
            }
            default -> {
                capacity = properties.getCustomerChatCapacity();
                tokensPerMinute = properties.getCustomerChatTokensPerMinute();
            }
        }

        TokenBucket bucket = buckets.computeIfAbsent(bucketKey, k -> new TokenBucket(capacity, tokensPerMinute));
        return bucket.tryConsume(1);
    }

    public int getTrackedBucketCount() {
        return buckets.size();
    }

    public TokenBucket getBucket(String bucketKey) {
        return buckets.get(bucketKey);
    }

    public void evictIdleBuckets(long maxIdleNanos) {
        long idleThresholdNanos = System.nanoTime() - maxIdleNanos;
        buckets.entrySet().removeIf(entry -> entry.getValue().getLastAccessNanos() < idleThresholdNanos);
        log.debug("Evicted idle rate-limit buckets. Remaining active buckets: {}", buckets.size());
    }

    private void evictIdleBuckets() {
        evictIdleBuckets(10L * 60L * 1_000_000_000L); // 10 minutes idle
    }

    public enum RouteType {
        CUSTOMER_CHAT,
        CUSTOMER_MCP,
        ADMIN_AI
    }

    public static class TokenBucket {
        private final int capacity;
        private final double refillTokensPerNano;
        private double availableTokens;
        private long lastRefillNanos;
        private long lastAccessNanos;

        public TokenBucket(int capacity, int tokensPerMinute) {
            this.capacity = capacity;
            this.refillTokensPerNano = (double) tokensPerMinute / (60.0 * 1_000_000_000.0);
            this.availableTokens = capacity;
            this.lastRefillNanos = System.nanoTime();
            this.lastAccessNanos = this.lastRefillNanos;
        }

        public synchronized ConsumptionResult tryConsume(int tokens) {
            long now = System.nanoTime();
            this.lastAccessNanos = now;

            // Refill tokens
            long elapsedNanos = now - lastRefillNanos;
            if (elapsedNanos > 0) {
                double tokensToAdd = elapsedNanos * refillTokensPerNano;
                this.availableTokens = Math.min((double) capacity, this.availableTokens + tokensToAdd);
                this.lastRefillNanos = now;
            }

            if (this.availableTokens >= tokens) {
                this.availableTokens -= tokens;
                return ConsumptionResult.allowed((long) this.availableTokens);
            } else {
                double tokensNeeded = tokens - this.availableTokens;
                long nanosToWait = (long) Math.ceil(tokensNeeded / refillTokensPerNano);
                long secondsToWait = Math.max(1L, (long) Math.ceil((double) nanosToWait / 1_000_000_000.0));
                return ConsumptionResult.rejected(secondsToWait);
            }
        }

        public synchronized long getLastAccessNanos() {
            return lastAccessNanos;
        }

        public void setLastAccessNanosForTesting(long lastAccessNanos) {
            this.lastAccessNanos = lastAccessNanos;
        }
    }

    public record ConsumptionResult(
            boolean allowed,
            long remainingTokens,
            long retryAfterSeconds
    ) {
        public static final ConsumptionResult ALLOWED = new ConsumptionResult(true, Long.MAX_VALUE, 0L);

        public static ConsumptionResult allowed(long remaining) {
            return new ConsumptionResult(true, remaining, 0L);
        }

        public static ConsumptionResult rejected(long retryAfterSeconds) {
            return new ConsumptionResult(false, 0L, retryAfterSeconds);
        }
    }
}
