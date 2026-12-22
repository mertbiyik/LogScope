package com.logscope.dto;

import com.logscope.domain.LogLevel;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateAlertRuleRequest(
        @NotBlank(message = "Alert rule name must not be blank")
        @Size(max = 100, message = "Alert rule name must be at most 100 characters")
        String name,

        @NotNull(message = "Log level is required")
        LogLevel level,

        @Size(max = 100, message = "Service filter must be at most 100 characters")
        String service,

        @Size(max = 200, message = "Keyword filter must be at most 200 characters")
        String keyword,

        @Min(value = 1, message = "Threshold count must be at least 1")
        @Max(value = 1_000_000, message = "Threshold count must be at most 1000000")
        int thresholdCount,

        @Min(value = 1, message = "Window minutes must be at least 1")
        @Max(value = 1440, message = "Window minutes must be at most 1440")
        int windowMinutes,

        @Min(value = 1, message = "Cooldown minutes must be at least 1")
        @Max(value = 1440, message = "Cooldown minutes must be at most 1440")
        Integer cooldownMinutes,

        @Size(max = 500, message = "Webhook URL must be at most 500 characters")
        String webhookUrl) {
}
