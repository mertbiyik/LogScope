package com.logscope.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.logscope.domain.AlertRule;
import com.logscope.domain.LogLevel;
import com.logscope.domain.Project;
import com.logscope.dto.AlertRuleResponse;
import com.logscope.dto.CreateAlertRuleRequest;
import com.logscope.dto.UpdateAlertRuleStatusRequest;
import com.logscope.exception.AlertRuleNameAlreadyExistsException;
import com.logscope.exception.InvalidQueryParameterException;
import com.logscope.exception.ResourceNotFoundException;
import com.logscope.repository.AlertEventRepository;
import com.logscope.repository.AlertRuleRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AlertRuleServiceTest {

    private static final Instant FIXED_TIME = Instant.parse("2026-12-22T12:00:00Z");

    @Mock
    private AlertRuleRepository alertRuleRepository;

    @Mock
    private AlertEventRepository alertEventRepository;

    @Mock
    private ProjectService projectService;

    private AlertRuleService alertRuleService;

    @BeforeEach
    void setUp() {
        alertRuleService = new AlertRuleService(
                alertRuleRepository,
                alertEventRepository,
                projectService,
                Clock.fixed(FIXED_TIME, ZoneOffset.UTC));
    }

    @Test
    void createPersistsRuleWithDefaultsAndTrimsOptionalFields() {
        UUID ownerId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        when(projectService.requireOwnedProject(ownerId, projectId))
                .thenReturn(new Project(projectId, ownerId, "Payments", null, FIXED_TIME, FIXED_TIME));
        when(alertRuleRepository.existsByProjectIdAndName(projectId, "High Error Rate")).thenReturn(false);
        when(alertRuleRepository.saveAndFlush(any(AlertRule.class))).thenAnswer(inv -> inv.getArgument(0));

        AlertRuleResponse response = alertRuleService.create(
                ownerId,
                projectId,
                new CreateAlertRuleRequest(
                        "  High Error Rate  ",
                        LogLevel.ERROR,
                        "  payment-api ",
                        "  timeout ",
                        5,
                        10,
                        null,
                        "https://hooks.example.com/alerts"));

        assertThat(response.name()).isEqualTo("High Error Rate");
        assertThat(response.service()).isEqualTo("payment-api");
        assertThat(response.keyword()).isEqualTo("timeout");
        assertThat(response.cooldownMinutes()).isEqualTo(15);
        assertThat(response.webhookUrl()).isEqualTo("https://hooks.example.com/alerts");
        assertThat(response.enabled()).isTrue();
        assertThat(response.createdAt()).isEqualTo(FIXED_TIME);
    }

    @Test
    void createRejectsDuplicateRuleNameAndInvalidWebhookScheme() {
        UUID ownerId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        when(projectService.requireOwnedProject(ownerId, projectId))
                .thenReturn(new Project(projectId, ownerId, "Payments", null, FIXED_TIME, FIXED_TIME));
        when(alertRuleRepository.existsByProjectIdAndName(projectId, "Dup Rule")).thenReturn(true);

        assertThatThrownBy(() -> alertRuleService.create(
                ownerId, projectId,
                new CreateAlertRuleRequest("Dup Rule", LogLevel.ERROR, null, null, 3, 5, 10, null)))
                .isInstanceOf(AlertRuleNameAlreadyExistsException.class);

        when(alertRuleRepository.existsByProjectIdAndName(projectId, "Bad Webhook")).thenReturn(false);
        assertThatThrownBy(() -> alertRuleService.create(
                ownerId, projectId,
                new CreateAlertRuleRequest("Bad Webhook", LogLevel.ERROR, null, null, 3, 5, 10, "ftp://evil.example/hook")))
                .isInstanceOf(InvalidQueryParameterException.class)
                .hasMessageContaining("http or https");
    }

    @Test
    void updateStatusAndDeleteEnforceOwnershipAndRuleExistence() {
        UUID ownerId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID ruleId = UUID.randomUUID();
        when(projectService.requireOwnedProject(ownerId, projectId))
                .thenReturn(new Project(projectId, ownerId, "Payments", null, FIXED_TIME, FIXED_TIME));

        AlertRule existing = new AlertRule(
                ruleId, projectId, "Rule 1", LogLevel.ERROR, null, null, 3, 5, 15, null, true, FIXED_TIME, FIXED_TIME);
        when(alertRuleRepository.findByIdAndProjectId(ruleId, projectId)).thenReturn(Optional.of(existing));
        when(alertRuleRepository.save(existing)).thenReturn(existing);

        AlertRuleResponse updated = alertRuleService.updateStatus(
                ownerId, projectId, ruleId, new UpdateAlertRuleStatusRequest(false));
        assertThat(updated.enabled()).isFalse();

        alertRuleService.delete(ownerId, projectId, ruleId);
        verify(alertRuleRepository).delete(existing);

        UUID missingId = UUID.randomUUID();
        when(alertRuleRepository.findByIdAndProjectId(missingId, projectId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> alertRuleService.delete(ownerId, projectId, missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
