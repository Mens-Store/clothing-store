-- Inventory balances, reservations and movement history.

CREATE TABLE inventory_balances
(
    id                  BIGSERIAL PRIMARY KEY,
    variant_id          BIGINT         NOT NULL REFERENCES product_variants (id) ON DELETE CASCADE,
    stock_quantity      INTEGER        NOT NULL DEFAULT 0,
    reserved_quantity   INTEGER        NOT NULL DEFAULT 0,
    low_stock_threshold INTEGER        NOT NULL DEFAULT 3,
    cost_price          NUMERIC(10, 2),
    version             BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT uk_inventory_variant UNIQUE (variant_id)
);

CREATE TABLE inventory_movements
(
    id            BIGSERIAL PRIMARY KEY,
    variant_id    BIGINT         NOT NULL REFERENCES product_variants (id),
    movement_type VARCHAR(255)   NOT NULL,
    quantity      INTEGER        NOT NULL,
    reason        VARCHAR(255)   NOT NULL,
    order_id      BIGINT,
    sale_price    NUMERIC(10, 2),
    cost_price    NUMERIC(10, 2),
    created_at    TIMESTAMP      NOT NULL
);

CREATE TABLE inventory_reservations
(
    id         BIGSERIAL PRIMARY KEY,
    variant_id BIGINT       NOT NULL REFERENCES product_variants (id),
    order_id   BIGINT       NOT NULL,
    quantity   INTEGER      NOT NULL,
    status     VARCHAR(255) NOT NULL,
    expires_at TIMESTAMP    NOT NULL,
    created_at TIMESTAMP    NOT NULL
);
