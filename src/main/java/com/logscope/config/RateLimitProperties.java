package com.logscope.config;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties("logscope.rate-limit")
@Validated
public record RateLimitProperties(
        boolean enabled,
        @Positive(message = "Rate limit capacity must be positive") long capacity,
        @Positive(message = "Rate limit refill tokens must be positive") long refillTokens,
        @Positive(message = "Rate limit refill period must be positive") long refillPeriodSeconds,
        @Positive(message = "Max cached buckets must be positive") long maxCachedBuckets) {
}
