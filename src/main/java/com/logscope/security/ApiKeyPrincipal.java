package com.logscope.security;

import java.util.UUID;

public record ApiKeyPrincipal(UUID keyId, UUID projectId) {
}
