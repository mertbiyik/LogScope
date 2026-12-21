package com.logscope.controller;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.logscope.config.ClockConfig;
import com.logscope.config.SecurityConfig;
import com.logscope.domain.LogLevel;
import com.logscope.domain.Role;
import com.logscope.domain.User;
import com.logscope.dto.LogEntryResponse;
import com.logscope.dto.LogSearchResponse;
import com.logscope.dto.LogStatsResponse;
import com.logscope.dto.TimeBucketResponse;
import com.logscope.exception.ErrorResponseFactory;
import com.logscope.exception.GlobalExceptionHandler;
import com.logscope.exception.InvalidQueryParameterException;
import com.logscope.exception.ResourceNotFoundException;
import com.logscope.security.ApiKeyAuthenticationFilter;
import com.logscope.security.JwtService;
import com.logscope.security.RestAccessDeniedHandler;
import com.logscope.security.RestAuthenticationEntryPoint;
import com.logscope.service.LogQueryService;
import com.logscope.support.TestJwtPropertiesConfig;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(LogQueryController.class)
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
class LogQueryControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private LogQueryService logQueryService;

    @Test
    void searchAndStatsRequireJwtAndRejectApiKeyHeader() throws Exception {
        UUID projectId = UUID.randomUUID();

        mockMvc.perform(get("/api/v1/projects/{projectId}/logs", projectId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get("/api/v1/projects/{projectId}/logs/stats", projectId)
                        .header(ApiKeyAuthenticationFilter.API_KEY_HEADER, "ls_someApiKey12345"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void searchReturnsPaginatedLogsForAuthorizedOwner() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        String token = tokenFor(userId);

        LogEntryResponse entry = new LogEntryResponse(
                eventId, projectId, LogLevel.ERROR, "Timeout", "billing", NOW, NOW, "tr-1", Map.of("k", "v"));
        when(logQueryService.search(
                eq(userId), eq(projectId), eq("timeout"), eq("error"), isNull(), isNull(), isNull(),
                eq(0), eq(20), eq("desc")))
                .thenReturn(new LogSearchResponse(List.of(entry), 0, 20, 1L, 1));

        mockMvc.perform(get("/api/v1/projects/{projectId}/logs", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .param("q", "timeout")
                        .param("level", "error"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items[0].eventId").value(eventId.toString()))
                .andExpect(jsonPath("$.items[0].level").value("ERROR"));
    }

    @Test
    void searchOrStatsForUnownedProjectReturns404() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        String token = tokenFor(userId);

        when(logQueryService.getStats(eq(userId), eq(projectId), isNull(), isNull(), eq("1h")))
                .thenThrow(new ResourceNotFoundException("Project not found"));

        mockMvc.perform(get("/api/v1/projects/{projectId}/logs/stats", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Project not found"));
    }

    @Test
    void statsWithInvalidIntervalReturns400ErrorResponse() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        String token = tokenFor(userId);

        when(logQueryService.getStats(eq(userId), eq(projectId), isNull(), isNull(), eq("99y")))
                .thenThrow(new InvalidQueryParameterException("Unsupported interval '99y'"));

        mockMvc.perform(get("/api/v1/projects/{projectId}/logs/stats", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .param("interval", "99y"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Unsupported interval '99y'"));
    }

    @Test
    void statsReturnsAggregatedResponse() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        String token = tokenFor(userId);

        LogStatsResponse stats = new LogStatsResponse(
                4L,
                1L,
                0.25,
                Map.of("INFO", 3L, "ERROR", 1L),
                Map.of("orders", 4L),
                List.of(new TimeBucketResponse(NOW, 4L)));
        when(logQueryService.getStats(eq(userId), eq(projectId), isNull(), isNull(), eq("15m")))
                .thenReturn(stats);

        mockMvc.perform(get("/api/v1/projects/{projectId}/logs/stats", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .param("interval", "15m"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(4))
                .andExpect(jsonPath("$.errorCount").value(1))
                .andExpect(jsonPath("$.errorRate").value(0.25))
                .andExpect(jsonPath("$.byLevel.ERROR").value(1))
                .andExpect(jsonPath("$.byService.orders").value(4))
                .andExpect(jsonPath("$.buckets[0].count").value(4));
    }

    private String tokenFor(UUID userId) {
        return jwtService.generateToken(new User(userId, "user@example.com", "hash", "User", Role.USER, NOW, NOW));
    }
}
