-- Return requests and returned order items.

CREATE TABLE return_requests
(
    id         BIGSERIAL PRIMARY KEY,
    order_id   BIGINT       NOT NULL REFERENCES orders (id),
    user_id    BIGINT       NOT NULL REFERENCES users (id),
    status     VARCHAR(255) NOT NULL,
    reason     VARCHAR(255) NOT NULL,
    created_at TIMESTAMP    NOT NULL,
    updated_at TIMESTAMP    NOT NULL
);

CREATE TABLE return_items
(
    id                BIGSERIAL PRIMARY KEY,
    return_request_id BIGINT  NOT NULL REFERENCES return_requests (id) ON DELETE CASCADE,
    order_item_id     BIGINT  NOT NULL REFERENCES order_items (id),
    quantity          INTEGER NOT NULL
);
