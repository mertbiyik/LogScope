package com.logscope.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.logscope.config.RateLimitProperties;
import com.logscope.exception.RateLimitExceededException;
import com.logscope.service.RateLimitService.RateLimitDecision;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class RateLimitServiceTest {

    @Test
    void consumeEnforcesPerProjectQuotaAndIsolatesBuckets() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        LogScopeMetrics metrics = new LogScopeMetrics(registry);
        MutableClock clock = new MutableClock(Instant.parse("2026-12-21T15:00:00Z"));
        RateLimitProperties properties = new RateLimitProperties(true, 3, 3, 60, 100);
        RateLimitService service = new RateLimitService(properties, metrics, clock);

        UUID projectA = UUID.randomUUID();
        UUID projectB = UUID.randomUUID();

        assertThat(service.consume(projectA, 1)).isEqualTo(new RateLimitDecision(3, 2));
        assertThat(service.consume(projectA, 1)).isEqualTo(new RateLimitDecision(3, 1));
        assertThat(service.consume(projectA, 1)).isEqualTo(new RateLimitDecision(3, 0));

        assertThatThrownBy(() -> service.consume(projectA, 1))
                .isInstanceOf(RateLimitExceededException.class)
                .satisfies(ex -> {
                    RateLimitExceededException rateEx = (RateLimitExceededException) ex;
                    assertThat(rateEx.getLimit()).isEqualTo(3);
                    assertThat(rateEx.getRetryAfterSeconds()).isPositive();
                });

        assertThat(registry.get(LogScopeMetrics.RATE_LIMIT_REJECTED_METRIC).counter().count()).isEqualTo(1.0);

        // Project B has its own isolated bucket
        assertThat(service.consume(projectB, 1)).isEqualTo(new RateLimitDecision(3, 2));
    }

    @Test
    void batchConsumptionUsesBatchSizeAndPreventsBypass() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        LogScopeMetrics metrics = new LogScopeMetrics(registry);
        MutableClock clock = new MutableClock(Instant.parse("2026-12-21T15:00:00Z"));
        RateLimitProperties properties = new RateLimitProperties(true, 5, 5, 60, 100);
        RateLimitService service = new RateLimitService(properties, metrics, clock);

        UUID projectId = UUID.randomUUID();
        assertThat(service.consume(projectId, 2)).isEqualTo(new RateLimitDecision(5, 3));

        assertThatThrownBy(() -> service.consume(projectId, 4))
                .isInstanceOf(RateLimitExceededException.class);
        assertThat(registry.get(LogScopeMetrics.RATE_LIMIT_REJECTED_METRIC).counter().count()).isEqualTo(1.0);

        // Remaining 3 tokens are untouched after rejected batch request
        assertThat(service.consume(projectId, 3)).isEqualTo(new RateLimitDecision(5, 0));
    }

    @Test
    void tokensRefillWhenClockAdvances() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        LogScopeMetrics metrics = new LogScopeMetrics(registry);
        MutableClock clock = new MutableClock(Instant.parse("2026-12-21T15:00:00Z"));
        RateLimitProperties properties = new RateLimitProperties(true, 2, 2, 60, 100);
        RateLimitService service = new RateLimitService(properties, metrics, clock);

        UUID projectId = UUID.randomUUID();
        service.consume(projectId, 2);
        assertThatThrownBy(() -> service.consume(projectId, 1))
                .isInstanceOf(RateLimitExceededException.class);

        clock.advance(Duration.ofSeconds(60));
        assertThat(service.consume(projectId, 1)).isEqualTo(new RateLimitDecision(2, 1));
    }

    @Test
    void disabledRateLimitAllowsRequestsWithoutRejecting() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        LogScopeMetrics metrics = new LogScopeMetrics(registry);
        MutableClock clock = new MutableClock(Instant.parse("2026-12-21T15:00:00Z"));
        RateLimitProperties properties = new RateLimitProperties(false, 1, 1, 60, 100);
        RateLimitService service = new RateLimitService(properties, metrics, clock);

        UUID projectId = UUID.randomUUID();
        assertThat(service.consume(projectId, 50)).isEqualTo(new RateLimitDecision(1, 1));
        assertThat(registry.get(LogScopeMetrics.RATE_LIMIT_REJECTED_METRIC).counter().count()).isEqualTo(0.0);
    }

    private static final class MutableClock extends Clock {

        private final AtomicReference<Instant> current;

        private MutableClock(Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        void advance(Duration duration) {
            current.updateAndGet(instant -> instant.plus(duration));
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }
}
