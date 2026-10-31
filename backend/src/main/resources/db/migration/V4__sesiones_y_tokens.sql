-- =====================================================================
-- V4: sesiones (tokens de renovacion) y tokens de un solo uso (Diseno 04).
-- Nunca se guardan los tokens: solo su hash SHA-256 en hexadecimal.
-- =====================================================================

CREATE TABLE user_sessions (
    id                  uuid          PRIMARY KEY DEFAULT uuidv7(),
    user_id             uuid          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    refresh_token_hash  char(64)      NOT NULL,
    family_id           uuid          NOT NULL,
    device_name         varchar(100),
    user_agent          varchar(300),
    created_at          timestamptz   NOT NULL DEFAULT now(),
    last_used_at        timestamptz   NOT NULL DEFAULT now(),
    expires_at          timestamptz   NOT NULL,
    revoked_at          timestamptz,
    revoked_reason      varchar(30),
    CONSTRAINT us_refresh_token_hash_uq UNIQUE (refresh_token_hash),
    CONSTRAINT us_hash_is_hex CHECK (refresh_token_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT us_revoked_reason_valid CHECK (revoked_reason IS NULL OR revoked_reason IN
        ('LOGOUT', 'LOGOUT_ALL', 'PASSWORD_CHANGED', 'TOKEN_REUSE', 'ACCOUNT_DISABLED', 'ROTATED')),
    CONSTRAINT us_revocation_consistent CHECK ((revoked_at IS NULL) = (revoked_reason IS NULL)),
    CONSTRAINT us_expires_after_creation CHECK (expires_at > created_at)
);

CREATE INDEX us_user_active_idx ON user_sessions (user_id) WHERE revoked_at IS NULL;
CREATE INDEX us_family_idx ON user_sessions (family_id);

CREATE TABLE one_time_tokens (
    id          uuid          PRIMARY KEY DEFAULT uuidv7(),
    user_id     uuid          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    purpose     varchar(30)   NOT NULL,
    token_hash  char(64)      NOT NULL,
    expires_at  timestamptz   NOT NULL,
    used_at     timestamptz,
    created_at  timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT ott_purpose_valid CHECK (purpose IN ('EMAIL_VERIFICATION', 'PASSWORD_RESET')),
    CONSTRAINT ott_token_hash_uq UNIQUE (token_hash),
    CONSTRAINT ott_hash_is_hex CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ott_expires_after_creation CHECK (expires_at > created_at)
);

CREATE INDEX ott_user_purpose_idx ON one_time_tokens (user_id, purpose);
