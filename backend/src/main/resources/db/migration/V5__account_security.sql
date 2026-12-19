-- Preserve the IDs referenced by existing user_roles.
UPDATE roles SET name = 'USER' WHERE name = 'READER';

ALTER TABLE users
    ADD COLUMN email_verified_at timestamptz,
    ADD COLUMN google_subject varchar(255) UNIQUE,
    ADD COLUMN session_epoch bigint NOT NULL DEFAULT 0;

-- Only digests are stored. Registration has no account until the address is verified.
CREATE TABLE account_tokens (
    digest bytea PRIMARY KEY CHECK (octet_length(digest) = 32),
    purpose varchar(12) NOT NULL CHECK (purpose IN ('REGISTER','RESET','DELETE')),
    email varchar(320) NOT NULL,
    user_id uuid REFERENCES users ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    expires_at timestamptz NOT NULL CHECK (expires_at > created_at),
    CHECK ((purpose = 'REGISTER') = (user_id IS NULL)),
    UNIQUE (email, purpose)
);
CREATE INDEX account_tokens_owner ON account_tokens (user_id);
CREATE INDEX account_tokens_expiry ON account_tokens (expires_at);
