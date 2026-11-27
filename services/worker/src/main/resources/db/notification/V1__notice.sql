CREATE TABLE notification_intents (
    id UUID PRIMARY KEY,

    -- event_id do domain event tự mang theo. Đây là business idempotency key.
    -- Khi Spring Modulith retry/resubmit cùng một event, Notification sẽ thấy lại cùng source_event_id.
    source_event_id UUID NOT NULL,

    -- Opaque IDs: Notification không FK/join trực tiếp sang bảng orders/user_accounts.
    -- Đây là nguyên tắc boundary: module khác sở hữu lifecycle của các aggregate đó.
    order_id UUID NOT NULL,
    recipient_user_id UUID NOT NULL,

    notification_type VARCHAR(40) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

    -- occurred_at là lúc business event xảy ra; created_at là lúc listener materialize intent.
    -- Hai timestamp khác nhau giúp quan sát độ trễ event processing.
    occurred_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT ck_notification_intents_type CHECK (
        notification_type IN ('ORDER_PLACED', 'ORDER_CONFIRMED', 'ORDER_CANCELLED')
    ),
    CONSTRAINT ck_notification_intents_status CHECK (
        status IN ('PENDING', 'SENT', 'FAILED')
    ),

    -- HÀNG RÀO IDEMPOTENCY QUAN TRỌNG NHẤT CỦA LISTENER.
    -- Event Publication Registry có thể retry event nhiều lần. Side-effect phải chịu được at-least-once delivery.
    -- Cùng một source_event_id + notification_type chỉ được materialize đúng một intent.
    CONSTRAINT uq_notification_intents_source_event_type
        UNIQUE (source_event_id, notification_type)
);

CREATE INDEX idx_notification_intents_recipient_created
    ON notification_intents(recipient_user_id, created_at DESC);

CREATE INDEX idx_notification_intents_status_created
    ON notification_intents(status, created_at);

-- Gửi email theo outbox intent, batch worker với retry/backoff.
ALTER TABLE notification_intents ADD COLUMN attempts INTEGER NOT NULL DEFAULT 0;
ALTER TABLE notification_intents ADD COLUMN next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE notification_intents ADD COLUMN sent_at TIMESTAMPTZ;
CREATE INDEX idx_notification_intents_due ON notification_intents (next_attempt_at, created_at)
    WHERE status = 'PENDING';

ALTER TABLE notification_intents ADD COLUMN read_at TIMESTAMPTZ;

-- Marker ghi bởi script cutover sau khi chuyển đủ dữ liệu lịch sử V15.
CREATE TABLE v16_cutover (id INTEGER PRIMARY KEY CHECK(id=1), completed_at TIMESTAMPTZ NOT NULL DEFAULT now());
