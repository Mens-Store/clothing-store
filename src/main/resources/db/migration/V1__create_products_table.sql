CREATE TABLE products (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    description TEXT,
    base_price BIGDECIMAL NOT NULL,
    is_active BOLLEAN NOT NULL,

)