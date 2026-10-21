CREATE TABLE notification_outbox (
    id UUID PRIMARY KEY,
    alert_id UUID NOT NULL REFERENCES alerts(id) ON DELETE CASCADE,
    channel VARCHAR(20) NOT NULL DEFAULT 'WEBHOOK',
    payload_json TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempt_count INTEGER NOT NULL DEFAULT 0,
    last_attempt_at TIMESTAMP WITH TIME ZONE,
    next_attempt_at TIMESTAMP WITH TIME ZONE,
    last_error VARCHAR(500),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_notification_outbox_alert_id ON notification_outbox(alert_id);

-- The dispatcher polls for rows due to (re)try; this is its hot-path lookup.
CREATE INDEX idx_notification_outbox_status_next_attempt ON notification_outbox(status, next_attempt_at);
