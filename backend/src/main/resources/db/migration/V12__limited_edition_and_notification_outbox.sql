-- V12: Một sản phẩm chỉ có một Drop; serial duy nhất trong phạm vi sản phẩm.
-- Nếu DB cũ có dữ liệu trùng, migration dừng để quản trị viên đối soát (không tự xóa).
ALTER TABLE drops ADD CONSTRAINT uq_drops_product UNIQUE (product_id);
ALTER TABLE drops ADD CONSTRAINT ck_drops_edition CHECK (edition_size > 0 AND per_account_limit BETWEEN 1 AND edition_size AND opens_at < closes_at);
ALTER TABLE certificates ADD CONSTRAINT uq_certificates_product_serial UNIQUE (product_id, serial_number);
ALTER TABLE notification_intents ADD COLUMN read_at TIMESTAMPTZ;
-- Outbox bền vững: chỉ đánh dấu đã gửi khi broker xác nhận và message được định tuyến.
CREATE TABLE notification_outbox (
    event_id UUID PRIMARY KEY,
    payload TEXT NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ
);
CREATE INDEX idx_notification_outbox_due ON notification_outbox(next_attempt_at) WHERE published_at IS NULL;
