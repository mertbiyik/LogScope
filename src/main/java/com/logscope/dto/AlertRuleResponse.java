package com.logscope.dto;

import com.logscope.domain.LogLevel;
import java.time.Instant;
import java.util.UUID;

public record AlertRuleResponse(
        UUID id,
        UUID projectId,
        String name,
        LogLevel level,
        String service,
        String keyword,
        int thresholdCount,
        int windowMinutes,
        int cooldownMinutes,
        String webhookUrl,
        boolean enabled,
        Instant lastTriggeredAt,
        Instant createdAt,
        Instant updatedAt) {
}
