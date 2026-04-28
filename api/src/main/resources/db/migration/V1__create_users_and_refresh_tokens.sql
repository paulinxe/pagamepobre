-- V1: users and refresh_tokens
--
-- refresh_tokens design:
--   family_id groups all tokens produced by one original login so the whole
--   chain can be revoked when reuse/theft is detected (RFC 6819 §5.2.2).
--   token_hash stores SHA-256 (or BLAKE2b) of the opaque bearer value, never
--   the raw token. revoked_at is set when the token is consumed on rotation or
--   when a theft signal triggers family revocation; NULL means the row is still
--   eligible (subject to expires_at).

CREATE TABLE users (
    id            UUID        NOT NULL DEFAULT gen_random_uuid(),
    password_hash TEXT        NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT pk_users PRIMARY KEY (id)
);

CREATE TABLE refresh_tokens (
    id         UUID        NOT NULL DEFAULT gen_random_uuid(),
    user_id    UUID        NOT NULL,
    family_id  UUID        NOT NULL,
    token_hash TEXT        NOT NULL,
    issued_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    CONSTRAINT pk_refresh_tokens            PRIMARY KEY (id),
    CONSTRAINT fk_refresh_tokens_user       FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT uq_refresh_tokens_token_hash UNIQUE      (token_hash)
);

-- fast lookup of all tokens for a user (session list, revocation)
CREATE INDEX idx_refresh_tokens_user_id   ON refresh_tokens (user_id);
-- fast family revocation on theft detection
CREATE INDEX idx_refresh_tokens_family_id ON refresh_tokens (family_id);
