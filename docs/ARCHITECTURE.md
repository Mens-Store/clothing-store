# Architecture — Mens Clothing Store backend

> Архитектурный обзор фактического кода: модульный монолит, слои, зависимости
> модулей и принятые решения. Диаграммы выполнены в Mermaid.

## 1. Архитектурный стиль

Проект — **модульный монолит** Spring Boot. Код организован **по предметным
модулям** (`catalog`, `cart`, `inventory`, `user`, `analytics`, ...), а внутри
модуля — по слоям:

- `controller` — HTTP-адаптация, валидация запросов, маппинг в/из DTO.
- `service` — бизнес-логика и транзакционные границы (`@Transactional`).
- `repository` / `dao` — доступ к данным: Spring Data JPA + Criteria API /
  native SQL.
- `model` — JPA-сущности и доменные enum'ы.
- `dto` — `record`-объекты запросов и ответов.
- `mapper` — ручной маппинг entity ↔ DTO.

Общие сквозные вещи вынесены в `common`: `config`, `exception`, `response`,
`security`, `validation`.

### Реализованные архитектурные принципы

- Бизнес-инварианты живут в сущностях (например, `InventoryBalance`,
  `InventoryReservation`, `Order`, `Cart`) и сервисах, а не в контроллерах.
- Контроллеры тонкие: принимают DTO, вызывают сервис, возвращают
  `ResponseEntity`.
- Транзакции объявляются на сервисном слое; read-методы используют
  `@Transactional(readOnly = true)`.
- Для конкуренции используются pessimistic-блокировки и `@Version`
  (подробности — в [DATABASE.md](DATABASE.md) и
  [INVENTORY_AND_ORDER_LIFECYCLE.md](INVENTORY_AND_ORDER_LIFECYCLE.md)).
- Ошибки сводятся в единый формат `ApiErrorResponse` через
  `GlobalExceptionHandler`.

### Что НЕ реализовано

- Микросервисы, отдельные deployable-единицы.
- Message broker / outbox / событийная интеграция.
- Кэширование (Redis и т.п.).
- Внешние адаптеры оплаты и доставки (только enum-заглушки и пустые каталоги).
- CQRS, отдельных read-моделей.

## 2. Общая архитектура

```mermaid
flowchart LR
    FE["Frontend / API client"] -->|"HTTP + JSON, Bearer JWT"| SEC

    subgraph APP["Spring Boot application (port 8080)"]
        SEC["Security filter chain<br/>JwtFilter, CORS, stateless"]
        subgraph WEB["Web / MVC layer"]
            RC["REST Controllers<br/>12 controllers, 35 mappings"]
            MS["Multipart / uploads<br/>ImageStorageService"]
            EX["GlobalExceptionHandler<br/>ApiErrorResponse"]
        end
        subgraph DOMAIN["Domain / Service layer"]
            SVC["Services<br/>catalog, cart, inventory,<br/>user, analytics"]
            ENT["Domain entities<br/>invariants, status transitions"]
            SCH["InventoryExpirationScheduler<br/>fixedDelay = 60s"]
        end
        subgraph DATA["Data access layer"]
            REPO["Spring Data JPA repositories"]
            DAO["Criteria DAOs<br/>InventoryBalanceSearchDao,<br/>InventoryMovementSearchDao"]
            NATIVE["Native SQL<br/>ProductAnalyticsDao"]
        end
        SEC --> RC
        RC --> SVC
        RC --> MS
        SVC --> ENT
        SVC --> REPO
        SVC --> DAO
        SVC --> NATIVE
        SCH --> SVC
        EX -.-> RC
    end

    REPO --> PG[("PostgreSQL")]
    DAO --> PG
    NATIVE --> PG
    MS --> FS[("Local filesystem uploads/")]
    FE -->|"GET /uploads/**"| MS
```

### Поток обработки запроса

1. Запрос проходит CORS и `JwtFilter` (кроме public endpoints).
2. `JwtFilter` извлекает access token, парсит его, загружает пользователя из БД
   (`MyUserDetailsService`) и проверяет `enabled`.
3. `SecurityConfiguration` проверяет URL-правила и роли (а для analytics/top-products
   дополнительно работает `@PreAuthorize`).
4. Контроллер валидирует DTO (`@Valid`) и вызывает сервис.
5. Сервис открывает транзакцию, работает с сущностями и репозиториями/DAO.
6. Исключения перехватываются `GlobalExceptionHandler` и преобразуются в
   `ApiErrorResponse`.

## 3. Структура модуля

Типовая внутренняя структура бизнес-модуля (на примере `cart`):

```mermaid
flowchart TD
    subgraph CART["module: cart"]
        C["controller<br/>CartController"] --> S["service<br/>CartService"]
        S --> M["mapper<br/>CartMapper"]
        S --> R["repository<br/>CartRepository"]
        S --> DTO["dto/request, dto/response<br/>(records)"]
        S --> E["model<br/>Cart, CartItem"]
        R --> E
        E --> DB[("PostgreSQL<br/>carts, cart_items")]
    end
    S --> CAT["module: catalog<br/>ProductVariantRepository,<br/>ProductImageRepository,<br/>ImageStorageService"]
    S --> INV["module: inventory<br/>(через ProductVariant.inventoryBalance)"]
    S --> USR["module: user<br/>Users, UserPrincipal"]
```

Слои и их ответственность:

| Слой | Пример | Ответственность |
|---|---|---|
| `controller` | `CartController` | Маршрутизация, `@Valid`, `@AuthenticationPrincipal`, HTTP-статусы |
| `service` | `CartService` | Транзакции, бизнес-правила, вызовы репозиториев/мапперов |
| `mapper` | `CartMapper`, `ProductMapper`, `InventoryMapper` | Ручное преобразование entity → response DTO |
| `repository` | `CartRepository` | Spring Data JPA, `@Query`, pessimistic locks |
| `dao` | `InventoryBalanceSearchDao` | Criteria API с фильтрами и fetch join |
| `model` | `Cart`, `CartItem` | JPA-сущности, инварианты, `@PrePersist/@PreUpdate` |
| `dto` | `AddCartItemRequest` | Валидируемые record'ы запросов/ответов |
| `common` | `GlobalExceptionHandler` | Сквозная обработка ошибок, security, CORS |
| `analytics` | `ProductAnalyticsDao` | Native SQL по `inventory_movements` |

## 4. Зависимости модулей

```mermaid
flowchart TD
    COMMON["common<br/>(config, security, exception, response)"]

    USER["user<br/>auth, JWT, refresh, users"]
    CART["cart<br/>корзина"]
    CATALOG["catalog<br/>products, variants,<br/>categories, colors, sizes"]
    INVENTORY["inventory<br/>balances, movements,<br/>reservations"]
    ANALYTICS["analytics<br/>top products, financial"]
    ORDER["order<br/>entity + DTO only"]
    PAYMENT["payment<br/>entity + enum only"]
    DELIVERY["delivery<br/>entity + enum only"]
    LOYALTY["loyalty<br/>(empty)"]
    PROMOTION["promotion<br/>(empty)"]

    USER --> CART
    USER --> COMMON
    CART --> CATALOG
    CART --> INVENTORY
    CART --> COMMON
    CATALOG --> INVENTORY
    CATALOG --> COMMON
    INVENTORY --> CATALOG
    INVENTORY --> COMMON
    ANALYTICS --> INVENTORY
    ANALYTICS --> COMMON
    ORDER --> CATALOG
    ORDER --> USER
    PAYMENT --> ORDER
    DELIVERY --> ORDER
    LOYALTY -.-> COMMON
    PROMOTION -.-> COMMON
```

Пояснения к связям, важным для понимания кода:

- **`user → cart`**: `UserService.register` создаёт корзину новому
  пользователю через `CartService.createForUser`.
- **`cart → catalog`**: `CartService` читает варианты и изображения через
  `ProductVariantRepository` и `ProductImageRepository`; `CartMapper` использует
  `ImageStorageService` из `catalog` для URL изображения.
- **`cart → inventory`**: доступно через связь `ProductVariant.inventoryBalance`
  в `CartMapper`, отдельного сервиса inventory корзина не вызывает.
- **`catalog ↔ inventory`**: `ProductVariantService` создаёт `InventoryBalance`
  при создании варианта, а `ProductMapper`/`CatalogProductService` читают
  остатки; `InventoryMapper` читает `ProductVariant.productColor.product`.
  Это допустимая двунаправленная зависимость внутри монолита, но она повышает
  связность.
- **`analytics`**: `ProductAnalyticsDao` работает с таблицами
  `inventory_movements`, `product_variants`, `product_colors`, `products` через
  native SQL, поэтому модуль неявно зависит от схемы `catalog` и `inventory`.
- **`order / payment / delivery`**: пока только JPA-модели. `Payment` и
  `Delivery` ссылаются на `Order`; `Order` — на `Users` и `ProductVariant`.
  Контроллеров, сервисов и репозиториев у этих модулей нет.
- **`loyalty / promotion`**: пустые каталоги-заготовки.

### Циклические зависимости

В графе модулей есть цикл `catalog ↔ inventory` и связь `user ↔ cart`
(формально `cart` зависит от `user` через `Users`, а `user` вызывает `cart`
через `CartService`). Для монолита это компилируется и работает, но при
выделении сервисов (см. [ROADMAP.md](ROADMAP.md)) эти связи придётся
разрывать через события/контракты.

## 5. Ключевые архитектурные решения

| Решение | Причина | Следствие |
|---|---|---|
| Модульный монолит | MVP, небольшая команда, единая БД | Простой деплой, но высокая связность `catalog`/`inventory`/`cart` |
| JWT access + opaque refresh | Stateless API + отзыв сессий | Access нельзя отозвать до истечения; refresh хранится в БД и ротируется |
| Роли читаются из БД на каждом запросе | Изменение роли/блокировка действуют сразу | Доп. запрос к БД на каждый защищённый запрос |
| Ручной маппинг DTO | Нет MapStruct; контроль над полями | Больше кода, но нет магии |
| Хранение изображений на локальной ФС | Простота MVP | Нет горизонтального масштабирования без общего volume/S3 |
| Flyway + `ddl-auto: validate` во всех профилях | Воспроизводимая схема на чистой БД | Схема меняется только SQL-миграциями `src/main/resources/db/migration` |
| Pessimistic locks для inventory/refresh | Корректность при гонках | Ниже пропускная способность под конкуренцией |

## 6. Известные ограничения (актуальное состояние)

- `InventoryMovementSearchDao` и `InventoryMapper` используют цепочку
  `variant.productColor.product`; `GET /api/admin/inventory/movements` работает.
- `Order.addItem` и checkout-оркестрация реализованы (см.
  [checkout-payment.md](checkout-payment.md)).
- `costPrice` в `InventoryBalance` по-прежнему не задаётся через API каталога;
  `SALE`-движение допускает `null`, а PROFIT-аналитика исключает такие строки.
- Checkout/orders/payments/refunds реализованы; production-провайдер платежей
  не подключён — в профиле `prod` активен `UnconfiguredPaymentGateway`
  (fail-closed, `502` на платёжные операции).
- `DeliveryPoint` остаётся сущностью/таблицей без API (требуется решение).
- Actuator подключён только для `/actuator/health`; расширенного мониторинга/метрик нет.

## 7. Связанные документы

- [DATABASE.md](DATABASE.md) — схема данных и ER-диаграмма.
- [SECURITY.md](SECURITY.md) — фильтр-цепочка и модель аутентификации.
- [API_DOCUMENTATION.md](API_DOCUMENTATION.md) — маршруты и контракты.
- [BUSINESS_FLOWS.md](BUSINESS_FLOWS.md) — сценарии и sequence-диаграммы.
- [ROADMAP.md](ROADMAP.md) — эволюция архитектуры и кандидаты на выделение
  сервисов.
