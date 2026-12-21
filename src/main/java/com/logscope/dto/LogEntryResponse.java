package com.logscope.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.logscope.domain.LogLevel;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LogEntryResponse(
        UUID eventId,
        UUID projectId,
        LogLevel level,
        String message,
        String service,
        Instant timestamp,
        Instant receivedAt,
        String traceId,
        Map<String, Object> metadata) {
}
