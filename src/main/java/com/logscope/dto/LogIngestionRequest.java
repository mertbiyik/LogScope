package com.logscope.dto;

import com.logscope.domain.LogLevel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Map;

public record LogIngestionRequest(
        @NotNull(message = "Log level is required")
        LogLevel level,

        @NotBlank(message = "Log message must not be blank")
        @Size(max = 10000, message = "Log message must be at most 10000 characters")
        String message,

        @NotBlank(message = "Service name must not be blank")
        @Size(max = 100, message = "Service name must be at most 100 characters")
        String service,

        Instant timestamp,

        @Size(max = 128, message = "Trace ID must be at most 128 characters")
        String traceId,

        @Size(max = 50, message = "Metadata must contain at most 50 entries")
        Map<String, Object> metadata) {
}
