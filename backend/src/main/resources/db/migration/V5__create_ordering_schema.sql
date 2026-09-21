-- RELIC V5 - Ordering.
-- owner_id/source_cart_id/product_id là opaque UUID theo module boundary; Ordering không join trực tiếp bảng module khác.
CREATE TABLE orders (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL,
    source_cart_id UUID NOT NULL UNIQUE,
    status VARCHAR(32) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    subtotal NUMERIC(19, 2) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    confirmed_at TIMESTAMPTZ,
    cancelled_at TIMESTAMPTZ,

    CONSTRAINT ck_orders_status CHECK (status IN ('PENDING_CONFIRMATION', 'CONFIRMED', 'CANCELLED')),
    CONSTRAINT ck_orders_subtotal_non_negative CHECK (subtotal >= 0),
    CONSTRAINT ck_orders_currency CHECK (char_length(currency) = 3),
    CONSTRAINT ck_orders_version_non_negative CHECK (version >= 0),
    CONSTRAINT ck_orders_terminal_timestamp CHECK (
        (status = 'PENDING_CONFIRMATION' AND confirmed_at IS NULL AND cancelled_at IS NULL)
        OR (status = 'CONFIRMED' AND confirmed_at IS NOT NULL AND cancelled_at IS NULL)
        OR (status = 'CANCELLED' AND confirmed_at IS NULL AND cancelled_at IS NOT NULL)
    )
);

CREATE INDEX idx_orders_owner_created_at ON orders(owner_id, created_at DESC);
CREATE INDEX idx_orders_status ON orders(status);

CREATE TABLE order_items (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    product_id UUID NOT NULL,
    product_slug VARCHAR(140) NOT NULL,
    product_name VARCHAR(220) NOT NULL,
    unit_price NUMERIC(19, 2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    quantity INTEGER NOT NULL,

    CONSTRAINT uq_order_items_order_product UNIQUE (order_id, product_id),
    CONSTRAINT ck_order_items_price_non_negative CHECK (unit_price >= 0),
    CONSTRAINT ck_order_items_quantity CHECK (quantity BETWEEN 1 AND 99),
    CONSTRAINT ck_order_items_currency CHECK (char_length(currency) = 3)
);

CREATE INDEX idx_order_items_order_id ON order_items(order_id);
CREATE INDEX idx_order_items_product_id ON order_items(product_id);
