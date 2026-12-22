package com.logscope.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.logscope.config.ClockConfig;
import com.logscope.config.SecurityConfig;
import com.logscope.domain.Role;
import com.logscope.domain.User;
import com.logscope.dto.BatchLogAcceptedResponse;
import com.logscope.dto.LogAcceptedResponse;
import com.logscope.dto.LogIngestionRequest;
import com.logscope.exception.ErrorResponseFactory;
import com.logscope.exception.GlobalExceptionHandler;
import com.logscope.exception.RateLimitExceededException;
import com.logscope.security.ApiKeyAuthenticationFilter;
import com.logscope.security.ApiKeyPrincipal;
import com.logscope.security.JwtService;
import com.logscope.security.RestAccessDeniedHandler;
import com.logscope.security.RestAuthenticationEntryPoint;
import com.logscope.service.ApiKeyService;
import com.logscope.service.LogIngestionService;
import com.logscope.service.RateLimitService;
import com.logscope.service.RateLimitService.RateLimitDecision;
import com.logscope.support.TestJwtPropertiesConfig;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(LogIngestionController.class)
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
class LogIngestionControllerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
    private static final String VALID_API_KEY = "ls_validApiKey12345678901234567890";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @MockitoBean
    private LogIngestionService logIngestionService;

    @MockitoBean
    private RateLimitService rateLimitService;

    @Test
    void ingestWithValidApiKeyReturns202WithRateLimitHeadersAndIgnoresSpoofedProjectId() throws Exception {
        UUID keyId = UUID.randomUUID();
        UUID authenticatedProjectId = UUID.randomUUID();
        UUID spoofedProjectId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        when(apiKeyService.authenticate(VALID_API_KEY))
                .thenReturn(Optional.of(new ApiKeyPrincipal(keyId, authenticatedProjectId)));
        when(rateLimitService.consume(authenticatedProjectId, 1L))
                .thenReturn(new RateLimitDecision(100, 99));
        when(logIngestionService.ingest(eq(authenticatedProjectId), any(LogIngestionRequest.class)))
                .thenReturn(new LogAcceptedResponse(1, eventId));

        mockMvc.perform(post("/api/v1/logs")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, VALID_API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "projectId": "%s",
                                  "level": "ERROR",
                                  "message": "Unhandled exception in checkout",
                                  "service": "checkout-api",
                                  "traceId": "trace-123",
                                  "metadata": {"cartId": "c-99"}
                                }
                                """.formatted(spoofedProjectId)))
                .andExpect(status().isAccepted())
                .andExpect(header().string(RateLimitService.HEADER_LIMIT, "100"))
                .andExpect(header().string(RateLimitService.HEADER_REMAINING, "99"))
                .andExpect(jsonPath("$.accepted").value(1))
                .andExpect(jsonPath("$.eventId").value(eventId.toString()));

        verify(rateLimitService).consume(authenticatedProjectId, 1L);
        verify(logIngestionService).ingest(eq(authenticatedProjectId), any(LogIngestionRequest.class));
    }

    @Test
    void ingestWhenRateLimitExceededReturns429WithStandardHeadersAndErrorBody() throws Exception {
        UUID projectId = UUID.randomUUID();
        when(apiKeyService.authenticate(VALID_API_KEY))
                .thenReturn(Optional.of(new ApiKeyPrincipal(UUID.randomUUID(), projectId)));
        when(rateLimitService.consume(projectId, 1L))
                .thenThrow(new RateLimitExceededException(100, 15));

        mockMvc.perform(post("/api/v1/logs")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, VALID_API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"level":"INFO","message":"rate limited","service":"demo"}
                                """))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(RateLimitService.HEADER_LIMIT, "100"))
                .andExpect(header().string(RateLimitService.HEADER_REMAINING, "0"))
                .andExpect(header().string(RateLimitService.HEADER_RETRY_AFTER, "15"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.error").value("Too Many Requests"))
                .andExpect(jsonPath("$.message").value("Rate limit exceeded. Try again later."))
                .andExpect(jsonPath("$.path").value("/api/v1/logs"));

        verify(logIngestionService, never()).ingest(any(), any());
    }

    @Test
    void ingestWithoutApiKeyReturns401ErrorResponse() throws Exception {
        mockMvc.perform(post("/api/v1/logs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"level":"INFO","message":"hello","service":"demo"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("Authentication required"))
                .andExpect(jsonPath("$.path").value("/api/v1/logs"));

        verify(logIngestionService, never()).ingest(any(), any());
    }

    @Test
    void ingestWithInvalidOrRevokedApiKeyReturns401ErrorResponse() throws Exception {
        when(apiKeyService.authenticate("ls_revokedOrInvalidKey")).thenReturn(Optional.empty());

        mockMvc.perform(post("/api/v1/logs")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, "ls_revokedOrInvalidKey")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"level":"INFO","message":"hello","service":"demo"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.path").value("/api/v1/logs"));

        verify(logIngestionService, never()).ingest(any(), any());
    }

    @Test
    void ingestRejectsJwtBearerTokenWithoutApiKey() throws Exception {
        String jwt = jwtService.generateToken(
                new User(UUID.randomUUID(), "user@example.com", "hash", "User", Role.USER, NOW, NOW));

        mockMvc.perform(post("/api/v1/logs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"level":"INFO","message":"hello","service":"demo"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        verify(logIngestionService, never()).ingest(any(), any());
    }

    @Test
    void ingestValidationFailureReturns400WithFieldErrors() throws Exception {
        UUID projectId = UUID.randomUUID();
        when(apiKeyService.authenticate(VALID_API_KEY))
                .thenReturn(Optional.of(new ApiKeyPrincipal(UUID.randomUUID(), projectId)));

        mockMvc.perform(post("/api/v1/logs")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, VALID_API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"message":"","service":"   "}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.validationErrors.level").exists())
                .andExpect(jsonPath("$.validationErrors.message").exists())
                .andExpect(jsonPath("$.validationErrors.service").exists());
    }

    @Test
    void ingestBatchJsonArrayConsumesBatchSizeTokensAndReturns202WithHeaders() throws Exception {
        UUID projectId = UUID.randomUUID();
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        when(apiKeyService.authenticate(VALID_API_KEY))
                .thenReturn(Optional.of(new ApiKeyPrincipal(UUID.randomUUID(), projectId)));
        when(rateLimitService.consume(projectId, 2L))
                .thenReturn(new RateLimitDecision(100, 98));
        when(logIngestionService.ingestBatch(eq(projectId), anyList()))
                .thenReturn(new BatchLogAcceptedResponse(2, List.of(id1, id2)));

        mockMvc.perform(post("/api/v1/logs/batch")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, VALID_API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                [
                                  {"level":"INFO","message":"Started job","service":"scheduler"},
                                  {"level":"WARN","message":"High latency","service":"scheduler"}
                                ]
                                """))
                .andExpect(status().isAccepted())
                .andExpect(header().string(RateLimitService.HEADER_LIMIT, "100"))
                .andExpect(header().string(RateLimitService.HEADER_REMAINING, "98"))
                .andExpect(jsonPath("$.accepted").value(2))
                .andExpect(jsonPath("$.eventIds[0]").value(id1.toString()))
                .andExpect(jsonPath("$.eventIds[1]").value(id2.toString()));

        verify(rateLimitService).consume(projectId, 2L);
    }

    @Test
    void ingestBatchRateLimitExceededReturns429() throws Exception {
        UUID projectId = UUID.randomUUID();
        when(apiKeyService.authenticate(VALID_API_KEY))
                .thenReturn(Optional.of(new ApiKeyPrincipal(UUID.randomUUID(), projectId)));
        when(rateLimitService.consume(projectId, 2L))
                .thenThrow(new RateLimitExceededException(5, 24));

        mockMvc.perform(post("/api/v1/logs/batch")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, VALID_API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                [
                                  {"level":"INFO","message":"Log 1","service":"scheduler"},
                                  {"level":"INFO","message":"Log 2","service":"scheduler"}
                                ]
                                """))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(RateLimitService.HEADER_LIMIT, "5"))
                .andExpect(header().string(RateLimitService.HEADER_REMAINING, "0"))
                .andExpect(header().string(RateLimitService.HEADER_RETRY_AFTER, "24"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.path").value("/api/v1/logs/batch"));

        verify(logIngestionService, never()).ingestBatch(any(), anyList());
    }

    @Test
    void ingestBatchEmptyOrOverLimitArrayReturns400() throws Exception {
        UUID projectId = UUID.randomUUID();
        when(apiKeyService.authenticate(VALID_API_KEY))
                .thenReturn(Optional.of(new ApiKeyPrincipal(UUID.randomUUID(), projectId)));

        mockMvc.perform(post("/api/v1/logs/batch")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, VALID_API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.validationErrors").isNotEmpty());

        String oversizedArray = IntStream.range(0, 101)
                .mapToObj(i -> """
                        {"level":"INFO","message":"msg-%d","service":"svc"}
                        """.formatted(i))
                .collect(Collectors.joining(",", "[", "]"));

        mockMvc.perform(post("/api/v1/logs/batch")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, VALID_API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(oversizedArray))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.validationErrors").isNotEmpty());

        verify(logIngestionService, never()).ingestBatch(any(), anyList());
    }

    @Test
    void ingestBatchInvalidElementReturns400() throws Exception {
        UUID projectId = UUID.randomUUID();
        when(apiKeyService.authenticate(VALID_API_KEY))
                .thenReturn(Optional.of(new ApiKeyPrincipal(UUID.randomUUID(), projectId)));

        mockMvc.perform(post("/api/v1/logs/batch")
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, VALID_API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                [
                                  {"level":"INFO","message":"","service":"scheduler"}
                                ]
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.validationErrors").isNotEmpty());
    }
}
