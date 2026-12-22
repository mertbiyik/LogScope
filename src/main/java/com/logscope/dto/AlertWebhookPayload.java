package com.logscope.dto;

import com.logscope.domain.LogLevel;
import java.time.Instant;
import java.util.UUID;

public record AlertWebhookPayload(
        UUID alertEventId,
        UUID ruleId,
        String ruleName,
        UUID projectId,
        LogLevel level,
        String service,
        String keyword,
        long matchedCount,
        int thresholdCount,
        int windowMinutes,
        String message,
        Instant triggeredAt) {
}
