package com.logscope.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.logscope.config.RateLimitProperties;
import com.logscope.exception.RateLimitExceededException;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class RateLimitService {

    public static final String HEADER_LIMIT = "X-RateLimit-Limit";
    public static final String HEADER_REMAINING = "X-RateLimit-Remaining";
    public static final String HEADER_RETRY_AFTER = "Retry-After";

    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    private final RateLimitProperties properties;
    private final LogScopeMetrics metrics;
    private final TimeMeter timeMeter;
    private final Cache<UUID, Bucket> bucketCache;

    public RateLimitService(
            RateLimitProperties properties,
            LogScopeMetrics metrics,
            Clock clock) {
        this.properties = properties;
        this.metrics = metrics;
        this.timeMeter = new ClockTimeMeter(clock);
        long expirySeconds = Math.max(properties.refillPeriodSeconds() * 2L, 300L);
        this.bucketCache = Caffeine.newBuilder()
                .maximumSize(properties.maxCachedBuckets())
                .expireAfterAccess(Duration.ofSeconds(expirySeconds))
                .build();
    }

    public RateLimitDecision consume(UUID projectId, long tokens) {
        if (!properties.enabled()) {
            return new RateLimitDecision(properties.capacity(), properties.capacity());
        }
        if (tokens <= 0) {
            throw new IllegalArgumentException("Token count must be positive");
        }

        Bucket bucket = bucketCache.get(projectId, ignored -> createBucket());
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(tokens);
        if (!probe.isConsumed()) {
            metrics.recordRateLimitRejected();
            long waitNanos = probe.getNanosToWaitForRefill();
            long retryAfterSeconds = Math.max(1L, (waitNanos + NANOS_PER_SECOND - 1L) / NANOS_PER_SECOND);
            throw new RateLimitExceededException(properties.capacity(), retryAfterSeconds);
        }

        return new RateLimitDecision(properties.capacity(), probe.getRemainingTokens());
    }

    private Bucket createBucket() {
        Bandwidth limit = Bandwidth.builder()
                .capacity(properties.capacity())
                .refillGreedy(properties.refillTokens(), Duration.ofSeconds(properties.refillPeriodSeconds()))
                .build();
        return Bucket.builder()
                .addLimit(limit)
                .withCustomTimePrecision(timeMeter)
                .build();
    }

    public record RateLimitDecision(long limit, long remaining) {
    }

    private static final class ClockTimeMeter implements TimeMeter {

        private final Clock clock;

        private ClockTimeMeter(Clock clock) {
            this.clock = clock;
        }

        @Override
        public long currentTimeNanos() {
            Instant now = clock.instant();
            return Math.addExact(Math.multiplyExact(now.getEpochSecond(), NANOS_PER_SECOND), now.getNano());
        }

        @Override
        public boolean isWallClockBased() {
            return true;
        }
    }
}
