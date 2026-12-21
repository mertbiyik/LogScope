package com.logscope.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.logscope.domain.ApiKey;
import com.logscope.domain.Project;
import com.logscope.dto.ApiKeyCreatedResponse;
import com.logscope.dto.CreateApiKeyRequest;
import com.logscope.exception.ResourceNotFoundException;
import com.logscope.repository.ApiKeyRepository;
import com.logscope.security.ApiKeyPrincipal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ApiKeyServiceTest {

    private static final Instant FIXED_TIME = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private ApiKeyRepository apiKeyRepository;

    @Mock
    private ProjectService projectService;

    private ApiKeyService apiKeyService;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(FIXED_TIME, ZoneOffset.UTC);
        apiKeyService = new ApiKeyService(apiKeyRepository, projectService, clock);
    }

    @Test
    void createGeneratesLsPrefixedKeyAndStoresOnlySha256Hash() {
        UUID ownerId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        Project project = new Project(projectId, ownerId, "App Logs", null, FIXED_TIME, FIXED_TIME);
        when(projectService.requireOwnedProject(ownerId, projectId)).thenReturn(project);
        when(apiKeyRepository.save(any(ApiKey.class))).thenAnswer(inv -> inv.getArgument(0));

        ApiKeyCreatedResponse response = apiKeyService.create(
                ownerId, projectId, new CreateApiKeyRequest("  prod-agent  "));

        assertThat(response.apiKey()).startsWith("ls_").hasSize(46);
        assertThat(response.keyPrefix()).isEqualTo(response.apiKey().substring(0, 12));
        assertThat(response.name()).isEqualTo("prod-agent");
        assertThat(response.createdAt()).isEqualTo(FIXED_TIME);

        ArgumentCaptor<ApiKey> captor = ArgumentCaptor.forClass(ApiKey.class);
        verify(apiKeyRepository).save(captor.capture());
        ApiKey saved = captor.getValue();
        assertThat(saved.getKeyHash()).isNotEqualTo(response.apiKey());
        assertThat(saved.getKeyHash()).isEqualTo(ApiKeyService.sha256Hex(response.apiKey()));
        assertThat(saved.getKeyHash()).hasSize(64);
        assertThat(saved.isActive()).isTrue();
    }

    @Test
    void createThrowsWhenProjectNotOwnedByUser() {
        UUID ownerId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        when(projectService.requireOwnedProject(ownerId, projectId))
                .thenThrow(new ResourceNotFoundException("Project not found"));

        assertThatThrownBy(() -> apiKeyService.create(ownerId, projectId, new CreateApiKeyRequest("key")))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(apiKeyRepository, never()).save(any());
    }

    @Test
    void authenticateValidKeyReturnsPrincipalAndUpdatesLastUsedAt() {
        UUID keyId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        String rawKey = "ls_validTestKey1234567890";
        ApiKey stored = new ApiKey(
                keyId, projectId, "agent", rawKey.substring(0, 12), ApiKeyService.sha256Hex(rawKey), true, FIXED_TIME);
        when(apiKeyRepository.findByKeyHash(ApiKeyService.sha256Hex(rawKey))).thenReturn(Optional.of(stored));

        Optional<ApiKeyPrincipal> principal = apiKeyService.authenticate(rawKey);

        assertThat(principal).contains(new ApiKeyPrincipal(keyId, projectId));
        assertThat(stored.getLastUsedAt()).isEqualTo(FIXED_TIME);
        verify(apiKeyRepository).save(stored);
    }

    @Test
    void authenticateInvalidOrMissingPrefixReturnsEmpty() {
        assertThat(apiKeyService.authenticate(null)).isEmpty();
        assertThat(apiKeyService.authenticate(" ")).isEmpty();
        assertThat(apiKeyService.authenticate("wrong_prefix")).isEmpty();

        String unknownKey = "ls_unknownKey";
        when(apiKeyRepository.findByKeyHash(ApiKeyService.sha256Hex(unknownKey))).thenReturn(Optional.empty());
        assertThat(apiKeyService.authenticate(unknownKey)).isEmpty();
    }

    @Test
    void authenticateRevokedKeyReturnsEmpty() {
        String rawKey = "ls_revokedKey";
        ApiKey stored = new ApiKey(
                UUID.randomUUID(), UUID.randomUUID(), "agent", "ls_revokedKe",
                ApiKeyService.sha256Hex(rawKey), false, FIXED_TIME);
        stored.setRevokedAt(FIXED_TIME);
        when(apiKeyRepository.findByKeyHash(ApiKeyService.sha256Hex(rawKey))).thenReturn(Optional.of(stored));

        assertThat(apiKeyService.authenticate(rawKey)).isEmpty();
        verify(apiKeyRepository, never()).save(any());
    }

    @Test
    void revokeIsIdempotent() {
        UUID ownerId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID keyId = UUID.randomUUID();
        Project project = new Project(projectId, ownerId, "App", null, FIXED_TIME, FIXED_TIME);
        ApiKey key = new ApiKey(keyId, projectId, "agent", "ls_prefix123", "hash", true, FIXED_TIME);
        when(projectService.requireOwnedProject(ownerId, projectId)).thenReturn(project);
        when(apiKeyRepository.findByIdAndProjectId(keyId, projectId)).thenReturn(Optional.of(key));

        apiKeyService.revoke(ownerId, projectId, keyId);
        assertThat(key.isActive()).isFalse();
        assertThat(key.getRevokedAt()).isEqualTo(FIXED_TIME);

        apiKeyService.revoke(ownerId, projectId, keyId);
        verify(apiKeyRepository).save(key);
    }
}
