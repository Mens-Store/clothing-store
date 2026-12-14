-- Refresh token storage.
-- Flyway is not enabled yet (dependencies are commented out in pom.xml), so this file is the
-- versioned source of truth for production; dev keeps using ddl-auto: update locally.
CREATE TABLE refresh_tokens
(
    id             BIGSERIAL PRIMARY KEY,
    family_id      UUID        NOT NULL,
    user_id        BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash     VARCHAR(64) NOT NULL,
    issued_at      TIMESTAMP   NOT NULL,
    expires_at     TIMESTAMP   NOT NULL,
    revoked_at     TIMESTAMP,
    replaced_by_id BIGINT      UNIQUE REFERENCES refresh_tokens (id)
);

CREATE UNIQUE INDEX uk_refresh_tokens_token_hash ON refresh_tokens (token_hash);
CREATE INDEX idx_refresh_tokens_family_id ON refresh_tokens (family_id);
CREATE INDEX idx_refresh_tokens_user_id ON refresh_tokens (user_id);
