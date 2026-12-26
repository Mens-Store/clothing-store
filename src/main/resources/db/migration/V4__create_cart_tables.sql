-- Customer carts and cart items.

CREATE TABLE carts
(
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT    NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    version    BIGINT    NOT NULL DEFAULT 0,
    CONSTRAINT uk_carts_user UNIQUE (user_id)
);

CREATE TABLE cart_items
(
    id         BIGSERIAL PRIMARY KEY,
    cart_id    BIGINT    NOT NULL REFERENCES carts (id) ON DELETE CASCADE,
    variant_id BIGINT    NOT NULL REFERENCES product_variants (id),
    quantity   INTEGER   NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_cart_items_cart_variant UNIQUE (cart_id, variant_id)
);
