-- Google Sign-In: a federated-only account has no local password.
ALTER TABLE user_accounts ALTER COLUMN password_hash DROP NOT NULL;

-- Link by Google's immutable sub, NEVER by an unverified or mutable email.
CREATE TABLE google_identities (
    google_subject VARCHAR(255) PRIMARY KEY,
    user_id UUID NOT NULL UNIQUE REFERENCES user_accounts(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL
);
