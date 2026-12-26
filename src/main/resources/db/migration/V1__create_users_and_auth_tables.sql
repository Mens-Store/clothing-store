-- Users, auth tokens, profiles, addresses and delivery point reference data.

CREATE TABLE users
(
    id           BIGSERIAL PRIMARY KEY,
    email        VARCHAR(254) NOT NULL,
    password     VARCHAR(255) NOT NULL,
    phone_number VARCHAR(20),
    role         VARCHAR(30)  NOT NULL DEFAULT 'CUSTOMER',
    enabled      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMP    NOT NULL,
    updated_at   TIMESTAMP    NOT NULL,
    CONSTRAINT uk_users_email UNIQUE (email)
);

CREATE TABLE user_profiles
(
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    first_name  VARCHAR(100),
    last_name   VARCHAR(100),
    patronymic  VARCHAR(100),
    birth_date  DATE,
    gender      VARCHAR(20),
    CONSTRAINT uk_user_profiles_user UNIQUE (user_id)
);

CREATE TABLE user_addresses
(
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    title           VARCHAR(50)  NOT NULL,
    country         VARCHAR(100) NOT NULL,
    region          VARCHAR(100),
    city            VARCHAR(100) NOT NULL,
    street          VARCHAR(150),
    house           VARCHAR(30),
    apartment       VARCHAR(30),
    postal_code     VARCHAR(20),
    default_address BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMP    NOT NULL
);

CREATE TABLE refresh_tokens
(
    id             BIGSERIAL PRIMARY KEY,
    family_id      UUID        NOT NULL,
    user_id        BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash     VARCHAR(64) NOT NULL,
    issued_at      TIMESTAMP   NOT NULL,
    expires_at     TIMESTAMP   NOT NULL,
    revoked_at     TIMESTAMP,
    replaced_by_id BIGINT      REFERENCES refresh_tokens (id) ON DELETE SET NULL,
    CONSTRAINT uk_refresh_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT uk_refresh_tokens_replaced_by UNIQUE (replaced_by_id)
);

CREATE INDEX idx_refresh_tokens_family_id ON refresh_tokens (family_id);
CREATE INDEX idx_refresh_tokens_user_id ON refresh_tokens (user_id);

-- DeliveryPoint has no explicit @Table name, so Hibernate maps it to delivery_point.
CREATE TABLE delivery_point
(
    id          BIGSERIAL PRIMARY KEY,
    provider    VARCHAR(255),
    external_id VARCHAR(255),
    name        VARCHAR(255),
    address     VARCHAR(255),
    city        VARCHAR(255),
    postal_code VARCHAR(255)
);
