package com.logscope.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.logscope.domain.AlertEvent;
import com.logscope.domain.AlertRule;
import com.logscope.domain.LogDocument;
import com.logscope.domain.LogLevel;
import com.logscope.domain.WebhookDeliveryStatus;
import com.logscope.dto.AlertWebhookPayload;
import com.logscope.repository.AlertEventRepository;
import com.logscope.repository.AlertRuleRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.elasticsearch.client.elc.NativeQuery;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;

@ExtendWith(MockitoExtension.class)
class AlertEvaluationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-22T12:00:00Z");

    @Mock
    private AlertRuleRepository alertRuleRepository;

    @Mock
    private AlertEventRepository alertEventRepository;

    @Mock
    private ElasticsearchOperations elasticsearchOperations;

    @Mock
    private WebhookNotificationService webhookNotificationService;

    private SimpleMeterRegistry meterRegistry;
    private AlertEvaluationService evaluationService;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        LogScopeMetrics metrics = new LogScopeMetrics(meterRegistry);
        evaluationService = new AlertEvaluationService(
                alertRuleRepository,
                alertEventRepository,
                elasticsearchOperations,
                webhookNotificationService,
                metrics,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void evaluateRuleTriggersEventDispatchesWebhookAndIncrementsMetricWhenThresholdMet() {
        AlertRule rule = new AlertRule(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Payment Errors",
                LogLevel.ERROR,
                "payment-service",
                "timeout",
                3,
                10,
                15,
                "https://hooks.example.com/alert",
                true,
                NOW,
                NOW);
        when(elasticsearchOperations.count(any(NativeQuery.class), eq(LogDocument.class))).thenReturn(5L);
        when(webhookNotificationService.send(eq("https://hooks.example.com/alert"), any(AlertWebhookPayload.class)))
                .thenReturn(WebhookDeliveryStatus.SENT);

        boolean triggered = evaluationService.evaluateRule(rule);

        assertThat(triggered).isTrue();
        assertThat(rule.getLastTriggeredAt()).isEqualTo(NOW);

        ArgumentCaptor<AlertEvent> eventCaptor = ArgumentCaptor.forClass(AlertEvent.class);
        verify(alertEventRepository).save(eventCaptor.capture());
        AlertEvent savedEvent = eventCaptor.getValue();
        assertThat(savedEvent.getMatchedCount()).isEqualTo(5L);
        assertThat(savedEvent.getWebhookStatus()).isEqualTo(WebhookDeliveryStatus.SENT);
        assertThat(savedEvent.getMessage()).contains("Payment Errors").contains("5 ERROR logs");
        verify(alertRuleRepository).save(rule);
        assertThat(meterRegistry.get(LogScopeMetrics.ALERTS_TRIGGERED_METRIC)
                .tag("level", "ERROR").counter().count()).isEqualTo(1.0);
    }

    @Test
    void evaluateRuleSkipsWhenBelowThresholdOrWithinCooldown() {
        AlertRule belowThreshold = new AlertRule(
                UUID.randomUUID(), UUID.randomUUID(), "Low", LogLevel.WARN, null, null, 5, 10, 15, null, true, NOW, NOW);
        when(elasticsearchOperations.count(any(NativeQuery.class), eq(LogDocument.class))).thenReturn(2L);

        assertThat(evaluationService.evaluateRule(belowThreshold)).isFalse();
        verify(alertEventRepository, never()).save(any());

        AlertRule inCooldown = new AlertRule(
                UUID.randomUUID(), UUID.randomUUID(), "Cooldown", LogLevel.ERROR, null, null, 1, 10, 15, null, true, NOW, NOW);
        inCooldown.setLastTriggeredAt(NOW.minusSeconds(300));

        assertThat(evaluationService.evaluateRule(inCooldown)).isFalse();
        assertThat(meterRegistry.get(LogScopeMetrics.ALERTS_TRIGGERED_METRIC)
                .tag("level", "ERROR").counter().count()).isEqualTo(0.0);
    }
}
