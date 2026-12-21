package com.logscope.dto;

import java.time.Instant;
import java.util.UUID;

public record ApiKeyResponse(
        UUID id,
        String name,
        String keyPrefix,
        boolean active,
        Instant createdAt,
        Instant lastUsedAt) {
}
