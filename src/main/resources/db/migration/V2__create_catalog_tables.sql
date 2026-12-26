-- Catalog: categories, colors, sizes, products, product colors, variants, images and attributes.

CREATE TABLE categories
(
    id        BIGSERIAL PRIMARY KEY,
    name      VARCHAR(255) NOT NULL,
    slug      VARCHAR(255) NOT NULL,
    parent_id BIGINT REFERENCES categories (id) ON DELETE SET NULL,
    is_active BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT uk_categories_name UNIQUE (name),
    CONSTRAINT uk_categories_slug UNIQUE (slug)
);

CREATE TABLE colors
(
    id       BIGSERIAL PRIMARY KEY,
    name     VARCHAR(255) NOT NULL,
    code     VARCHAR(255) NOT NULL,
    hex_code VARCHAR(7),
    CONSTRAINT uk_colors_name UNIQUE (name),
    CONSTRAINT uk_colors_code UNIQUE (code)
);

CREATE TABLE sizes
(
    id         BIGSERIAL PRIMARY KEY,
    name       VARCHAR(255) NOT NULL,
    sort_order INTEGER,
    CONSTRAINT uk_sizes_name UNIQUE (name)
);

CREATE TABLE products
(
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(150)   NOT NULL,
    description TEXT,
    category_id BIGINT         NOT NULL REFERENCES categories (id),
    base_price  NUMERIC(12, 2) NOT NULL,
    is_active   BOOLEAN        NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP      NOT NULL,
    updated_at  TIMESTAMP      NOT NULL
);

CREATE TABLE product_colors
(
    id         BIGSERIAL PRIMARY KEY,
    product_id BIGINT    NOT NULL REFERENCES products (id) ON DELETE CASCADE,
    color_id   BIGINT    NOT NULL REFERENCES colors (id),
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_product_color UNIQUE (product_id, color_id)
);

CREATE TABLE product_variants
(
    id               BIGSERIAL PRIMARY KEY,
    sku              VARCHAR(50)    NOT NULL,
    product_color_id BIGINT         NOT NULL REFERENCES product_colors (id) ON DELETE CASCADE,
    size_id          BIGINT         NOT NULL REFERENCES sizes (id),
    price            NUMERIC(12, 2) NOT NULL,
    is_active        BOOLEAN        NOT NULL DEFAULT TRUE,
    is_default       BOOLEAN        NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_variant_sku UNIQUE (sku),
    CONSTRAINT uk_product_color_size UNIQUE (product_color_id, size_id)
);

CREATE TABLE product_images
(
    id               BIGSERIAL PRIMARY KEY,
    product_id       BIGINT       NOT NULL REFERENCES products (id) ON DELETE CASCADE,
    product_color_id BIGINT REFERENCES product_colors (id) ON DELETE SET NULL,
    storage_key      VARCHAR(255) NOT NULL,
    sort_order       INTEGER      NOT NULL,
    is_primary       BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE product_attributes
(
    id        BIGSERIAL PRIMARY KEY,
    name      VARCHAR(255) NOT NULL,
    code      VARCHAR(255) NOT NULL,
    data_type VARCHAR(255) NOT NULL,
    CONSTRAINT uk_product_attributes_name UNIQUE (name),
    CONSTRAINT uk_product_attributes_code UNIQUE (code)
);

CREATE TABLE product_attribute_values
(
    id           BIGSERIAL PRIMARY KEY,
    product_id   BIGINT       NOT NULL REFERENCES products (id) ON DELETE CASCADE,
    attribute_id BIGINT       NOT NULL REFERENCES product_attributes (id),
    value        VARCHAR(255) NOT NULL
);
