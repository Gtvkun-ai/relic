-- V15 ứng dụng, migration tiếp theo là V14 (V14 GraphQL không đổi schema).
-- Không tạo FK xuyên module: product_id là opaque ID của Catalog.
CREATE TABLE analytics_outbox (
    event_id UUID PRIMARY KEY,
    product_id UUID NOT NULL,
    payload TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ
);
CREATE INDEX idx_analytics_outbox_due ON analytics_outbox(next_attempt_at,created_at) WHERE published_at IS NULL;

-- Event log bất biến là read model đơn giản; primary key chống đếm trùng khi Kafka giao lại.
CREATE TABLE analytics_events (
    event_id UUID PRIMARY KEY,
    product_id UUID NOT NULL,
    event_type VARCHAR(24) NOT NULL,
    quantity INTEGER NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_analytics_event CHECK (
        (event_type = 'PRODUCT_VIEWED' AND quantity = 1) OR
        (event_type = 'PRODUCT_CONFIRMED' AND quantity BETWEEN 1 AND 99)
    )
);
CREATE INDEX idx_analytics_events_window ON analytics_events(occurred_at,product_id);

-- Quarantine: dữ liệu sai format được ghi lại theo vị trí Kafka, không log payload có thể chứa dữ liệu lạ.
CREATE TABLE analytics_rejected_records (
    topic VARCHAR(249) NOT NULL,
    partition_id INTEGER NOT NULL,
    record_offset BIGINT NOT NULL,
    rejected_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY(topic, partition_id, record_offset)
);
