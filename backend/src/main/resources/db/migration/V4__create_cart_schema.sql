-- V4 - Cart + ownership.
-- owner_id là UUID opaque từ Identity. Cart không đọc trực tiếp bảng user_accounts.
CREATE TABLE carts (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL,
    status VARCHAR(24) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT ck_carts_status CHECK (status IN ('ACTIVE', 'CHECKED_OUT'))
);

-- Mỗi account chỉ có tối đa một cart ACTIVE; lịch sử CHECKED_OUT vẫn có thể tồn tại nhiều bản.
CREATE UNIQUE INDEX uq_carts_one_active_per_owner
    ON carts(owner_id)
    WHERE status = 'ACTIVE';

CREATE INDEX idx_carts_owner_status ON carts(owner_id, status);

CREATE TABLE cart_items (
    id UUID PRIMARY KEY,
    cart_id UUID NOT NULL REFERENCES carts(id) ON DELETE CASCADE,
    product_id UUID NOT NULL,
    product_slug VARCHAR(140) NOT NULL,
    product_name VARCHAR(220) NOT NULL,
    unit_price NUMERIC(19, 2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    quantity INTEGER NOT NULL,

    CONSTRAINT uq_cart_items_cart_product UNIQUE (cart_id, product_id),
    CONSTRAINT ck_cart_items_price_non_negative CHECK (unit_price >= 0),
    CONSTRAINT ck_cart_items_quantity CHECK (quantity BETWEEN 1 AND 99),
    CONSTRAINT ck_cart_items_currency CHECK (char_length(currency) = 3)
);

CREATE INDEX idx_cart_items_cart_id ON cart_items(cart_id);
