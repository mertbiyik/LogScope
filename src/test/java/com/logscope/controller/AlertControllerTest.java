package com.logscope.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.logscope.config.ClockConfig;
import com.logscope.config.SecurityConfig;
import com.logscope.domain.LogLevel;
import com.logscope.domain.Role;
import com.logscope.domain.User;
import com.logscope.domain.WebhookDeliveryStatus;
import com.logscope.dto.AlertEventResponse;
import com.logscope.dto.AlertRuleResponse;
import com.logscope.dto.CreateAlertRuleRequest;
import com.logscope.dto.UpdateAlertRuleStatusRequest;
import com.logscope.exception.AlertRuleNameAlreadyExistsException;
import com.logscope.exception.ErrorResponseFactory;
import com.logscope.exception.GlobalExceptionHandler;
import com.logscope.exception.ResourceNotFoundException;
import com.logscope.security.JwtService;
import com.logscope.security.RestAccessDeniedHandler;
import com.logscope.security.RestAuthenticationEntryPoint;
import com.logscope.service.AlertRuleService;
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

@WebMvcTest(AlertController.class)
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
class AlertControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-22T12:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private AlertRuleService alertRuleService;

    @Test
    void endpointsRequireJwtAuthentication() throws Exception {
        UUID projectId = UUID.randomUUID();

        mockMvc.perform(get("/api/v1/projects/{projectId}/alerts/rules", projectId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void createListToggleDeleteRulesAndListEvents() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID ruleId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        String token = tokenFor(userId);

        AlertRuleResponse rule = new AlertRuleResponse(
                ruleId, projectId, "Spike", LogLevel.ERROR, "billing", null, 3, 5, 15, null, true, null, NOW, NOW);
        AlertRuleResponse disabled = new AlertRuleResponse(
                ruleId, projectId, "Spike", LogLevel.ERROR, "billing", null, 3, 5, 15, null, false, null, NOW, NOW);
        AlertEventResponse event = new AlertEventResponse(
                eventId, ruleId, projectId, 4L, 3, 5, WebhookDeliveryStatus.SKIPPED, "Triggered", NOW);

        when(alertRuleService.create(eq(userId), eq(projectId), any(CreateAlertRuleRequest.class))).thenReturn(rule);
        when(alertRuleService.listRules(userId, projectId)).thenReturn(List.of(rule));
        when(alertRuleService.updateStatus(eq(userId), eq(projectId), eq(ruleId), any(UpdateAlertRuleStatusRequest.class)))
                .thenReturn(disabled);
        when(alertRuleService.listEvents(userId, projectId)).thenReturn(List.of(event));

        mockMvc.perform(post("/api/v1/projects/{projectId}/alerts/rules", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Spike",
                                  "level": "ERROR",
                                  "service": "billing",
                                  "thresholdCount": 3,
                                  "windowMinutes": 5
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(ruleId.toString()))
                .andExpect(jsonPath("$.enabled").value(true));

        mockMvc.perform(get("/api/v1/projects/{projectId}/alerts/rules", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Spike"));

        mockMvc.perform(patch("/api/v1/projects/{projectId}/alerts/rules/{ruleId}", projectId, ruleId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\": false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        mockMvc.perform(get("/api/v1/projects/{projectId}/alerts/events", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].matchedCount").value(4));

        mockMvc.perform(delete("/api/v1/projects/{projectId}/alerts/rules/{ruleId}", projectId, ruleId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNoContent());

        verify(alertRuleService).delete(userId, projectId, ruleId);
    }

    @Test
    void duplicateRuleReturns409AndForeignProjectReturns404() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        String token = tokenFor(userId);

        when(alertRuleService.create(eq(userId), eq(projectId), any(CreateAlertRuleRequest.class)))
                .thenThrow(new AlertRuleNameAlreadyExistsException("An alert rule with this name already exists"));

        mockMvc.perform(post("/api/v1/projects/{projectId}/alerts/rules", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Spike",
                                  "level": "ERROR",
                                  "thresholdCount": 3,
                                  "windowMinutes": 5
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        when(alertRuleService.listRules(userId, projectId))
                .thenThrow(new ResourceNotFoundException("Project not found"));

        mockMvc.perform(get("/api/v1/projects/{projectId}/alerts/rules", projectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    private String tokenFor(UUID userId) {
        return jwtService.generateToken(new User(userId, "user@example.com", "hash", "User", Role.USER, NOW, NOW));
    }
}
