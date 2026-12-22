package com.logscope.service;

import com.logscope.domain.AlertEvent;
import com.logscope.domain.AlertRule;
import com.logscope.domain.Project;
import com.logscope.dto.AlertEventResponse;
import com.logscope.dto.AlertRuleResponse;
import com.logscope.dto.CreateAlertRuleRequest;
import com.logscope.dto.UpdateAlertRuleStatusRequest;
import com.logscope.exception.AlertRuleNameAlreadyExistsException;
import com.logscope.exception.InvalidQueryParameterException;
import com.logscope.exception.ResourceNotFoundException;
import com.logscope.repository.AlertEventRepository;
import com.logscope.repository.AlertRuleRepository;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AlertRuleService {

    private static final int DEFAULT_COOLDOWN_MINUTES = 15;
    private static final String RULE_NOT_FOUND_MESSAGE = "Alert rule not found";
    private static final String RULE_NAME_EXISTS_MESSAGE = "An alert rule with this name already exists";

    private final AlertRuleRepository alertRuleRepository;
    private final AlertEventRepository alertEventRepository;
    private final ProjectService projectService;
    private final Clock clock;

    public AlertRuleService(
            AlertRuleRepository alertRuleRepository,
            AlertEventRepository alertEventRepository,
            ProjectService projectService,
            Clock clock) {
        this.alertRuleRepository = alertRuleRepository;
        this.alertEventRepository = alertEventRepository;
        this.projectService = projectService;
        this.clock = clock;
    }

    @Transactional
    public AlertRuleResponse create(UUID ownerId, UUID projectId, CreateAlertRuleRequest request) {
        Project project = projectService.requireOwnedProject(ownerId, projectId);
        String name = request.name().trim();
        if (alertRuleRepository.existsByProjectIdAndName(project.getId(), name)) {
            throw new AlertRuleNameAlreadyExistsException(RULE_NAME_EXISTS_MESSAGE);
        }

        String service = normalizeOptional(request.service());
        String keyword = normalizeOptional(request.keyword());
        String webhookUrl = validateAndNormalizeWebhookUrl(request.webhookUrl());
        int cooldownMinutes = request.cooldownMinutes() != null
                ? request.cooldownMinutes()
                : DEFAULT_COOLDOWN_MINUTES;

        Instant now = Instant.now(clock);
        AlertRule rule = new AlertRule(
                UUID.randomUUID(),
                project.getId(),
                name,
                request.level(),
                service,
                keyword,
                request.thresholdCount(),
                request.windowMinutes(),
                cooldownMinutes,
                webhookUrl,
                true,
                now,
                now);

        try {
            rule = alertRuleRepository.saveAndFlush(rule);
        } catch (DataIntegrityViolationException ex) {
            throw new AlertRuleNameAlreadyExistsException(RULE_NAME_EXISTS_MESSAGE);
        }

        return toRuleResponse(rule);
    }

    @Transactional(readOnly = true)
    public List<AlertRuleResponse> listRules(UUID ownerId, UUID projectId) {
        Project project = projectService.requireOwnedProject(ownerId, projectId);
        return alertRuleRepository.findAllByProjectIdOrderByCreatedAtDesc(project.getId()).stream()
                .map(this::toRuleResponse)
                .toList();
    }

    @Transactional
    public AlertRuleResponse updateStatus(
            UUID ownerId,
            UUID projectId,
            UUID ruleId,
            UpdateAlertRuleStatusRequest request) {
        Project project = projectService.requireOwnedProject(ownerId, projectId);
        AlertRule rule = alertRuleRepository.findByIdAndProjectId(ruleId, project.getId())
                .orElseThrow(() -> new ResourceNotFoundException(RULE_NOT_FOUND_MESSAGE));

        rule.setEnabled(request.enabled());
        rule.setUpdatedAt(Instant.now(clock));
        return toRuleResponse(alertRuleRepository.save(rule));
    }

    @Transactional
    public void delete(UUID ownerId, UUID projectId, UUID ruleId) {
        Project project = projectService.requireOwnedProject(ownerId, projectId);
        AlertRule rule = alertRuleRepository.findByIdAndProjectId(ruleId, project.getId())
                .orElseThrow(() -> new ResourceNotFoundException(RULE_NOT_FOUND_MESSAGE));
        alertRuleRepository.delete(rule);
    }

    @Transactional(readOnly = true)
    public List<AlertEventResponse> listEvents(UUID ownerId, UUID projectId) {
        Project project = projectService.requireOwnedProject(ownerId, projectId);
        return alertEventRepository.findTop50ByProjectIdOrderByTriggeredAtDesc(project.getId()).stream()
                .map(this::toEventResponse)
                .toList();
    }

    private String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private String validateAndNormalizeWebhookUrl(String webhookUrl) {
        String normalized = normalizeOptional(webhookUrl);
        if (normalized == null) {
            return null;
        }
        try {
            URI uri = URI.create(normalized);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if ((!"http".equals(scheme) && !"https".equals(scheme)) || uri.getHost() == null) {
                throw new InvalidQueryParameterException("Webhook URL must be a valid http or https URL");
            }
            return normalized;
        } catch (IllegalArgumentException ex) {
            throw new InvalidQueryParameterException("Webhook URL must be a valid http or https URL");
        }
    }

    private AlertRuleResponse toRuleResponse(AlertRule rule) {
        return new AlertRuleResponse(
                rule.getId(),
                rule.getProjectId(),
                rule.getName(),
                rule.getLevel(),
                rule.getService(),
                rule.getKeyword(),
                rule.getThresholdCount(),
                rule.getWindowMinutes(),
                rule.getCooldownMinutes(),
                rule.getWebhookUrl(),
                rule.isEnabled(),
                rule.getLastTriggeredAt(),
                rule.getCreatedAt(),
                rule.getUpdatedAt());
    }

    private AlertEventResponse toEventResponse(AlertEvent event) {
        return new AlertEventResponse(
                event.getId(),
                event.getRuleId(),
                event.getProjectId(),
                event.getMatchedCount(),
                event.getThresholdCount(),
                event.getWindowMinutes(),
                event.getWebhookStatus(),
                event.getMessage(),
                event.getTriggeredAt());
    }
}
