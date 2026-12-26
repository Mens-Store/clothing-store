-- Orders, order item snapshots and delivery.

CREATE TABLE orders
(
    id                 BIGSERIAL PRIMARY KEY,
    order_number       VARCHAR(50)    NOT NULL,
    user_id            BIGINT         NOT NULL REFERENCES users (id),
    status             VARCHAR(30)    NOT NULL DEFAULT 'PENDING_PAYMENT',
    items_total        NUMERIC(12, 2) NOT NULL DEFAULT 0,
    delivery_cost      NUMERIC(12, 2) NOT NULL DEFAULT 0,
    discount           NUMERIC(12, 2) NOT NULL DEFAULT 0,
    total_amount       NUMERIC(12, 2) NOT NULL DEFAULT 0,
    payment_expires_at TIMESTAMP      NOT NULL,
    checkout_key       VARCHAR(100),
    created_at         TIMESTAMP      NOT NULL,
    updated_at         TIMESTAMP      NOT NULL,
    version            BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT uk_orders_order_number UNIQUE (order_number),
    CONSTRAINT uk_orders_user_checkout_key UNIQUE (user_id, checkout_key)
);

CREATE INDEX idx_orders_user_id ON orders (user_id);
CREATE INDEX idx_orders_status_payment_expires_at
    ON orders (status, payment_expires_at);

CREATE TABLE order_items
(
    id           BIGSERIAL PRIMARY KEY,
    order_id     BIGINT         NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    variant_id   BIGINT         NOT NULL REFERENCES product_variants (id),
    product_name VARCHAR(150)   NOT NULL,
    sku          VARCHAR(50)    NOT NULL,
    color_name   VARCHAR(100)   NOT NULL,
    size_name    VARCHAR(50)    NOT NULL,
    unit_price   NUMERIC(12, 2) NOT NULL,
    quantity     INTEGER        NOT NULL,
    subtotal     NUMERIC(12, 2) NOT NULL
);

CREATE INDEX idx_order_items_order_id ON order_items (order_id);

CREATE TABLE deliveries
(
    id                   BIGSERIAL PRIMARY KEY,
    order_id             BIGINT         NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    provider             VARCHAR(30)    NOT NULL,
    method               VARCHAR(30)    NOT NULL,
    recipient_name       VARCHAR(150)   NOT NULL,
    recipient_phone      VARCHAR(20)    NOT NULL,
    country              VARCHAR(100)   NOT NULL,
    region               VARCHAR(100),
    city                 VARCHAR(100)   NOT NULL,
    postal_code          VARCHAR(20),
    street               VARCHAR(150),
    house                VARCHAR(30),
    apartment            VARCHAR(30),
    pickup_point_code    VARCHAR(100),
    pickup_point_name    VARCHAR(150),
    pickup_point_address VARCHAR(300),
    latitude             NUMERIC(10, 7),
    longitude            NUMERIC(10, 7),
    external_shipment_id VARCHAR(150),
    tracking_number      VARCHAR(150),
    delivery_cost        NUMERIC(12, 2) NOT NULL,
    status               VARCHAR(30)    NOT NULL DEFAULT 'CREATED',
    created_at           TIMESTAMP      NOT NULL,
    updated_at           TIMESTAMP      NOT NULL,
    version              BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT uk_deliveries_order UNIQUE (order_id)
);

CREATE INDEX idx_deliveries_tracking_number ON deliveries (tracking_number);
