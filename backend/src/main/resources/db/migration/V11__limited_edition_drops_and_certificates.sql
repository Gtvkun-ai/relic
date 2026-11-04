-- V11 - Limited Edition Drops & Provenance Certificates
CREATE TABLE drops (
    id UUID PRIMARY KEY,
    slug VARCHAR(140) NOT NULL UNIQUE,
    name VARCHAR(220) NOT NULL,
    description TEXT,
    product_id UUID NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    edition_size INTEGER NOT NULL,
    per_account_limit INTEGER NOT NULL DEFAULT 1,
    opens_at TIMESTAMPTZ NOT NULL,
    closes_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(40) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_drops_status_schedule ON drops (status, opens_at, closes_at);

CREATE TABLE certificates (
    id UUID PRIMARY KEY,
    token VARCHAR(64) NOT NULL UNIQUE,
    order_id UUID,
    product_id UUID NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    owner_id UUID,
    serial_number VARCHAR(50) NOT NULL,
    issued_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_certificates_owner ON certificates (owner_id);
CREATE INDEX idx_certificates_product ON certificates (product_id);
