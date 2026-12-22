package com.logscope.service;

import co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import com.logscope.domain.AlertEvent;
import com.logscope.domain.AlertRule;
import com.logscope.domain.LogDocument;
import com.logscope.domain.WebhookDeliveryStatus;
import com.logscope.dto.AlertWebhookPayload;
import com.logscope.repository.AlertEventRepository;
import com.logscope.repository.AlertRuleRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.elasticsearch.client.elc.NativeQuery;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class AlertEvaluationService {

    private static final Logger log = LoggerFactory.getLogger(AlertEvaluationService.class);

    private final AlertRuleRepository alertRuleRepository;
    private final AlertEventRepository alertEventRepository;
    private final ElasticsearchOperations elasticsearchOperations;
    private final WebhookNotificationService webhookNotificationService;
    private final LogScopeMetrics metrics;
    private final Clock clock;

    public AlertEvaluationService(
            AlertRuleRepository alertRuleRepository,
            AlertEventRepository alertEventRepository,
            ElasticsearchOperations elasticsearchOperations,
            WebhookNotificationService webhookNotificationService,
            LogScopeMetrics metrics,
            Clock clock) {
        this.alertRuleRepository = alertRuleRepository;
        this.alertEventRepository = alertEventRepository;
        this.elasticsearchOperations = elasticsearchOperations;
        this.webhookNotificationService = webhookNotificationService;
        this.metrics = metrics;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${logscope.alerting.evaluation-interval-ms:30000}")
    public void evaluateAllEnabledRules() {
        List<AlertRule> rules = alertRuleRepository.findAllByEnabledTrue();
        for (AlertRule rule : rules) {
            try {
                evaluateRule(rule);
            } catch (RuntimeException ex) {
                log.error(
                        "Failed to evaluate alert rule: ruleId={}, projectId={}",
                        rule.getId(),
                        rule.getProjectId(),
                        ex);
            }
        }
    }

    public boolean evaluateRule(AlertRule rule) {
        if (!rule.isEnabled()) {
            return false;
        }
        Instant now = Instant.now(clock);
        if (isInCooldown(rule, now)) {
            return false;
        }

        Instant windowStart = now.minus(Duration.ofMinutes(rule.getWindowMinutes()));
        long matchedCount = countMatchingLogs(rule, windowStart, now);
        if (matchedCount < rule.getThresholdCount()) {
            return false;
        }

        UUID eventId = UUID.randomUUID();
        String message = buildAlertMessage(rule, matchedCount);
        AlertWebhookPayload payload = new AlertWebhookPayload(
                eventId,
                rule.getId(),
                rule.getName(),
                rule.getProjectId(),
                rule.getLevel(),
                rule.getService(),
                rule.getKeyword(),
                matchedCount,
                rule.getThresholdCount(),
                rule.getWindowMinutes(),
                message,
                now);

        WebhookDeliveryStatus webhookStatus = webhookNotificationService.send(rule.getWebhookUrl(), payload);

        AlertEvent event = new AlertEvent(
                eventId,
                rule.getId(),
                rule.getProjectId(),
                matchedCount,
                rule.getThresholdCount(),
                rule.getWindowMinutes(),
                webhookStatus,
                message,
                now);
        alertEventRepository.save(event);

        rule.setLastTriggeredAt(now);
        rule.setUpdatedAt(now);
        alertRuleRepository.save(rule);

        metrics.recordAlertTriggered(rule.getLevel());
        log.info(
                "Alert rule triggered: ruleId={}, projectId={}, level={}, matchedCount={}, webhookStatus={}",
                rule.getId(),
                rule.getProjectId(),
                rule.getLevel(),
                matchedCount,
                webhookStatus);
        return true;
    }

    private boolean isInCooldown(AlertRule rule, Instant now) {
        if (rule.getLastTriggeredAt() == null) {
            return false;
        }
        Instant cooldownEndsAt = rule.getLastTriggeredAt().plus(Duration.ofMinutes(rule.getCooldownMinutes()));
        return now.isBefore(cooldownEndsAt);
    }

    private long countMatchingLogs(AlertRule rule, Instant from, Instant to) {
        BoolQuery.Builder boolBuilder = new BoolQuery.Builder();
        boolBuilder.filter(termQuery("projectId", rule.getProjectId().toString()));
        boolBuilder.filter(termQuery("level", rule.getLevel().name()));
        if (rule.getService() != null && !rule.getService().isBlank()) {
            boolBuilder.filter(termQuery("service", rule.getService()));
        }
        boolBuilder.filter(Query.of(q -> q.range(r -> r.date(d -> d
                .field("timestamp")
                .gte(from.toString())
                .lte(to.toString())))));
        if (rule.getKeyword() != null && !rule.getKeyword().isBlank()) {
            String keyword = rule.getKeyword();
            boolBuilder.must(Query.of(q -> q.match(m -> m.field("message").query(keyword))));
        }

        NativeQuery countQuery = NativeQuery.builder()
                .withQuery(Query.of(q -> q.bool(boolBuilder.build())))
                .build();
        return elasticsearchOperations.count(countQuery, LogDocument.class);
    }

    private Query termQuery(String field, String value) {
        return Query.of(q -> q.term(t -> t.field(field).value(value)));
    }

    private String buildAlertMessage(AlertRule rule, long matchedCount) {
        String scope = rule.getService() != null ? " in service '" + rule.getService() + "'" : "";
        String keywordPart = rule.getKeyword() != null ? " matching '" + rule.getKeyword() + "'" : "";
        String full = String.format(
                "Rule '%s' triggered: %d %s logs%s%s in last %d min (threshold: %d)",
                rule.getName(),
                matchedCount,
                rule.getLevel(),
                scope,
                keywordPart,
                rule.getWindowMinutes(),
                rule.getThresholdCount());
        return full.length() > 500 ? full.substring(0, 500) : full;
    }
}
