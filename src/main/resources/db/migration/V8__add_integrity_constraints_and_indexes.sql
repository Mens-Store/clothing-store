-- Integrity constraints and missing FK indexes for inventory, orders,
-- payments and catalog. Constraints are added NOT VALID so installations with
-- legacy rows do not fail the migration; PostgreSQL still enforces them for
-- every new or updated row.

ALTER TABLE inventory_balances
    ADD CONSTRAINT chk_inventory_balances_stock_non_negative
        CHECK (stock_quantity >= 0) NOT VALID,
    ADD CONSTRAINT chk_inventory_balances_reserved_non_negative
        CHECK (reserved_quantity >= 0) NOT VALID,
    ADD CONSTRAINT chk_inventory_balances_reserved_within_stock
        CHECK (reserved_quantity <= stock_quantity) NOT VALID,
    ADD CONSTRAINT chk_inventory_balances_low_stock_threshold_non_negative
        CHECK (low_stock_threshold >= 0) NOT VALID,
    ADD CONSTRAINT chk_inventory_balances_cost_price_non_negative
        CHECK (cost_price IS NULL OR cost_price >= 0) NOT VALID;

ALTER TABLE inventory_movements
    ADD CONSTRAINT chk_inventory_movements_quantity_positive
        CHECK (quantity > 0) NOT VALID,
    ADD CONSTRAINT chk_inventory_movements_sale_price_non_negative
        CHECK (sale_price IS NULL OR sale_price >= 0) NOT VALID,
    ADD CONSTRAINT chk_inventory_movements_cost_price_non_negative
        CHECK (cost_price IS NULL OR cost_price >= 0) NOT VALID,
    ADD CONSTRAINT fk_inventory_movements_order
        FOREIGN KEY (order_id) REFERENCES orders (id) NOT VALID;

ALTER TABLE inventory_reservations
    ADD CONSTRAINT chk_inventory_reservations_quantity_positive
        CHECK (quantity > 0) NOT VALID,
    ADD CONSTRAINT chk_inventory_reservations_status
        CHECK (status IN ('ACTIVE', 'CONSUMED', 'RELEASED', 'EXPIRED')) NOT VALID,
    ADD CONSTRAINT fk_inventory_reservations_order
        FOREIGN KEY (order_id) REFERENCES orders (id) NOT VALID;

ALTER TABLE cart_items
    ADD CONSTRAINT chk_cart_items_quantity_positive
        CHECK (quantity > 0) NOT VALID;

ALTER TABLE orders
    ADD CONSTRAINT chk_orders_items_total_non_negative
        CHECK (items_total >= 0) NOT VALID,
    ADD CONSTRAINT chk_orders_delivery_cost_non_negative
        CHECK (delivery_cost >= 0) NOT VALID,
    ADD CONSTRAINT chk_orders_discount_non_negative
        CHECK (discount >= 0) NOT VALID,
    ADD CONSTRAINT chk_orders_total_amount_non_negative
        CHECK (total_amount >= 0) NOT VALID,
    ADD CONSTRAINT chk_orders_status
        CHECK (status IN (
            'PENDING_PAYMENT', 'PAID', 'PROCESSING', 'SHIPPED',
            'DELIVERED', 'CANCELLED', 'REFUNDED'
        )) NOT VALID;

ALTER TABLE order_items
    ADD CONSTRAINT chk_order_items_unit_price_non_negative
        CHECK (unit_price >= 0) NOT VALID,
    ADD CONSTRAINT chk_order_items_quantity_positive
        CHECK (quantity > 0) NOT VALID,
    ADD CONSTRAINT chk_order_items_subtotal_non_negative
        CHECK (subtotal >= 0) NOT VALID;

ALTER TABLE payments
    ADD CONSTRAINT chk_payments_amount_positive
        CHECK (amount > 0) NOT VALID,
    ADD CONSTRAINT chk_payments_refunded_amount_non_negative
        CHECK (refunded_amount >= 0) NOT VALID,
    ADD CONSTRAINT chk_payments_refunded_within_amount
        CHECK (refunded_amount <= amount) NOT VALID,
    ADD CONSTRAINT chk_payments_status
        CHECK (status IN (
            'PENDING', 'SUCCEEDED', 'FAILED', 'CANCELLED',
            'PARTIALLY_REFUNDED', 'REFUNDED'
        )) NOT VALID;

ALTER TABLE refunds
    ADD CONSTRAINT chk_refunds_amount_positive
        CHECK (amount > 0) NOT VALID,
    ADD CONSTRAINT chk_refunds_status
        CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED')) NOT VALID;

ALTER TABLE return_items
    ADD CONSTRAINT chk_return_items_quantity_positive
        CHECK (quantity > 0) NOT VALID;

CREATE INDEX idx_inventory_movements_variant_id
    ON inventory_movements (variant_id);
CREATE INDEX idx_inventory_movements_order_id
    ON inventory_movements (order_id);
CREATE INDEX idx_inventory_reservations_variant_id
    ON inventory_reservations (variant_id);
CREATE INDEX idx_inventory_reservations_order_id
    ON inventory_reservations (order_id);
CREATE INDEX idx_inventory_reservations_status_expires_at
    ON inventory_reservations (status, expires_at);
CREATE INDEX idx_order_items_variant_id
    ON order_items (variant_id);
CREATE INDEX idx_product_colors_color_id
    ON product_colors (color_id);
CREATE INDEX idx_products_category_id
    ON products (category_id);
CREATE INDEX idx_product_variants_size_id
    ON product_variants (size_id);
CREATE INDEX idx_product_images_product_id
    ON product_images (product_id);
CREATE INDEX idx_product_images_product_color_id
    ON product_images (product_color_id);
CREATE INDEX idx_product_attribute_values_product_id
    ON product_attribute_values (product_id);
CREATE INDEX idx_product_attribute_values_attribute_id
    ON product_attribute_values (attribute_id);
CREATE INDEX idx_cart_items_variant_id
    ON cart_items (variant_id);
CREATE INDEX idx_refunds_status
    ON refunds (status);
CREATE INDEX idx_return_requests_order_id
    ON return_requests (order_id);
CREATE INDEX idx_return_requests_user_id
    ON return_requests (user_id);
CREATE INDEX idx_return_items_order_item_id
    ON return_items (order_item_id);
