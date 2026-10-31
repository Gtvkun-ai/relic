-- Online payments: one VNPay attempt per order (single-attempt policy).
ALTER TABLE orders ADD COLUMN online_payment_started BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE vnpay_payments (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL UNIQUE REFERENCES orders(id),
    owner_id UUID NOT NULL,
    txn_ref VARCHAR(64) NOT NULL UNIQUE,
    amount_vnd BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL,
    provider_transaction_no VARCHAR(80),
    response_code VARCHAR(8),
    created_at TIMESTAMPTZ NOT NULL,
    settled_at TIMESTAMPTZ,
    CONSTRAINT ck_vnpay_amount_positive CHECK (amount_vnd > 0),
    CONSTRAINT ck_vnpay_payment_status CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED'))
);
CREATE INDEX idx_vnpay_payments_owner ON vnpay_payments(owner_id, created_at DESC);
