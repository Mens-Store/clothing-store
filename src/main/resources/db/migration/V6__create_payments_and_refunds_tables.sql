-- Payments and refunds.

CREATE TABLE payments
(
    id                  BIGSERIAL PRIMARY KEY,
    order_id            BIGINT         NOT NULL REFERENCES orders (id),
    provider            VARCHAR(30)    NOT NULL,
    external_payment_id VARCHAR(150),
    amount              NUMERIC(12, 2) NOT NULL,
    currency            VARCHAR(3)     NOT NULL,
    status              VARCHAR(30)    NOT NULL DEFAULT 'PENDING',
    payment_url         VARCHAR(500),
    idempotency_key     VARCHAR(100)   NOT NULL,
    refunded_amount     NUMERIC(12, 2) NOT NULL DEFAULT 0,
    created_at          TIMESTAMP      NOT NULL,
    updated_at          TIMESTAMP      NOT NULL,
    paid_at             TIMESTAMP,
    refunded_at         TIMESTAMP,
    version             BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT uk_payments_external_id UNIQUE (external_payment_id),
    CONSTRAINT uk_payments_idempotency_key UNIQUE (idempotency_key)
);

CREATE INDEX idx_payments_order_id ON payments (order_id);
CREATE INDEX idx_payments_status ON payments (status);

CREATE TABLE refunds
(
    id                 BIGSERIAL PRIMARY KEY,
    payment_id         BIGINT         NOT NULL REFERENCES payments (id),
    amount             NUMERIC(12, 2) NOT NULL,
    currency           VARCHAR(3)     NOT NULL,
    status             VARCHAR(30)    NOT NULL DEFAULT 'PENDING',
    external_refund_id VARCHAR(150),
    idempotency_key    VARCHAR(100)   NOT NULL,
    created_at         TIMESTAMP      NOT NULL,
    updated_at         TIMESTAMP      NOT NULL,
    version            BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT uk_refunds_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT uk_refunds_external_id UNIQUE (external_refund_id)
);

CREATE INDEX idx_refunds_payment_id ON refunds (payment_id);
