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
@Table(name = "alert_rules")
public class AlertRule {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "level", nullable = false, length = 20)
    private LogLevel level;

    @Column(name = "service", length = 100)
    private String service;

    @Column(name = "keyword", length = 200)
    private String keyword;

    @Column(name = "threshold_count", nullable = false)
    private int thresholdCount;

    @Column(name = "window_minutes", nullable = false)
    private int windowMinutes;

    @Column(name = "cooldown_minutes", nullable = false)
    private int cooldownMinutes;

    @Column(name = "webhook_url", length = 500)
    private String webhookUrl;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "last_triggered_at")
    private Instant lastTriggeredAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AlertRule() {
    }

    public AlertRule(
            UUID id,
            UUID projectId,
            String name,
            LogLevel level,
            String service,
            String keyword,
            int thresholdCount,
            int windowMinutes,
            int cooldownMinutes,
            String webhookUrl,
            boolean enabled,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.projectId = projectId;
        this.name = name;
        this.level = level;
        this.service = service;
        this.keyword = keyword;
        this.thresholdCount = thresholdCount;
        this.windowMinutes = windowMinutes;
        this.cooldownMinutes = cooldownMinutes;
        this.webhookUrl = webhookUrl;
        this.enabled = enabled;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public String getName() {
        return name;
    }

    public LogLevel getLevel() {
        return level;
    }

    public String getService() {
        return service;
    }

    public String getKeyword() {
        return keyword;
    }

    public int getThresholdCount() {
        return thresholdCount;
    }

    public int getWindowMinutes() {
        return windowMinutes;
    }

    public int getCooldownMinutes() {
        return cooldownMinutes;
    }

    public String getWebhookUrl() {
        return webhookUrl;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Instant getLastTriggeredAt() {
        return lastTriggeredAt;
    }

    public void setLastTriggeredAt(Instant lastTriggeredAt) {
        this.lastTriggeredAt = lastTriggeredAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
