package com.logscope.security;

import com.logscope.domain.Role;
import java.util.UUID;

public record AuthenticatedUser(UUID id, String email, Role role) {
}
