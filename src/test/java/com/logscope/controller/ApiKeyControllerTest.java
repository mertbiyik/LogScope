package com.logscope.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.logscope.config.ClockConfig;
import com.logscope.config.SecurityConfig;
import com.logscope.domain.Role;
import com.logscope.domain.User;
import com.logscope.dto.ApiKeyCreatedResponse;
import com.logscope.dto.ApiKeyResponse;
import com.logscope.dto.CreateApiKeyRequest;
import com.logscope.exception.ErrorResponseFactory;
import com.logscope.exception.GlobalExceptionHandler;
import com.logscope.security.JwtService;
import com.logscope.security.RestAccessDeniedHandler;
import com.logscope.security.RestAuthenticationEntryPoint;
import com.logscope.service.ApiKeyService;
import com.logscope.support.TestJwtPropertiesConfig;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ApiKeyController.class)
@Import({
    SecurityConfig.class,
    JwtService.class,
    RestAuthenticationEntryPoint.class,
    RestAccessDeniedHandler.class,
    ErrorResponseFactory.class,
    GlobalExceptionHandler.class,
    ClockConfig.class,
    TestJwtPropertiesConfig.class
})
@TestPropertySource(properties = {
    "logscope.security.jwt.secret=test-secret-test-secret-test-secret-123456",
    "logscope.security.jwt.expiration-ms=3600000"
})
class ApiKeyControllerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @Test
    void createReturnsPlaintextKeyOnce() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID keyId = UUID.randomUUID();
        String token = tokenFor(userId);
        when(apiKeyService.create(eq(userId), eq(projectId), any(CreateApiKeyRequest.class)))
                .thenReturn(new ApiKeyCreatedResponse(keyId, "ingest", "ls_abcdef123", "ls_abcdef123fullsecret", NOW));

        mockMvc.perform(post("/api/v1/projects/{projectId}/api-keys", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"ingest"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(keyId.toString()))
                .andExpect(jsonPath("$.keyPrefix").value("ls_abcdef123"))
                .andExpect(jsonPath("$.apiKey").value("ls_abcdef123fullsecret"));
    }

    @Test
    void listDoesNotExposePlaintextKeyOrHash() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID keyId = UUID.randomUUID();
        String token = tokenFor(userId);
        when(apiKeyService.list(userId, projectId))
                .thenReturn(List.of(new ApiKeyResponse(keyId, "ingest", "ls_abcdef123", true, NOW, null)));

        mockMvc.perform(get("/api/v1/projects/{projectId}/api-keys", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(keyId.toString()))
                .andExpect(jsonPath("$[0].keyPrefix").value("ls_abcdef123"))
                .andExpect(jsonPath("$[0].active").value(true))
                .andExpect(jsonPath("$[0].apiKey").doesNotExist())
                .andExpect(jsonPath("$[0].keyHash").doesNotExist());
    }

    @Test
    void revokeReturnsNoContent() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID keyId = UUID.randomUUID();
        String token = tokenFor(userId);

        mockMvc.perform(delete("/api/v1/projects/{projectId}/api-keys/{keyId}", projectId, keyId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNoContent());

        verify(apiKeyService).revoke(userId, projectId, keyId);
    }

    private String tokenFor(UUID userId) {
        return jwtService.generateToken(new User(userId, "user@example.com", "hash", "User", Role.USER, NOW, NOW));
    }
}
