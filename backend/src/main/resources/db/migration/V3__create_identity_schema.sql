-- V3 - Identity + Authentication + RBAC
-- Email được normalize lowercase ở application và DB constraint khóa invariant này lại.
CREATE TABLE user_accounts (
    id UUID PRIMARY KEY,
    email VARCHAR(320) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    status VARCHAR(24) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT uq_user_accounts_email UNIQUE (email),
    CONSTRAINT ck_user_accounts_email_lowercase CHECK (email = lower(email)),
    CONSTRAINT ck_user_accounts_status CHECK (status IN ('ACTIVE', 'DISABLED'))
);

CREATE TABLE user_account_roles (
    user_id UUID NOT NULL REFERENCES user_accounts(id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL,

    PRIMARY KEY (user_id, role),
    CONSTRAINT ck_user_account_roles_role CHECK (role IN ('CUSTOMER', 'MERCHANT', 'ADMIN'))
);

CREATE INDEX idx_user_accounts_created_at ON user_accounts(created_at DESC);
