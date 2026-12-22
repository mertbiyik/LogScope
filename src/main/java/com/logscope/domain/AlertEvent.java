package com.logscope.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "alert_events")
public class AlertEvent {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "rule_id", nullable = false, updatable = false)
    private UUID ruleId;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    @Column(name = "matched_count", nullable = false, updatable = false)
    private long matchedCount;

    @Column(name = "threshold_count", nullable = false, updatable = false)
    private int thresholdCount;

    @Column(name = "window_minutes", nullable = false, updatable = false)
    private int windowMinutes;

    @Enumerated(EnumType.STRING)
    @Column(name = "webhook_status", nullable = false, length = 20)
    private WebhookDeliveryStatus webhookStatus;

    @Column(name = "message", nullable = false, length = 500)
    private String message;

    @Column(name = "triggered_at", nullable = false, updatable = false)
    private Instant triggeredAt;

    protected AlertEvent() {
    }

    public AlertEvent(
            UUID id,
            UUID ruleId,
            UUID projectId,
            long matchedCount,
            int thresholdCount,
            int windowMinutes,
            WebhookDeliveryStatus webhookStatus,
            String message,
            Instant triggeredAt) {
        this.id = id;
        this.ruleId = ruleId;
        this.projectId = projectId;
        this.matchedCount = matchedCount;
        this.thresholdCount = thresholdCount;
        this.windowMinutes = windowMinutes;
        this.webhookStatus = webhookStatus;
        this.message = message;
        this.triggeredAt = triggeredAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getRuleId() {
        return ruleId;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public long getMatchedCount() {
        return matchedCount;
    }

    public int getThresholdCount() {
        return thresholdCount;
    }

    public int getWindowMinutes() {
        return windowMinutes;
    }

    public WebhookDeliveryStatus getWebhookStatus() {
        return webhookStatus;
    }

    public String getMessage() {
        return message;
    }

    public Instant getTriggeredAt() {
        return triggeredAt;
    }
}
