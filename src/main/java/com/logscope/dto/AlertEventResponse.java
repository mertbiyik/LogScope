package com.logscope.dto;

import com.logscope.domain.WebhookDeliveryStatus;
import java.time.Instant;
import java.util.UUID;

public record AlertEventResponse(
        UUID id,
        UUID ruleId,
        UUID projectId,
        long matchedCount,
        int thresholdCount,
        int windowMinutes,
        WebhookDeliveryStatus webhookStatus,
        String message,
        Instant triggeredAt) {
}
