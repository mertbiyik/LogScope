package com.logscope.config;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties("logscope.alerting")
@Validated
public record AlertingProperties(
        boolean enabled,
        @Positive(message = "Alert evaluation interval must be positive") long evaluationIntervalMs,
        @Positive(message = "Alert webhook timeout must be positive") long webhookTimeoutMs) {
}
