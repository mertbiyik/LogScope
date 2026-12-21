package com.logscope.service;

import com.logscope.domain.ApiKey;
import com.logscope.domain.Project;
import com.logscope.dto.ApiKeyCreatedResponse;
import com.logscope.dto.ApiKeyResponse;
import com.logscope.dto.CreateApiKeyRequest;
import com.logscope.exception.ResourceNotFoundException;
import com.logscope.repository.ApiKeyRepository;
import com.logscope.security.ApiKeyPrincipal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApiKeyService {

    private static final String KEY_PREFIX_MARKER = "ls_";
    private static final int RANDOM_BYTES_LENGTH = 32;
    private static final int DISPLAY_PREFIX_LENGTH = 12;

    private final ApiKeyRepository apiKeyRepository;
    private final ProjectService projectService;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    public ApiKeyService(ApiKeyRepository apiKeyRepository, ProjectService projectService, Clock clock) {
        this.apiKeyRepository = apiKeyRepository;
        this.projectService = projectService;
        this.clock = clock;
    }

    @Transactional
    public ApiKeyCreatedResponse create(UUID ownerId, UUID projectId, CreateApiKeyRequest request) {
        Project project = projectService.requireOwnedProject(ownerId, projectId);

        String rawKey = generateRawKey();
        String keyPrefix = rawKey.substring(0, DISPLAY_PREFIX_LENGTH);
        String keyHash = sha256Hex(rawKey);
        Instant now = Instant.now(clock);

        ApiKey apiKey = new ApiKey(
                UUID.randomUUID(),
                project.getId(),
                request.name().trim(),
                keyPrefix,
                keyHash,
                true,
                now);
        apiKey = apiKeyRepository.save(apiKey);

        return new ApiKeyCreatedResponse(
                apiKey.getId(),
                apiKey.getName(),
                apiKey.getKeyPrefix(),
                rawKey,
                apiKey.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<ApiKeyResponse> list(UUID ownerId, UUID projectId) {
        Project project = projectService.requireOwnedProject(ownerId, projectId);
        return apiKeyRepository.findAllByProjectIdOrderByCreatedAtDesc(project.getId()).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public void revoke(UUID ownerId, UUID projectId, UUID keyId) {
        Project project = projectService.requireOwnedProject(ownerId, projectId);
        ApiKey apiKey = apiKeyRepository.findByIdAndProjectId(keyId, project.getId())
                .orElseThrow(() -> new ResourceNotFoundException("API key not found"));

        if (!apiKey.isActive()) {
            return;
        }
        apiKey.setActive(false);
        apiKey.setRevokedAt(Instant.now(clock));
        apiKeyRepository.save(apiKey);
    }

    @Transactional
    public Optional<ApiKeyPrincipal> authenticate(String rawKey) {
        if (rawKey == null || rawKey.isBlank() || !rawKey.startsWith(KEY_PREFIX_MARKER)) {
            return Optional.empty();
        }
        String keyHash = sha256Hex(rawKey);
        Optional<ApiKey> keyOptional = apiKeyRepository.findByKeyHash(keyHash)
                .filter(key -> key.isActive() && key.getRevokedAt() == null);
        if (keyOptional.isEmpty()) {
            return Optional.empty();
        }

        ApiKey apiKey = keyOptional.get();
        apiKey.setLastUsedAt(Instant.now(clock));
        apiKeyRepository.save(apiKey);
        return Optional.of(new ApiKeyPrincipal(apiKey.getId(), apiKey.getProjectId()));
    }

    private String generateRawKey() {
        byte[] randomBytes = new byte[RANDOM_BYTES_LENGTH];
        secureRandom.nextBytes(randomBytes);
        String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        return KEY_PREFIX_MARKER + encoded;
    }

    static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm is not available", ex);
        }
    }

    private ApiKeyResponse toResponse(ApiKey apiKey) {
        return new ApiKeyResponse(
                apiKey.getId(),
                apiKey.getName(),
                apiKey.getKeyPrefix(),
                apiKey.isActive(),
                apiKey.getCreatedAt(),
                apiKey.getLastUsedAt());
    }
}
