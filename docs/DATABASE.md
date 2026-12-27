# Database — Mens Clothing Store backend

> Схема данных PostgreSQL, выведенная из JPA-сущностей и миграций.
> ER-диаграмма, таблицы, ограничения, индексы, блокировки и пробелы целостности.

## 1. Обзор

- СУБД: **PostgreSQL**.
- ORM: Spring Data JPA / Hibernate.
- Во всех профилях (`dev`, `prod`, `test`): `spring.jpa.hibernate.ddl-auto: validate` —
  Hibernate только **проверяет** соответствие схемы сущностям и не меняет её.
- Flyway подключён (`spring-boot-starter-flyway`, `flyway-database-postgresql`).
  Общие настройки в `application.yml`: `spring.flyway.enabled: true`,
  `locations: classpath:db/migration`. Миграции выполняются до инициализации
  Hibernate, схема создаётся только SQL-миграциями.

### Файлы миграций

| Файл | Таблицы |
|---|---|
| `V1__create_users_and_auth_tables.sql` | `users`, `user_profiles`, `user_addresses`, `refresh_tokens`, `delivery_point` |
| `V2__create_catalog_tables.sql` | `categories`, `colors`, `sizes`, `products`, `product_colors`, `product_variants`, `product_images`, `product_attributes`, `product_attribute_values` |
| `V3__create_inventory_tables.sql` | `inventory_balances`, `inventory_movements`, `inventory_reservations` |
| `V4__create_cart_tables.sql` | `carts`, `cart_items` |
| `V5__create_orders_and_delivery_tables.sql` | `orders`, `order_items`, `deliveries` |
| `V6__create_payments_and_refunds_tables.sql` | `payments`, `refunds` |
| `V7__create_return_tables.sql` | `return_requests`, `return_items` |
| `V8__add_integrity_constraints_and_indexes.sql` | CHECK/FK-ограничения и индексы для существующих таблиц (`NOT VALID` для совместимости с legacy-данными; новые строки проверяются) |

> Прежние черновые `V1`–`V3` были заменены до включения Flyway: история миграций
> нигде не применялась (Flyway-зависимости были закомментированы, в `dev`
> использовался `ddl-auto: update`). Новый набор с нуля покрывает все 26
> JPA-сущностей; применение на чистой PostgreSQL 17 и Hibernate `validate`
> проверяются `FlywayMigrationIntegrationTest`. Повторный запуск на уже
> мигрированной БД не выполняет миграций.

## 2. ER-диаграмма

```mermaid
erDiagram
    USERS ||--o| USER_PROFILES : "profile"
    USERS ||--o{ USER_ADDRESSES : "addresses"
    USERS ||--o{ REFRESH_TOKENS : "refresh tokens"
    USERS ||--o| CARTS : "cart"
    USERS ||--o{ ORDERS : "orders"
    USERS ||--o{ RETURN_REQUESTS : "return requests"

    REFRESH_TOKENS ||--o| REFRESH_TOKENS : "replaced_by"

    DELIVERY_POINT {
        bigint id PK
        varchar provider
        varchar external_id
        varchar name
        varchar address
        varchar city
        varchar postal_code
    }

    CATEGORIES ||--o{ CATEGORIES : "parent"
    CATEGORIES ||--o{ PRODUCTS : "products"
    PRODUCTS ||--o{ PRODUCT_COLORS : "colors"
    COLORS ||--o{ PRODUCT_COLORS : "product colors"
    PRODUCTS ||--o{ PRODUCT_IMAGES : "images"
    PRODUCT_COLORS ||--o{ PRODUCT_IMAGES : "images by color"
    PRODUCT_COLORS ||--o{ PRODUCT_VARIANTS : "variants"
    SIZES ||--o{ PRODUCT_VARIANTS : "variants"
    PRODUCTS ||--o{ PRODUCT_ATTRIBUTE_VALUES : "attribute values"
    PRODUCT_ATTRIBUTES ||--o{ PRODUCT_ATTRIBUTE_VALUES : "values"

    PRODUCT_VARIANTS ||--o| INVENTORY_BALANCES : "balance"
    PRODUCT_VARIANTS ||--o{ INVENTORY_MOVEMENTS : "movements"
    PRODUCT_VARIANTS ||--o{ INVENTORY_RESERVATIONS : "reservations"

    CARTS ||--o{ CART_ITEMS : "items"
    PRODUCT_VARIANTS ||--o{ CART_ITEMS : "in carts"

    ORDERS ||--o{ ORDER_ITEMS : "items"
    PRODUCT_VARIANTS ||--o{ ORDER_ITEMS : "ordered"
    ORDERS ||--o{ PAYMENTS : "payments"
    PAYMENTS ||--o{ REFUNDS : "refunds"
    ORDERS ||--o| DELIVERIES : "delivery"
    ORDERS ||--o{ RETURN_REQUESTS : "returns"
    RETURN_REQUESTS ||--o{ RETURN_ITEMS : "items"
    ORDER_ITEMS ||--o{ RETURN_ITEMS : "returned"

    USERS {
        bigint id PK
        varchar email UK
        varchar password
        varchar phone_number
        varchar role
        boolean enabled
        timestamp created_at
        timestamp updated_at
    }
    USER_PROFILES {
        bigint id PK
        bigint user_id FK,UK
        varchar first_name
        varchar last_name
        varchar patronymic
        date birth_date
        varchar gender
    }
    USER_ADDRESSES {
        bigint id PK
        bigint user_id FK
        varchar title
        varchar country
        varchar region
        varchar city
        varchar street
        varchar house
        varchar apartment
        varchar postal_code
        boolean default_address
        timestamp created_at
    }
    REFRESH_TOKENS {
        bigint id PK
        uuid family_id
        bigint user_id FK
        varchar token_hash UK
        timestamp issued_at
        timestamp expires_at
        timestamp revoked_at
        bigint replaced_by_id FK,UK
    }
    CATEGORIES {
        bigint id PK
        varchar name UK
        varchar slug UK
        bigint parent_id FK
        boolean is_active
    }
    COLORS {
        bigint id PK
        varchar name UK
        varchar code UK
        varchar hex_code
    }
    SIZES {
        bigint id PK
        varchar name UK
        int sort_order
    }
    PRODUCTS {
        bigint id PK
        varchar name
        text description
        bigint category_id FK
        numeric base_price
        boolean is_active
        timestamp created_at
        timestamp updated_at
    }
    PRODUCT_COLORS {
        bigint id PK
        bigint product_id FK
        bigint color_id FK
        timestamp created_at
    }
    PRODUCT_VARIANTS {
        bigint id PK
        varchar sku UK
        bigint product_color_id FK
        bigint size_id FK
        numeric price
        boolean is_active
        boolean is_default
    }
    PRODUCT_IMAGES {
        bigint id PK
        bigint product_id FK
        bigint product_color_id FK
        varchar storage_key
        int sort_order
        boolean is_primary
    }
    PRODUCT_ATTRIBUTES {
        bigint id PK
        varchar name UK
        varchar code UK
        varchar data_type
    }
    PRODUCT_ATTRIBUTE_VALUES {
        bigint id PK
        bigint product_id FK
        bigint attribute_id FK
        varchar value
    }
    INVENTORY_BALANCES {
        bigint id PK
        bigint variant_id FK,UK
        int stock_quantity
        int reserved_quantity
        int low_stock_threshold
        numeric cost_price
        bigint version
    }
    INVENTORY_MOVEMENTS {
        bigint id PK
        bigint variant_id FK
        varchar movement_type
        int quantity
        varchar reason
        bigint order_id
        numeric sale_price
        numeric cost_price
        timestamp created_at
    }
    INVENTORY_RESERVATIONS {
        bigint id PK
        bigint variant_id FK
        bigint order_id
        int quantity
        varchar status
        timestamp expires_at
        timestamp created_at
    }
    CARTS {
        bigint id PK
        bigint user_id FK,UK
        timestamp created_at
        timestamp updated_at
        bigint version
    }
    CART_ITEMS {
        bigint id PK
        bigint cart_id FK
        bigint variant_id FK
        int quantity
        timestamp created_at
        timestamp updated_at
    }
    ORDERS {
        bigint id PK
        varchar order_number UK
        bigint user_id FK
        varchar status
        numeric items_total
        numeric delivery_cost
        numeric discount
        numeric total_amount
        timestamp payment_expires_at
        varchar checkout_key
        timestamp created_at
        timestamp updated_at
        bigint version
    }
    ORDER_ITEMS {
        bigint id PK
        bigint order_id FK
        bigint variant_id FK
        varchar product_name
        varchar sku
        varchar color_name
        varchar size_name
        numeric unit_price
        int quantity
        numeric subtotal
    }
    PAYMENTS {
        bigint id PK
        bigint order_id FK
        varchar provider
        varchar external_payment_id UK
        numeric amount
        varchar currency
        varchar status
        varchar payment_url
        varchar idempotency_key UK
        numeric refunded_amount
        timestamp created_at
        timestamp updated_at
        timestamp paid_at
        timestamp refunded_at
        bigint version
    }
    REFUNDS {
        bigint id PK
        bigint payment_id FK
        numeric amount
        varchar currency
        varchar status
        varchar external_refund_id UK
        varchar idempotency_key UK
        timestamp created_at
        timestamp updated_at
        bigint version
    }
    DELIVERIES {
        bigint id PK
        bigint order_id FK,UK
        varchar provider
        varchar method
        varchar recipient_name
        varchar recipient_phone
        varchar country
        varchar region
        varchar city
        varchar postal_code
        varchar street
        varchar house
        varchar apartment
        varchar pickup_point_code
        varchar pickup_point_name
        varchar pickup_point_address
        numeric latitude
        numeric longitude
        varchar external_shipment_id
        varchar tracking_number
        numeric delivery_cost
        varchar status
        timestamp created_at
        timestamp updated_at
        bigint version
    }
    RETURN_REQUESTS {
        bigint id PK
        bigint order_id FK
        bigint user_id FK
        varchar status
        varchar reason
        timestamp created_at
        timestamp updated_at
    }
    RETURN_ITEMS {
        bigint id PK
        bigint return_request_id FK
        bigint order_item_id FK
        int quantity
    }
```

## 3. Таблицы по модулям

### 3.1 User / Auth

#### `users`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `email` | `VARCHAR(254)` | NOT NULL, UNIQUE (`uk_users_email`) |
| `password` | `VARCHAR(255)` | NOT NULL, BCrypt-хеш |
| `phone_number` | `VARCHAR(20)` | nullable |
| `role` | `VARCHAR(30)` | NOT NULL, enum `UserRole` (STRING) |
| `enabled` | `BOOLEAN` | NOT NULL, default `true` |
| `created_at` | `TIMESTAMP` | NOT NULL, `@PrePersist` |
| `updated_at` | `TIMESTAMP` | NOT NULL, `@PrePersist`/`@PreUpdate` |

#### `user_profiles`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `user_id` | `BIGINT` | FK → `users.id`, NOT NULL, UNIQUE (`uk_user_profiles_user`) |
| `first_name` | `VARCHAR(100)` | nullable |
| `last_name` | `VARCHAR(100)` | nullable |
| `patronymic` | `VARCHAR(100)` | nullable |
| `birth_date` | `DATE` | nullable |
| `gender` | `VARCHAR(20)` | nullable, enum `Gender` (STRING) |

> Сущность есть, но API и сервиса профиля нет; при регистрации `firstName`/`lastName`
> не сохраняются.

#### `user_addresses`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `user_id` | `BIGINT` | FK → `users.id`, NOT NULL |
| `title` | `VARCHAR(50)` | NOT NULL |
| `country` | `VARCHAR(100)` | NOT NULL |
| `region` | `VARCHAR(100)` | nullable |
| `city` | `VARCHAR(100)` | NOT NULL |
| `street` | `VARCHAR(150)` | nullable |
| `house` | `VARCHAR(30)` | nullable |
| `apartment` | `VARCHAR(30)` | nullable |
| `postal_code` | `VARCHAR(20)` | nullable |
| `default_address` | `BOOLEAN` | NOT NULL |
| `created_at` | `TIMESTAMP` | NOT NULL |

> API адресов отсутствует; `AddressCreateRequest` есть как заготовка.

#### `refresh_tokens`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `family_id` | `UUID` | NOT NULL |
| `user_id` | `BIGINT` | FK → `users.id` `ON DELETE CASCADE`, NOT NULL |
| `token_hash` | `VARCHAR(64)` | NOT NULL, UNIQUE (`uk_refresh_tokens_token_hash`) |
| `issued_at` | `TIMESTAMP` | NOT NULL |
| `expires_at` | `TIMESTAMP` | NOT NULL |
| `revoked_at` | `TIMESTAMP` | nullable |
| `replaced_by_id` | `BIGINT` | UNIQUE, FK → `refresh_tokens.id`, nullable |

Индексы: `idx_refresh_tokens_family_id`, `idx_refresh_tokens_user_id`.
Источник DDL: `V1__create_users_and_auth_tables.sql`.

### 3.2 Catalog

#### `categories`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `name` | `VARCHAR(255)` | NOT NULL, UNIQUE |
| `slug` | `VARCHAR(255)` | NOT NULL, UNIQUE |
| `parent_id` | `BIGINT` | FK → `categories.id`, nullable |
| `is_active` | `BOOLEAN` | NOT NULL, default `true` |

> API умеет только создание категории (`POST /api/admin/categories`).

#### `colors`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `name` | `VARCHAR(255)` | NOT NULL, UNIQUE |
| `code` | `VARCHAR(255)` | NOT NULL, UNIQUE |
| `hex_code` | `VARCHAR(7)` | nullable |

#### `sizes`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `name` | `VARCHAR(255)` | NOT NULL, UNIQUE |
| `sort_order` | `INTEGER` | nullable |

#### `products`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `name` | `VARCHAR(150)` | NOT NULL |
| `description` | `TEXT` | nullable |
| `category_id` | `BIGINT` | FK → `categories.id`, NOT NULL |
| `base_price` | `NUMERIC(12,2)` | NOT NULL |
| `is_active` | `BOOLEAN` | NOT NULL, default `true` |
| `created_at` | `TIMESTAMP` | NOT NULL |
| `updated_at` | `TIMESTAMP` | NOT NULL |

#### `product_colors`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `product_id` | `BIGINT` | FK → `products.id`, NOT NULL |
| `color_id` | `BIGINT` | FK → `colors.id`, NOT NULL |
| `created_at` | `TIMESTAMP` | NOT NULL |

Unique: `uk_product_color (product_id, color_id)`.

#### `product_variants`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `sku` | `VARCHAR(50)` | NOT NULL, UNIQUE (`uk_variant_sku`) |
| `product_color_id` | `BIGINT` | FK → `product_colors.id`, NOT NULL |
| `size_id` | `BIGINT` | FK → `sizes.id`, NOT NULL |
| `price` | `NUMERIC(12,2)` | NOT NULL |
| `is_active` | `BOOLEAN` | NOT NULL, default `true` |
| `is_default` | `BOOLEAN` | NOT NULL, default `false` |

Unique: `uk_product_color_size (product_color_id, size_id)`.

#### `product_images`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `product_id` | `BIGINT` | FK → `products.id`, NOT NULL |
| `product_color_id` | `BIGINT` | FK → `product_colors.id`, nullable |
| `storage_key` | `VARCHAR(255)` | NOT NULL |
| `sort_order` | `INTEGER` | NOT NULL |
| `is_primary` | `BOOLEAN` | NOT NULL |

#### `product_attributes` / `product_attribute_values`
| `product_attributes` | | |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `name` | `VARCHAR(255)` | NOT NULL, UNIQUE |
| `code` | `VARCHAR(255)` | NOT NULL, UNIQUE |
| `data_type` | `VARCHAR(255)` | NOT NULL, enum `AttributeDataType` (STRING) |

| `product_attribute_values` | | |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `product_id` | `BIGINT` | FK → `products.id`, NOT NULL |
| `attribute_id` | `BIGINT` | FK → `product_attributes.id`, NOT NULL |
| `value` | `VARCHAR(255)` | NOT NULL |

> Таблицы атрибутов существуют на уровне entity, но API/сервисов для них нет.

#### `inventory_balances`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `variant_id` | `BIGINT` | FK → `product_variants.id`, NOT NULL, UNIQUE (`uk_inventory_variant`) |
| `stock_quantity` | `INTEGER` | NOT NULL, default `0`, CHECK ≥ 0 (V8) |
| `reserved_quantity` | `INTEGER` | NOT NULL, default `0`, CHECK 0 ≤ reserved ≤ stock (V8) |
| `low_stock_threshold` | `INTEGER` | NOT NULL, default `3`, CHECK ≥ 0 (V8) |
| `cost_price` | `NUMERIC(10,2)` | nullable, CHECK ≥ 0 (V8), **нет API для установки** |
| `version` | `BIGINT` | `@Version` |

#### `inventory_movements`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `variant_id` | `BIGINT` | FK → `product_variants.id`, NOT NULL |
| `movement_type` | `VARCHAR(255)` | NOT NULL, enum `InventoryMovementType` |
| `quantity` | `INTEGER` | NOT NULL |
| `reason` | `VARCHAR(255)` | NOT NULL (валидируется ≤ 255 символов) |
| `order_id` | `BIGINT` | nullable, FK → `orders.id` (V8, `NOT VALID`) |
| `sale_price` | `NUMERIC(10,2)` | nullable, CHECK ≥ 0 (V8) |
| `cost_price` | `NUMERIC(10,2)` | nullable, CHECK ≥ 0 (V8) |
| `created_at` | `TIMESTAMP` | NOT NULL |

#### `inventory_reservations`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `variant_id` | `BIGINT` | FK → `product_variants.id`, NOT NULL |
| `order_id` | `BIGINT` | NOT NULL, FK → `orders.id` (V8, `NOT VALID`) |
| `quantity` | `INTEGER` | NOT NULL, CHECK > 0 (V8) |
| `status` | `VARCHAR(255)` | NOT NULL, enum `ReservationStatus`, CHECK по значениям (V8) |
| `expires_at` | `TIMESTAMP` | NOT NULL |
| `created_at` | `TIMESTAMP` | NOT NULL |

### 3.3 Cart

#### `carts`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `user_id` | `BIGINT` | FK → `users.id`, NOT NULL, UNIQUE (`uk_carts_user`) |
| `created_at` | `TIMESTAMP` | NOT NULL |
| `updated_at` | `TIMESTAMP` | NOT NULL |
| `version` | `BIGINT` | `@Version` |

#### `cart_items`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `cart_id` | `BIGINT` | FK → `carts.id`, NOT NULL |
| `variant_id` | `BIGINT` | FK → `product_variants.id`, NOT NULL |
| `quantity` | `INTEGER` | NOT NULL, доменное ограничение 1..20 |
| `created_at` | `TIMESTAMP` | NOT NULL |
| `updated_at` | `TIMESTAMP` | NOT NULL |

Unique: `uk_cart_items_cart_variant (cart_id, variant_id)`.

### 3.4 Order / Payment / Delivery / Returns

#### `orders`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `order_number` | `VARCHAR(50)` | NOT NULL, UNIQUE (`uk_orders_order_number`) |
| `user_id` | `BIGINT` | FK → `users.id`, NOT NULL |
| `status` | `VARCHAR(30)` | NOT NULL, default `PENDING_PAYMENT`, enum `OrderStatus` |
| `items_total` | `NUMERIC(12,2)` | NOT NULL, default `0` |
| `delivery_cost` | `NUMERIC(12,2)` | NOT NULL, default `0` |
| `discount` | `NUMERIC(12,2)` | NOT NULL, default `0` |
| `total_amount` | `NUMERIC(12,2)` | NOT NULL, default `0` |
| `payment_expires_at` | `TIMESTAMP` | NOT NULL |
| `checkout_key` | `VARCHAR(100)` | nullable |
| `created_at` | `TIMESTAMP` | NOT NULL |
| `updated_at` | `TIMESTAMP` | NOT NULL |
| `version` | `BIGINT` | NOT NULL, `@Version` |

Unique: `uk_orders_order_number (order_number)`,
`uk_orders_user_checkout_key (user_id, checkout_key)`.
Индексы: `idx_orders_user_id (user_id)`,
`idx_orders_status_payment_expires_at (status, payment_expires_at)`.

#### `order_items`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `order_id` | `BIGINT` | FK → `orders.id`, NOT NULL |
| `variant_id` | `BIGINT` | FK → `product_variants.id`, NOT NULL |
| `product_name` | `VARCHAR(150)` | NOT NULL, purchase-time snapshot |
| `sku` | `VARCHAR(50)` | NOT NULL, snapshot |
| `color_name` | `VARCHAR(100)` | NOT NULL, snapshot |
| `size_name` | `VARCHAR(50)` | NOT NULL, snapshot |
| `unit_price` | `NUMERIC(12,2)` | NOT NULL, snapshot |
| `quantity` | `INTEGER` | NOT NULL |
| `subtotal` | `NUMERIC(12,2)` | NOT NULL |

#### `payments`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `order_id` | `BIGINT` | FK → `orders.id`, NOT NULL |
| `provider` | `VARCHAR(30)` | NOT NULL, enum `PaymentProvider` |
| `external_payment_id` | `VARCHAR(150)` | nullable, UNIQUE (`uk_payments_external_id`) |
| `amount` | `NUMERIC(12,2)` | NOT NULL |
| `currency` | `VARCHAR(3)` | NOT NULL |
| `status` | `VARCHAR(30)` | NOT NULL, default `PENDING`, enum `PaymentStatus` |
| `payment_url` | `VARCHAR(500)` | nullable |
| `idempotency_key` | `VARCHAR(100)` | NOT NULL, UNIQUE (`uk_payments_idempotency_key`) |
| `refunded_amount` | `NUMERIC(12,2)` | NOT NULL, default `0` |
| `created_at` | `TIMESTAMP` | NOT NULL |
| `updated_at` | `TIMESTAMP` | NOT NULL |
| `paid_at` | `TIMESTAMP` | nullable |
| `refunded_at` | `TIMESTAMP` | nullable |
| `version` | `BIGINT` | NOT NULL, `@Version` |

Индексы: `idx_payments_order_id (order_id)`, `idx_payments_status (status)`.

#### `refunds`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `payment_id` | `BIGINT` | FK → `payments.id`, NOT NULL |
| `amount` | `NUMERIC(12,2)` | NOT NULL |
| `currency` | `VARCHAR(3)` | NOT NULL |
| `status` | `VARCHAR(30)` | NOT NULL, default `PENDING`, enum `RefundStatus` |
| `external_refund_id` | `VARCHAR(150)` | nullable, UNIQUE (`uk_refunds_external_id`) |
| `idempotency_key` | `VARCHAR(100)` | NOT NULL, UNIQUE (`uk_refunds_idempotency_key`) |
| `created_at` | `TIMESTAMP` | NOT NULL |
| `updated_at` | `TIMESTAMP` | NOT NULL |
| `version` | `BIGINT` | NOT NULL, `@Version` |

Индекс: `idx_refunds_payment_id (payment_id)`.

#### `deliveries`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `order_id` | `BIGINT` | FK → `orders.id`, NOT NULL, UNIQUE (`uk_deliveries_order`) |
| `provider` | `VARCHAR(30)` | NOT NULL, enum `DeliveryProvider` |
| `method` | `VARCHAR(30)` | NOT NULL, enum `DeliveryMethod` |
| `recipient_name` | `VARCHAR(150)` | NOT NULL |
| `recipient_phone` | `VARCHAR(20)` | NOT NULL |
| `country` | `VARCHAR(100)` | NOT NULL |
| `region` | `VARCHAR(100)` | nullable |
| `city` | `VARCHAR(100)` | NOT NULL |
| `postal_code` | `VARCHAR(20)` | nullable |
| `street` | `VARCHAR(150)` | nullable |
| `house` | `VARCHAR(30)` | nullable |
| `apartment` | `VARCHAR(30)` | nullable |
| `pickup_point_code` | `VARCHAR(100)` | nullable |
| `pickup_point_name` | `VARCHAR(150)` | nullable |
| `pickup_point_address` | `VARCHAR(300)` | nullable |
| `latitude` | `NUMERIC(10,7)` | nullable |
| `longitude` | `NUMERIC(10,7)` | nullable |
| `external_shipment_id` | `VARCHAR(150)` | nullable |
| `tracking_number` | `VARCHAR(150)` | nullable |
| `delivery_cost` | `NUMERIC(12,2)` | NOT NULL |
| `status` | `VARCHAR(30)` | NOT NULL, enum `DeliveryStatus` |
| `created_at` | `TIMESTAMP` | NOT NULL |
| `updated_at` | `TIMESTAMP` | NOT NULL |
| `version` | `BIGINT` | `@Version` |

Индекс: `idx_deliveries_tracking_number`.

#### `return_requests`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `order_id` | `BIGINT` | FK → `orders.id`, NOT NULL |
| `user_id` | `BIGINT` | FK → `users.id`, NOT NULL |
| `status` | `VARCHAR(255)` | NOT NULL, enum `ReturnStatus` |
| `reason` | `VARCHAR(255)` | NOT NULL |
| `created_at` | `TIMESTAMP` | NOT NULL |
| `updated_at` | `TIMESTAMP` | NOT NULL |

#### `return_items`
| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `return_request_id` | `BIGINT` | FK → `return_requests.id`, NOT NULL |
| `order_item_id` | `BIGINT` | FK → `order_items.id`, NOT NULL |
| `quantity` | `INTEGER` | NOT NULL |

> `ReturnRequest`/`ReturnItem` имеют `@Setter` и публичный конструктор без
> аргументов, без lifecycle-методов и доменных инвариантов — это заготовка.

### 3.5 Справочник `DeliveryPoint` (`delivery_point`)

`user/model/DeliveryPoint.java` не имеет явного `@Table`, поэтому Hibernate
отображает его на таблицу `delivery_point`.

| Колонка | Тип | Ограничения |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `provider` | `VARCHAR(255)` | nullable |
| `external_id` | `VARCHAR(255)` | nullable |
| `name` | `VARCHAR(255)` | nullable |
| `address` | `VARCHAR(255)` | nullable |
| `city` | `VARCHAR(255)` | nullable |
| `postal_code` | `VARCHAR(255)` | nullable |

Таблица создана в `V1__create_users_and_auth_tables.sql`; API и сервис для
справочника отсутствуют, данные не наполняются.

## 4. Enum'ы (хранятся как `VARCHAR` через `@Enumerated(EnumType.STRING)`)

| Enum | Значения |
|---|---|
| `UserRole` | `CUSTOMER`, `MANAGER`, `ADMIN` |
| `Gender` | `FEMALE`, `MALE` |
| `AttributeDataType` | `STRING`, `NUMBER`, `BOOLEAN` |
| `InventoryMovementType` | `RECEIPT`, `SALE`, `RETURN`, `WRITE_OFF`, `ADJUSTMENT_IN`, `ADJUSTMENT_OUT` |
| `InventoryAdjustmentDirection` | `INCREASE`, `DECREASE` |
| `ReservationStatus` | `ACTIVE`, `CONSUMED`, `RELEASED`, `EXPIRED` |
| `OrderStatus` | `PENDING_PAYMENT`, `PAID`, `PROCESSING`, `SHIPPED`, `DELIVERED`, `CANCELLED`, `REFUNDED` |
| `PaymentStatus` | `PENDING`, `SUCCEEDED`, `FAILED`, `CANCELLED`, `PARTIALLY_REFUNDED`, `REFUNDED` |
| `PaymentProvider` | `FAKE`, `TBANK`, `YOOMONEY` |
| `RefundStatus` | `PENDING`, `SUCCEEDED`, `FAILED` |
| `DeliveryStatus` | `CREATED`, `WAITING_FOR_HANDOVER`, `IN_TRANSIT`, `READY_FOR_PICKUP`, `DELIVERED`, `RETURNED`, `CANCELLED` |
| `DeliveryProvider` | `CDEK`, `RUSSIAN_POST` |
| `DeliveryMethod` | `PICKUP_POINT`, `COURIER` |
| `ReturnStatus` | `REQUESTED`, `UNDER_REVIEW`, `REJECTED`, `APPROVED`, `RECEIVED`, `REFUNDED` |
| `ProductAnalyticsType` | `SALES`, `PROFIT` |
| `FinancialAnalyticsType` | `REVENUE`, `GROSS_PROFIT` |

## 5. Сводка ограничений и индексов

### Unique constraints

| Имя | Таблица | Колонки |
|---|---|---|
| `uk_users_email` | `users` | `email` |
| `uk_user_profiles_user` | `user_profiles` | `user_id` |
| `uk_refresh_tokens_token_hash` | `refresh_tokens` | `token_hash` |
| `uk_refresh_tokens_replaced_by` | `refresh_tokens` | `replaced_by_id` |
| `uk_categories_name` | `categories` | `name` |
| `uk_categories_slug` | `categories` | `slug` |
| `uk_colors_name` | `colors` | `name` |
| `uk_colors_code` | `colors` | `code` |
| `uk_sizes_name` | `sizes` | `name` |
| `uk_product_color` | `product_colors` | `product_id, color_id` |
| `uk_variant_sku` | `product_variants` | `sku` |
| `uk_product_color_size` | `product_variants` | `product_color_id, size_id` |
| `uk_product_attributes_name` | `product_attributes` | `name` |
| `uk_product_attributes_code` | `product_attributes` | `code` |
| `uk_inventory_variant` | `inventory_balances` | `variant_id` |
| `uk_carts_user` | `carts` | `user_id` |
| `uk_cart_items_cart_variant` | `cart_items` | `cart_id, variant_id` |
| `uk_orders_order_number` | `orders` | `order_number` |
| `uk_orders_user_checkout_key` | `orders` | `user_id, checkout_key` |
| `uk_payments_external_id` | `payments` | `external_payment_id` |
| `uk_payments_idempotency_key` | `payments` | `idempotency_key` |
| `uk_refunds_idempotency_key` | `refunds` | `idempotency_key` |
| `uk_refunds_external_id` | `refunds` | `external_refund_id` |
| `uk_deliveries_order` | `deliveries` | `order_id` |

### Indexes

| Имя | Таблица | Колонки |
|---|---|---|
| `idx_refresh_tokens_family_id` | `refresh_tokens` | `family_id` |
| `idx_refresh_tokens_user_id` | `refresh_tokens` | `user_id` |
| `idx_orders_user_id` | `orders` | `user_id` |
| `idx_orders_status_payment_expires_at` | `orders` | `status, payment_expires_at` |
| `idx_order_items_order_id` | `order_items` | `order_id` |
| `idx_payments_order_id` | `payments` | `order_id` |
| `idx_payments_status` | `payments` | `status` |
| `idx_refunds_payment_id` | `refunds` | `payment_id` |
| `idx_deliveries_tracking_number` | `deliveries` | `tracking_number` |

Миграция `V8` добавляет индексы на оставшиеся FK-колонки и статусы:
`inventory_movements(variant_id, order_id)`,
`inventory_reservations(variant_id, order_id, status, expires_at)`,
`order_items.variant_id`, `product_colors.color_id`, `products.category_id`,
`product_variants.size_id`, `product_images(product_id, product_color_id)`,
`product_attribute_values(product_id, attribute_id)`,
`cart_items.variant_id`, `refunds.status`, `return_requests(order_id, user_id)`,
`return_items.order_item_id`. PostgreSQL не создаёт индексы на FK
автоматически, поэтому они объявлены явно.

### Поведение удаления (`ON DELETE`)

- `ON DELETE CASCADE` для зависимых/дочерних строк: `user_profiles`,
  `user_addresses`, `refresh_tokens` → `users`; `product_colors`,
  `product_images`, `product_attribute_values` → `products`;
  `product_variants` → `product_colors`; `inventory_balances` →
  `product_variants`; `carts` → `users`; `cart_items` → `carts`; `order_items`,
  `deliveries` → `orders`; `return_items` → `return_requests`.
- `ON DELETE SET NULL`: `categories.parent_id`, `refresh_tokens.replaced_by_id`,
  `product_images.product_color_id`.
- Без каскада (поведение по умолчанию PostgreSQL, удаление блокируется при
  наличии ссылок): ссылки на справочники, заказы, платежи/возвраты и
  исторические записи склада (`order_items.variant_id`, `payments.order_id`,
  `refunds.payment_id`, `return_requests.order_id`, `inventory_movements.variant_id`,
  `inventory_reservations.variant_id`, `cart_items.variant_id`). Удаление
  товара/варианта с заказами, корзинами или складской историей блокируется FK.

## 6. Блокировки и версионирование

| Сущность / запрос | Механизм | Где |
|---|---|---|
| `RefreshToken` по `token_hash` | `PESSIMISTIC_WRITE` (`FOR UPDATE`) | `RefreshTokenRepository.findByTokenHashForUpdate` |
| `InventoryBalance` по `variant_id` | `PESSIMISTIC_WRITE` | `InventoryBalanceRepository.findByVariantIdForUpdate` |
| `InventoryReservation` по `id` | `PESSIMISTIC_WRITE` | `InventoryReservationRepository.findByIdForUpdate` |
| `Cart` | `@Version` (optimistic) | `Cart.version` |
| `InventoryBalance` | `@Version` + pessimistic lock на изменяющих операциях | `InventoryBalance.version` |
| `Order` | `@Version` | `Order.version` |
| `Payment` | `@Version` | `Payment.version` |
| `Delivery` | `@Version` | `Delivery.version` |

`InventoryBalance` использует и pessimist-lock, и `@Version` одновременно.
Это безопасно, но при проектировании новых операций нужно понимать, что
основная защита от гонок здесь — `SELECT ... FOR UPDATE` в сервисах.

## 7. Пробелы целостности и риски

| # | Проблема | Влияние |
|---|---|---|
| D1 | Удаление товара/варианта с зависимыми заказами, корзинами, движениями или резервами блокируется FK (без каскада) | `DELETE /api/admin/products/{id}` возвращает 409 (`DataIntegrityViolationException` маппится в `GlobalExceptionHandler`) |
| D2 | `inventory_movements.order_id` и `inventory_reservations.order_id` — FK на `orders.id` | Исправлено в V8 (`NOT VALID` для legacy-строк, новые строки проверяются) |
| D3 | `InventoryMovement.reason` ограничен 255 символами в Java | Исправлено: доменная валидация совпадает с `VARCHAR(255)` |
| D4 | Индексы на FK-колонках | Добавлены в V8 |
| D5 | `DeliveryPoint` — таблица-справочник без API и данных | Остаётся открытым: нужна продуктовая decision (добавить API или удалить сущность/таблицу) |
| D6 | `CHECK`-ограничения (`stock_quantity >= 0`, `quantity > 0`, суммы/статусы) | Добавлены в V8 (`NOT VALID` для legacy-строк, новые/изменённые строки проверяются) |
| D7 | Возвраты (`return_requests`, `return_items`) не используются API | Таблицы/сущности есть, API не реализован |

## 8. Статус по данным

| Область | Статус |
|---|---|
| Таблицы пользователей, каталога, корзины, inventory | Implemented (JPA + Flyway V1–V4) |
| `orders`, `order_items`, `deliveries` | Implemented (entity/enum, SQL V5, checkout/orders API — см. [checkout-payment.md](checkout-payment.md)) |
| `payments`, `refunds` | Implemented (entity/enum, SQL V6, payment/refund API) |
| `return_requests`, `return_items` | Partially Implemented (entity/enum, SQL V7; API возвратов не реализован) |
| `product_attributes`, `product_attribute_values` | Partially Implemented (entity + SQL V2, нет API) |
| `delivery_point` | Not Implemented (таблица и entity без API, требуется решение) |
| Flyway-миграции всех 26 таблиц | Implemented (V1–V8, `ddl-auto: validate`, проверка на Testcontainers PostgreSQL 17) |

## 9. Связанные документы

- [INVENTORY_AND_ORDER_LIFECYCLE.md](INVENTORY_AND_ORDER_LIFECYCLE.md) — инварианты остатков, резервов и заказов.
- [PAYMENT_AND_REFUNDS.md](PAYMENT_AND_REFUNDS.md) — модель платежей и возвратов.
- [DEPLOYMENT_AND_CONFIGURATION.md](DEPLOYMENT_AND_CONFIGURATION.md) — профили и Flyway.
- [ROADMAP.md](ROADMAP.md) — план миграций и индексов.
