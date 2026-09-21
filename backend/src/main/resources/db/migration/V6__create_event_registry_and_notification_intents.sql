-- =================================================================================================
-- RELIC V6 - Domain Events + Spring Modulith Event Publication Registry
-- =================================================================================================
--
-- MỤC TIÊU CỦA MIGRATION NÀY
-- --------------------------
-- V5 đã có transaction cốt lõi của commerce: Cart -> Inventory -> Order.
-- V6 bắt đầu tách các side-effect thứ cấp (ví dụ Notification) khỏi transaction đó bằng domain event.
--
-- Có hai bảng ở đây vì chúng phục vụ HAI mục đích hoàn toàn khác nhau:
--
--   1) event_publication
--      - hạ tầng của Spring Modulith;
--      - theo dõi việc một event đã/đang/chưa được listener xử lý;
--      - được ghi trong CÙNG transaction đã publish event;
--      - giúp event không bị "mất" giữa lúc transaction commit và listener bất đồng bộ chạy.
--
--   2) notification_intents
--      - dữ liệu thuộc module Notification của RELIC;
--      - là side-effect/projection nghiệp vụ do Notification tạo ra sau khi nhận event;
--      - KHÔNG phải event store và KHÔNG thay thế event_publication.
--
-- Tại sao Flyway tạo event_publication thay vì để Spring Modulith auto-init?
-- - RELIC đã chọn Flyway làm schema owner từ V1.
-- - Một hệ thống production nên biết chính xác migration nào tạo bảng nào.
-- - Tránh trường hợp local/test tự tạo được nhưng môi trường deploy thiếu schema hoặc schema lệch version.
-- =================================================================================================

-- Schema này bám theo PostgreSQL "current schema" của Spring Modulith 2.1.x.
-- Không tự đổi tên cột vì JdbcEventPublicationRepository truy cập đúng contract này.
CREATE TABLE event_publication (
    id UUID NOT NULL,
    listener_id TEXT NOT NULL,
    event_type TEXT NOT NULL,
    serialized_event TEXT NOT NULL,
    publication_date TIMESTAMPTZ NOT NULL,
    completion_date TIMESTAMPTZ,
    status TEXT,
    completion_attempts INTEGER,
    last_resubmission_date TIMESTAMPTZ,
    PRIMARY KEY (id)
);

-- Spring Modulith dùng serialized event để tìm publication tương ứng khi listener hoàn tất.
-- HASH index phù hợp lookup equality trên payload dài và đúng với schema PostgreSQL chính thức.
CREATE INDEX event_publication_serialized_event_hash_idx
    ON event_publication USING hash(serialized_event);

-- Hữu ích cho housekeeping: tìm publication đã hoàn tất đủ lâu để purge/archive.
CREATE INDEX event_publication_by_completion_date_idx
    ON event_publication(completion_date);

-- Hữu ích khi vận hành/debug V6: lọc nhanh publication theo lifecycle state.
-- Đây là index bổ sung của RELIC, không làm thay đổi contract Spring Modulith.
CREATE INDEX event_publication_by_status_idx
    ON event_publication(status);

-- -------------------------------------------------------------------------------------------------
-- Notification Intent
-- -------------------------------------------------------------------------------------------------
-- V6 CHƯA gửi email thật và CHƯA có RabbitMQ.
-- Listener chỉ biến business event thành một "ý định gửi thông báo" bền trong DB.
-- V7 có thể lấy chính domain event này để externalize sang RabbitMQ mà Ordering không phải đổi contract.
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
