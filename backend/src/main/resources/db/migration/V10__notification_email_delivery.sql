-- Gửi email theo outbox intent, batch worker với retry/backoff.
ALTER TABLE notification_intents ADD COLUMN attempts INTEGER NOT NULL DEFAULT 0;
ALTER TABLE notification_intents ADD COLUMN next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE notification_intents ADD COLUMN sent_at TIMESTAMPTZ;
CREATE INDEX idx_notification_intents_due ON notification_intents (next_attempt_at, created_at)
    WHERE status = 'PENDING';
