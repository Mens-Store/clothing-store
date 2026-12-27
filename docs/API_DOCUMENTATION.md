# API Documentation — Mens Clothing Store backend

> Справочник фактического HTTP API: все **12 контроллеров** и **35 mappings**,
> подтверждённые по коду. Полные примеры запросов/ответов и DTO — в
> [API_CONTRACT.md](API_CONTRACT.md). Правила авторизации — в
> [SECURITY.md](SECURITY.md).

## 1. Общие соглашения

- Базовый путь: `/` (без префикса `/api/v1`).
- Формат: JSON (`application/json`), кроме multipart-загрузки товара.
- Аутентификация: заголовок `Authorization: Bearer <accessToken>`.
- Даты/время: `LocalDateTime` в ISO-формате без зоны (`2026-01-01T12:00:00`),
  даты — `LocalDate` (`2026-01-01`).
- Деньги: `BigDecimal`, `NUMERIC(12,2)`.
- Ошибки: единый `ApiErrorResponse`.

### Формат ошибки

```json
{
  "timestamp": "2026-01-01T12:00:00",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/auth/register",
  "validationErrors": {
    "email": "must be a well-formed email address"
  }
}
```

| Поле | Описание |
|---|---|
| `timestamp` | Время формирования ответа |
| `status` | HTTP-код |
| `error` | Причина (`HttpStatus.getReasonPhrase()`) |
| `message` | Человекочитаемое сообщение |
| `path` | URI запроса |
| `validationErrors` | Map поле → сообщение; только для `MethodArgumentNotValidException` |

### Основные HTTP-коды

| Код | Когда |
|---|---|
| 200 OK | Успешное чтение/обновление |
| 201 Created | Создание (`register`, `addItem`, создание товара/варианта/словарей/резервации) |
| 204 No Content | `logout`, удаление позиции корзины, удаление товара, release/consume резервации |
| 400 Bad Request | Ошибка валидации, `IllegalArgumentException`, некорректный JSON, неверный enum/дата |
| 401 Unauthorized | Нет/невалидный access token, неверный логин, невалидный refresh |
| 403 Forbidden | Недостаточно прав |
| 404 Not Found | Сущность не найдена (`ProductNotFoundException`, `ProductVariantNotFoundException`, `OrderNotFoundException`, `PaymentNotFoundException`, `InventoryReservationNotFoundException` и др.) |
| 409 Conflict | `DuplicateSkuException`, `DuplicateProductVariantException`, `DuplicateProductImageException`, `InsufficientStockException`, `EmailAlreadyExistsException`, `EmptyCartException`, `ProductUnavailableException`, `PaymentConflictException`, `RefundNotAllowedException`, `InventoryConflictException`, `DataIntegrityViolationException` (например, удаление товара с зависимостями) |
| 502 Bad Gateway | `PaymentGatewayException` (ошибка платёжного провайдера; в prod также fail-closed `UnconfiguredPaymentGateway`) |
| 500 Internal Server Error | Необработанные исключения (включая `CartCreationException`, `ImageStorageException`, инфраструктурные сбои) |

> Доменные конфликты (неактивный резерв, повторный consume, нарушение FK)
> возвращают 409; ошибки валидации параметров/типов/дат — 400. Подробности —
> в [checkout-payment.md](checkout-payment.md) и [TESTING.md](TESTING.md).

### Пагинация

В API используются **два разных формата**:

1. `PagedModel<T>` (admin products, admin variants, inventory balances,
   inventory reservations):
   ```json
   {
     "content": [ ... ],
     "page": {
       "size": 20,
       "number": 0,
       "totalElements": 42,
       "totalPages": 3
     }
   }
   ```
2. `Page<CatalogProductResponse>` (публичный каталог) — стандартная
   сериализация Spring Data `Page`:
   ```json
   {
     "content": [ ... ],
     "totalElements": 42,
     "totalPages": 3,
     "size": 20,
     "number": 0,
     "first": true,
     "last": false,
     "numberOfElements": 20,
     "empty": false,
     "pageable": { ... },
     "sort": { ... }
   }
   ```

Параметры страницы: `page` (по умолчанию 0), `size` (по умолчанию 20 для
`@PageableDefault(size = 20)`; для analytics `size` по умолчанию 3).
Контроллер аналитики принимает `page`/`size` как обычные `int`, а не `Pageable`.

---

## 2. Сводная таблица всех endpoints (35)

| # | Метод | Путь | Доступ | Назначение |
|---|---|---|---|---|
| 1 | POST | `/api/auth/register` | public | Регистрация |
| 2 | POST | `/api/auth/login` | public | Вход |
| 3 | POST | `/api/auth/refresh` | public | Обновление токенов |
| 4 | POST | `/api/auth/logout` | public | Отзыв refresh-семьи |
| 5 | GET | `/api/catalog/products` | public | Список товаров |
| 6 | GET | `/api/catalog/products/{productId}` | public | Карточка товара |
| 7 | GET | `/api/cart` | authenticated | Корзина |
| 8 | POST | `/api/cart/items` | authenticated | Добавить позицию |
| 9 | PATCH | `/api/cart/items/{itemId}` | authenticated | Изменить количество |
| 10 | DELETE | `/api/cart/items/{itemId}` | authenticated | Удалить позицию |
| 11 | POST | `/api/admin/products` | MANAGER, ADMIN | Создать товар (multipart) |
| 12 | GET | `/api/admin/products` | MANAGER, ADMIN | Список товаров (админ) |
| 13 | GET | `/api/admin/products/{productId}` | MANAGER, ADMIN | Товар (админ) |
| 14 | PUT | `/api/admin/products/{productId}` | MANAGER, ADMIN | Обновить товар |
| 15 | DELETE | `/api/admin/products/{productId}` | MANAGER, ADMIN | Удалить товар |
| 16 | POST | `/api/admin/product-colors/{productColorId}/variants` | MANAGER, ADMIN | Создать вариант |
| 17 | GET | `/api/admin/product-colors/{productColorId}/variants` | MANAGER, ADMIN | Список вариантов |
| 18 | GET | `/api/admin/product-colors/{productColorId}/variants/{variantId}` | MANAGER, ADMIN | Вариант по id |
| 19 | PUT | `/api/admin/product-colors/{productColorId}/variants/{variantId}` | MANAGER, ADMIN | Обновить вариант |
| 20 | POST | `/api/admin/categories` | MANAGER, ADMIN | Создать категорию |
| 21 | POST | `/api/admin/colors` | MANAGER, ADMIN | Создать цвет |
| 22 | POST | `/api/admin/sizes` | MANAGER, ADMIN | Создать размер |
| 23 | GET | `/api/admin/inventory/balances` | MANAGER, ADMIN | Остатки с фильтрами |
| 24 | GET | `/api/admin/inventory/balances/{variantId}` | MANAGER, ADMIN | Остаток по варианту |
| 25 | POST | `/api/admin/inventory/balances/{variantId}/receipt` | MANAGER, ADMIN | Приход |
| 26 | POST | `/api/admin/inventory/balances/{variantId}/write-off` | MANAGER, ADMIN | Списание |
| 27 | POST | `/api/admin/inventory/balances/{variantId}/adjustment` | MANAGER, ADMIN | Корректировка |
| 28 | PATCH | `/api/admin/inventory/balances/{variantId}/threshold` | MANAGER, ADMIN | Порог низкого остатка |
| 29 | GET | `/api/admin/inventory/movements` | MANAGER, ADMIN | История движений |
| 30 | POST | `/api/admin/inventory/reservations` | MANAGER, ADMIN | Создать резерв |
| 31 | GET | `/api/admin/inventory/reservations` | MANAGER, ADMIN | Список резервов |
| 32 | PATCH | `/api/admin/inventory/reservations/{reservationId}/release` | MANAGER, ADMIN | Освободить резерв |
| 33 | PUT | `/api/admin/inventory/reservations/{reservationId}/consumed` | MANAGER, ADMIN | Погасить резерв (продажа) |
| 34 | GET | `/api/admin/analytics/top-products` | MANAGER, ADMIN (`PROFIT` только ADMIN) | Топ товаров |
| 35 | GET | `/api/admin/analytics/financial` | ADMIN | Финансовая метрика |

Дополнительно (не контроллер): `GET /uploads/**` — публичная раздача
загруженных изображений из `app.storage.upload-dir`.

---

## 3. Auth — `/api/auth`

### 3.1 `POST /api/auth/register`

Публичный. Тело — `UserRegistrationRequest`:

| Поле | Тип | Валидация |
|---|---|---|
| `email` | String | `@NotBlank @Email @Size(max=254)` |
| `password` | String | `@NotBlank @Size(min=8, max=72)` |
| `firstName` | String | `@NotBlank @Size(max=100)` (не сохраняется) |
| `lastName` | String | `@NotBlank @Size(max=100)` (не сохраняется) |
| `phone` | String | `@NotBlank @Pattern(regexp="^\\+?[0-9]{10,15}$")` |

Ответ `201` — `AuthResponse`: `{ user: UserResponse, accessToken, refreshToken }`.
`UserResponse`: `{ id, email, role, phone, createdAt }`.

Особенности: email нормализуется (`trim().toLowerCase(Locale.ROOT)`); при
существующем email выбрасывается `EmailAlreadyExistsException` → сейчас **500**.

### 3.2 `POST /api/auth/login`

Публичный. Тело — `UserLoginRequest`: `email` (`@NotBlank @Email @Size(max=254)`),
`password` (`@NotBlank @Size(min=8, max=72)`).

Ответ `200` — `AuthResponse`. Неверные данные → `401 Invalid email or password`.

Особенность: email **не нормализуется** в `login` — регистр должен совпадать с
сохранённым.

### 3.3 `POST /api/auth/refresh`

Публичный. Тело — `RefreshTokenRequest`: `{ refreshToken }` (`@NotBlank`).

Ответ `200` — `TokenResponse`: `{ accessToken, refreshToken }`.

Ошибки: `401 Refresh token is invalid or expired` при невалидном/истёкшем/
отозванном токене и при reuse detection.

### 3.4 `POST /api/auth/logout`

Публичный. Тело — `RefreshTokenRequest`. Ответ `204` (идемпотентно: даже если
токен не найден/неподходящего формата, возвращается 204).

---

## 4. Публичный каталог — `/api/catalog/products`

### 4.1 `GET /api/catalog/products`

Публичный. Query-параметры:

| Параметр | Тип | Описание |
|---|---|---|
| `categoryId` | Long (optional) | Фильтр по категории |
| `minPrice` | BigDecimal (optional) | Минимальная цена |
| `maxPrice` | BigDecimal (optional) | Максимальная цена |
| `page`, `size` | Pageable | `size` по умолчанию 20 |

Ответ `200` — `Page<CatalogProductResponse>`.
`CatalogProductResponse`: `{ id, name, categoryName, priceFrom, primaryImage }`.

Особенности: возвращаются только активные товары; `primaryImage` — сырой
`storageKey` (см. §9).

### 4.2 `GET /api/catalog/products/{productId}`

Публичный. Ответ `200` — `ProductDetailsResponse`:
`{ id, name, description, categoryName, defaultVariantId, defaultColorId, defaultSizeId, commonImages, colors }`.
`colors` — список `ProductColorResponse` (`id, name, hexCode, images, sizes`),
`sizes` — `ProductSizeResponse` (`variantId, sizeId, name, sortOrder, price,
availableQuantity, available`).
Ошибка: `404` при отсутствии активного товара.

---

## 5. Корзина — `/api/cart` (authenticated)

Все методы требуют access token; `userId` берётся из `UserPrincipal`.

### 5.1 `GET /api/cart`

Ответ `200` — `CartResponse`:
`{ id, items: CartItemResponse[], totalQuantity, totalPrice }`.

`CartItemResponse`: `{ id, variantId, productName, colorName, sizeName,
imageUrl, price, quantity, totalPrice, availableQuantity, available }`.
`imageUrl` здесь — `/uploads/...` (в отличие от каталога/админки).

### 5.2 `POST /api/cart/items`

Тело — `AddCartItemRequest`: `variantId` (`@NotNull @Positive`), `quantity`
(`@NotNull @Min(1) @Max(20)`).
Ответ `201` — `CartItemResponse`.

Ошибки: `404` (вариант не найден через `ProductVariantNotFound`), `400`
(неактивный товар/вариант, превышение количества).

### 5.3 `PATCH /api/cart/items/{itemId}`

Тело — `UpdateCartItemRequest`: `quantity` (`@NotNull @Min(1) @Max(20)`).
Ответ `200` — `CartItemResponse`.
Ошибка `404` — `Cart item not found`.

### 5.4 `DELETE /api/cart/items/{itemId}`

Ответ `204`. Ошибка `404` — `Cart item not found`.

---

## 6. Админ-каталог — `/api/admin/products` (MANAGER, ADMIN)

### 6.1 `POST /api/admin/products`

`Content-Type: multipart/form-data`:

| Часть | Тип | Обязательность |
|---|---|---|
| `product` | JSON (`ProductCreateRequest`) | обязательна |
| `images` | `List<MultipartFile>` | опциональна |

`ProductCreateRequest`:

| Поле | Тип | Валидация |
|---|---|---|
| `name` | String | `@NotBlank` |
| `description` | String | — |
| `categoryId` | Long | `@NotNull` |
| `basePrice` | BigDecimal | `@NotNull @Positive` |
| `colors` | `List<ProductColorCreateRequest>` | `@NotEmpty @Valid` |
| `commonImageIndexes` | `List<Integer>` | индексы в `images` |

`ProductColorCreateRequest`: `{ colorId (@NotNull), variants (@NotEmpty @Valid),
imageIndexes }`.
`ProductVariantCreateRequest`: `{ sku (@NotBlank @Size(max=50)), sizeId
(@NotNull @Positive), price (@DecimalMin("0.01") @Digits(10,2)) }`.

Ответ `201` — `ProductResponse`:
`{ id, name, description, categoryName, basePrice, active, colors, commonImages }`.

Ограничения изображений: JPEG/PNG, ≤ 10 MB, ≤ 40 000 000 пикселей на файл;
не более 10 изображений на товар; максимум одно primary (проверки в
`ImageStorageService`/`ProductImageService`).

### 6.2 `GET /api/admin/products`

Query: `page`, `size` (по умолчанию 20). Ответ `200` — `PagedModel<ProductResponse>`.
Возвращает все товары, включая неактивные.

### 6.3 `GET /api/admin/products/{productId}`

Ответ `200` — `ProductResponse`, `404` — `Product not found`.

### 6.4 `PUT /api/admin/products/{productId}`

Тело — `ProductUpdateRequest`:
`{ name (@NotBlank @Size(max=150)), description (@Size(max=5000)),
categoryId (@NotNull @Positive), basePrice (@NotNull @DecimalMin("0.01")
@Digits(10,2)), active (@NotNull Boolean) }`.

Ответ `200` — `ProductResponse`.
**Дефект:** поле `active` принимается, но `ProductService.updateProduct` его
игнорирует (не вызывает `activate()/deactivate()`).

### 6.5 `DELETE /api/admin/products/{productId}`

Ответ `204`. **Риск:** удаление может падать с 500 из-за FK из истории
заказов/корзины/inventory (см. [DATABASE.md](DATABASE.md)).

---

## 7. Варианты — `/api/admin/product-colors/{productColorId}/variants` (MANAGER, ADMIN)

### 7.1 `POST .../variants`

Тело — `ProductVariantCreateRequest` (см. §6.1). Ответ `201` — `ProductVariantResponse`:
`{ id, sku, sizeName, price, availableQuantity, active }`.
Ошибки: `409` дубликат SKU/размера, `404` цвет/размер не найдены.

### 7.2 `GET .../variants`

Query: `page`, `size` (20). Ответ `200` — `PagedModel<ProductVariantResponse>`.

### 7.3 `GET .../variants/{variantId}`

Ответ `200` — `ProductVariantResponse`. `404` — `ProductVariantNotFound`
(обработан).

### 7.4 `PUT .../variants/{variantId}`

Тело — `ProductVariantUpdateRequest`: `{ sku (@NotBlank), price (@NotNull
@Positive) }`. Ответ `200` — `ProductVariantResponse`.

**Дефект:** при отсутствии варианта выбрасывается
`ProductVariantNotFoundException`, у которого **нет** обработчика → **500**
вместо 404.

---

## 8. Словари — `/api/admin/categories`, `/colors`, `/sizes` (MANAGER, ADMIN)

### 8.1 `POST /api/admin/categories`
`CategoryCreateRequest`: `{ name (@NotEmpty), slug (@NotEmpty), parentId }`.
Ответ `201` — `CategoryCreateResponse`: `{ name, slug, parentId }`.

### 8.2 `POST /api/admin/colors`
`ColorCreateRequest`: `{ name (@NotEmpty), code (@NotEmpty), hexCode (@NotEmpty) }`.
Ответ `201` — `ColorCreateResponse`: `{ name, code, hexCode }`.

### 8.3 `POST /api/admin/sizes`
`SizeCreateRequest`: `{ name (@NotEmpty), sortOrder (@Positive Integer) }`.
Ответ `201` — `SizeCreateResponse`: `{ name, sortOrder }`.

> Для категорий/цветов/размеров реализовано **только создание**. Списков,
> обновления и удаления нет — frontend не может получить справочники через API.

---

## 9. Inventory — `/api/admin/inventory` (MANAGER, ADMIN)

### 9.1 `GET /api/admin/inventory/balances`
Query: `categoryId`, `sizeId`, `sku`, `page`, `size` (20).
Ответ `200` — `PagedModel<InventoryBalanceResponse>`.

`InventoryBalanceResponse`:
`{ id, variantId, productName, categoryName, sku, colorName, sizeName,
stockQuantity, reservedQuantity, availableQuantity, lowStockThreshold,
costPrice, lowStock }`.

### 9.2 `GET /api/admin/inventory/balances/{variantId}`
Ответ `200` — `InventoryBalanceResponse`; `404` — `Inventory balance not found`.

### 9.3 `POST .../balances/{variantId}/receipt`
Тело — `InventoryOperationRequest`: `{ quantity (@NotNull @Positive), reason
(@NotBlank @Size(max=255)) }`. Ответ `200` — `InventoryBalanceResponse`.

### 9.4 `POST .../balances/{variantId}/write-off`
То же тело. Ответ `200` — `InventoryBalanceResponse`. `409` при недостатке
доступного остатка.

### 9.5 `POST .../balances/{variantId}/adjustment`
Тело — `InventoryAdjustmentRequest`: `{ quantity (@NotNull @Positive), direction
(@NotNull InventoryAdjustmentDirection), reason (@NotBlank @Size(max=255)) }`.
Ответ `200` — `InventoryBalanceResponse`.

### 9.6 `PATCH .../balances/{variantId}/threshold`
Тело — `UpdateLowStockThresholdRequest`: `{ threshold (@NotNull @PositiveOrZero) }`.
Ответ `200` — `InventoryBalanceResponse`.

### 9.7 `GET /api/admin/inventory/movements`
Query: `variantId`, `type` (`InventoryMovementType`), `from`, `to`
(`LocalDateTime`), `sku`.
Ответ `200` — `List<InventoryMovementResponse>` (без пагинации).

`InventoryMovementResponse`: `{ id, variantId, productName, sku, movementType,
quantity, reason, orderId, createdAt }`.

> **Критический дефект:** `InventoryMovementSearchDao` делает join/fetch по
> несуществующему пути `variant.product` (у `ProductVariant` есть только
> `productColor`). Endpoint падает при выполнении запроса.

### 9.8 `POST /api/admin/inventory/reservations`
Тело — `CreateReservationRequest`: `{ variantId (@NotNull), orderId (@NotNull),
quantity (@NotNull @Positive), expiresAt (@NotNull @Future) }`.
Ответ `201` — `InventoryReservationResponse`.
`InventoryReservationResponse`: `{ id, variantId, productName, sku, orderId,
quantity, status, expiresAt, createdAt }`.

### 9.9 `GET /api/admin/inventory/reservations`
Query: `status` (по умолчанию `ACTIVE`), `page`, `size` (20).
Ответ `200` — `PagedModel<InventoryReservationResponse>`.

### 9.10 `PATCH /api/admin/inventory/reservations/{reservationId}/release`
Ответ `204`. `404` — резерв не найден. `400`/500 при неактивном резерве
(`IllegalStateException`).

### 9.11 `PUT /api/admin/inventory/reservations/{reservationId}/consumed`
Тело — `ConsumeReservationRequest`: `{ salePrice }` (опционально; не валидируется
аннотациями). Ответ `204`.

> **Критический дефект:** при погашении создаётся `SALE`-движение, которое
> требует `costPrice`. `actualCostPrice = balance.getCostPrice()`, но API не
> позволяет задать `costPrice` (нет такого endpoint/DTO). Если `costPrice = null`,
> `InventoryMovement` бросает `IllegalArgumentException` → погашение невозможно
> без ручного изменения БД.

---

## 10. Analytics — `/api/admin/analytics`

### 10.1 `GET /api/admin/analytics/top-products`
Доступ: URL — MANAGER/ADMIN; дополнительно `@PreAuthorize("hasRole('ADMIN') or
#type.name() == 'SALES'")`.

Query:
| Параметр | Тип | Обязателен | По умолчанию |
|---|---|---|---|
| `type` | `ProductAnalyticsType` (`SALES`/`PROFIT`) | да | — |
| `page` | int | нет | 0 |
| `size` | int | нет | 3 (допустимо 1..100) |
| `from` | LocalDate | нет | — |
| `to` | LocalDate | нет | — |

Ответ `200` — `TopProductsPageResponse`:
`{ content: TopProductResponse[], page, size, totalElements, totalPages, totalValue }`.
`TopProductResponse`: `{ productId, productName, imageUrl, soldQuantity,
revenue, profit, percentage }`.
`imageUrl` всегда `null` (не заполняется в `ProductAnalyticsService`).

### 10.2 `GET /api/admin/analytics/financial`
Доступ: только `ADMIN`.
Query: `type` (`FinancialAnalyticsType`: `REVENUE`/`GROSS_PROFIT`) — обязателен;
`from`, `to` (`LocalDate`) — опциональны.
Ответ `200` — `BigDecimal` (JSON-число).

Обе метрики считаются по `inventory_movements` с `movement_type='SALE'` и
`order_id IS NOT NULL`, поэтому фактически зависят от рабочего checkout/погашения
резервов, которого пока нет.

---

## 11. DTO-справочник (кратко)

### User / Auth
- `AuthResponse { user: UserResponse, accessToken, refreshToken }`
- `TokenResponse { accessToken, refreshToken }`
- `UserResponse { id, email, role, phone, createdAt }`
- `UserRegistrationRequest`, `UserLoginRequest`, `RefreshTokenRequest`

### Catalog
- `CatalogProductResponse { id, name, categoryName, priceFrom, primaryImage }`
- `ProductDetailsResponse { id, name, description, categoryName,
  defaultVariantId, defaultColorId, defaultSizeId, commonImages, colors }`
- `ProductResponse { id, name, description, categoryName, basePrice, active, colors, commonImages }`
- `ProductColorResponse { id, name, hexCode, images, sizes }`
- `ProductSizeResponse { variantId, sizeId, name, sortOrder, price, availableQuantity, available }`
- `ProductImageResponse { id, url, sortOrder, primary }`
- `ProductVariantResponse { id, sku, sizeName, price, availableQuantity, active }`
- `ProductCreateRequest`, `ProductUpdateRequest`, `ProductColorCreateRequest`,
  `ProductVariantCreateRequest`, `ProductVariantUpdateRequest`
- `CategoryCreateRequest/Response`, `ColorCreateRequest/Response`,
  `SizeCreateRequest/Response`

### Cart
- `CartResponse { id, items, totalQuantity, totalPrice }`
- `CartItemResponse { id, variantId, productName, colorName, sizeName, imageUrl,
  price, quantity, totalPrice, availableQuantity, available }`
- `AddCartItemRequest`, `UpdateCartItemRequest`

### Inventory
- `InventoryBalanceResponse`, `InventoryMovementResponse`,
  `InventoryReservationResponse`
- `InventoryOperationRequest`, `InventoryAdjustmentRequest`,
  `UpdateLowStockThresholdRequest`, `CreateReservationRequest`,
  `ConsumeReservationRequest`

### Analytics
- `TopProductsPageResponse`, `TopProductResponse`

### Заготовки DTO без использования
`CreateOrderRequest`, `OrderItemResponse`, `OrderResponse`,
`UpdateOrderStatusRequest`, `AddressCreateRequest`, `ProductImageCreateRequest`,
`ImageUrlsResponse`, `MediaAssetResponse`.

---

## 12. Известные несоответствия контракта

| # | Несоответствие | Где |
|---|---|---|
| A1 | URL изображений: каталог/админка возвращают сырой `storageKey` (`products/uuid.jpg`), корзина — `/uploads/...` | `ProductMapper` vs `CartMapper`/`ImageStorageService` |
| A2 | `PUT /api/admin/products/{id}` игнорирует `active` | `ProductService.updateProduct` |
| A3 | `EmailAlreadyExistsException` → 500, а не 409 | `GlobalExceptionHandler` |
| A4 | `ProductVariantNotFoundException` → 500, а не 404 | `GlobalExceptionHandler`, `ProductVariantService.updateVariant` |
| A5 | `GET /api/admin/inventory/movements` ломается из-за join `variant.product` | `InventoryMovementSearchDao` |
| A6 | `PUT .../consumed` не работает без вручную заданного `costPrice` | `InventoryReservationService.consumeReservation` |
| A7 | `login` не нормализует email | `UserService.login` |
| A8 | `firstName`/`lastName` при регистрации не сохраняются | `UserService.register` |
| A9 | `PagedModel` vs `Page` — два формата пагинации | `ProductController`/`CatalogProductController` |
| A10 | `type`/`from`/`to` как невалидный enum/дата могут давать 500 вместо 400 | `ProductAnalyticsController`, `InventoryMovementController` |

## 13. Endpoints, которых нет (Not Implemented)

- Оформление заказа (checkout), список/детали заказов, смена статуса заказа.
- Платежи (инициализация, webhook/callback, статус).
- Доставка (расчёт, создание отправления, трекинг).
- Возвраты (создание, рассмотрение, возврат денег).
- Профиль пользователя, адреса, смена пароля, смена роли/блокировка.
- CRUD категорий/цветов/размеров (только POST create).
- Загрузка/удаление изображений у существующего товара.
- Атрибуты товара.
- Справочники `GET /categories`, `GET /colors`, `GET /sizes`.

## 14. Связанные документы

- [API_CONTRACT.md](API_CONTRACT.md) — подробные примеры и полные DTO.
- [SECURITY.md](SECURITY.md) — доступ и ошибки аутентификации.
- [FRONTEND_INTEGRATION_GUIDE.md](FRONTEND_INTEGRATION_GUIDE.md) — ограничения для frontend.
- [BACKEND_READINESS_REPORT.md](BACKEND_READINESS_REPORT.md) — разбор дефектов.
