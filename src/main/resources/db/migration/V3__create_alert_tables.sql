CREATE TABLE alert_rules (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL,
    name VARCHAR(100) NOT NULL,
    level VARCHAR(20) NOT NULL,
    service VARCHAR(100),
    keyword VARCHAR(200),
    threshold_count INT NOT NULL,
    window_minutes INT NOT NULL,
    cooldown_minutes INT NOT NULL DEFAULT 15,
    webhook_url VARCHAR(500),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    last_triggered_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_alert_rules_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT uk_alert_rules_project_name UNIQUE (project_id, name),
    CONSTRAINT ck_alert_rules_level CHECK (level IN ('TRACE', 'DEBUG', 'INFO', 'WARN', 'ERROR', 'FATAL')),
    CONSTRAINT ck_alert_rules_threshold CHECK (threshold_count >= 1),
    CONSTRAINT ck_alert_rules_window CHECK (window_minutes >= 1 AND window_minutes <= 1440),
    CONSTRAINT ck_alert_rules_cooldown CHECK (cooldown_minutes >= 1 AND cooldown_minutes <= 1440)
);

CREATE INDEX idx_alert_rules_project_id ON alert_rules (project_id);
CREATE INDEX idx_alert_rules_enabled ON alert_rules (enabled);

CREATE TABLE alert_events (
    id UUID PRIMARY KEY,
    rule_id UUID NOT NULL,
    project_id UUID NOT NULL,
    matched_count BIGINT NOT NULL,
    threshold_count INT NOT NULL,
    window_minutes INT NOT NULL,
    webhook_status VARCHAR(20) NOT NULL,
    message VARCHAR(500) NOT NULL,
    triggered_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_alert_events_rule FOREIGN KEY (rule_id) REFERENCES alert_rules (id) ON DELETE CASCADE,
    CONSTRAINT fk_alert_events_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT ck_alert_events_webhook_status CHECK (webhook_status IN ('SKIPPED', 'SENT', 'FAILED'))
);

CREATE INDEX idx_alert_events_project_triggered_at ON alert_events (project_id, triggered_at DESC);
CREATE INDEX idx_alert_events_rule_id ON alert_events (rule_id);
