package com.logscope.dto;

import com.logscope.domain.Role;
import java.time.Instant;
import java.util.UUID;

public record UserResponse(UUID id, String email, String fullName, Role role, Instant createdAt) {
}
