# Business Flows — Mens Clothing Store backend

> Ключевые бизнес-сценарии: участники, последовательности вызовов, состояния и
> ограничения. Документ опирается на 15 сценариев из [USER_FLOWS.md](USER_FLOWS.md)
> и дополняет их Mermaid sequence-диаграммами. Статусы: **Implemented**,
> **Partially Implemented**, **Planned**, **Not Implemented**.

## 1. Участники и права

| Участник | Роль в системе | Доступ |
|---|---|---|
| Гость | Без токена | Регистрация, логин, refresh, logout, публичный каталог, `/uploads/**` |
| Покупатель | `CUSTOMER` + access token | Всё, что доступно гостю (кроме регистрации/логина по смыслу), плюс `/api/cart/**` |
| Менеджер | `MANAGER` | `/api/admin/products/**`, `/api/admin/product-colors/**`, словари, inventory, `analytics/top-products?type=SALES` |
| Администратор | `ADMIN` | Все права менеджера + `analytics/top-products?type=PROFIT` + `analytics/financial` |

> Роль хранится в `users.role`, читается из БД на каждом запросе. В JWT ролей нет.
> Подробности — в [SECURITY.md](SECURITY.md).

## 2. Сводка сценариев

| # | Сценарий | Статус | Основные endpoints |
|---|---|---|---|
| 1 | Просмотр каталога | Implemented | `GET /api/catalog/products` |
| 2 | Фильтрация и карточка товара | Implemented (частично: нет справочников/поиска/сортировки) | `GET /api/catalog/products`, `GET /api/catalog/products/{id}` |
| 3 | Регистрация | Implemented (дефекты: дубликат email → 500, `firstName/lastName` не сохраняются) | `POST /api/auth/register` |
| 4 | Вход | Implemented (дефект: email не нормализуется) | `POST /api/auth/login` |
| 5 | Восстановление сессии / refresh | Implemented (нет `/me`) | `POST /api/auth/refresh` |
| 6 | Выход | Implemented (access не отзывается до `exp`) | `POST /api/auth/logout` |
| 7 | Добавление в корзину | Implemented (без проверки остатка) | `POST /api/cart/items` |
| 8 | Просмотр/изменение/удаление корзины | Implemented | `GET/PATCH/DELETE /api/cart...` |
| 9 | Проверка доступности перед checkout | Partially Implemented (флаги `available`) | `GET /api/cart` |
| 10 | Оформление заказа (checkout) | Not Implemented | — |
| 11 | Оплата заказа | Not Implemented | — |
| 12 | История заказов, доставка, возвраты | Not Implemented | — |
| 13 | Админ: создание каталога и изображений | Implemented (с ограничениями) | `POST /api/admin/products`, `POST .../variants`, словари |
| 14 | Админ: склад и резервации | Partially Implemented (критические дефекты movements/consume) | `/api/admin/inventory/**` |
| 15 | Админ: аналитика | Partially Implemented (зависит от продаж) | `/api/admin/analytics/**` |

## 3. Покупательские сценарии

### 3.1 Регистрация (Implemented)

Подробная диаграмма — в [SECURITY.md §4.1](SECURITY.md#41-регистрация).

Шаги:
1. `POST /api/auth/register` с `UserRegistrationRequest`.
2. Валидация DTO (email, пароль 8..72, телефон по regex).
3. Email нормализуется: `trim().toLowerCase(Locale.ROOT)`.
4. Проверка `existsByEmail`; если занят — `EmailAlreadyExistsException`
   (сейчас 500, должен быть 409).
5. Создание `Users` с `CUSTOMER`, `enabled=true`, BCrypt(12).
6. `CartService.createForUser` создаёт пустую корзину в той же транзакции.
7. Выпуск access JWT и refresh-токена (новая семья).
8. Ответ `201 AuthResponse`.

Ограничения: `firstName`/`lastName` не сохраняются; профиль не создаётся;
после регистрации роль всегда `CUSTOMER`.

### 3.2 Вход и сессия (Implemented)

Диаграммы — в [SECURITY.md §4.2–4.3](SECURITY.md).

- Логин создаёт **новую** refresh-семью; старые сессии не отзываются.
- `refresh` ротирует токен и возвращает новую пару.
- Повторное использование отозванного refresh вне grace-окна (`PT5S`) отзывает
  всю семью.
- Выход отзывает семью refresh, но access остаётся валидным до `exp` (≤ 15 мин).

> Клиент должен отправлять email в `login` уже нормализованным
> (`trim().toLowerCase()`), пока дефект не исправлен.

### 3.3 Каталог и карточка товара (Implemented)

- `GET /api/catalog/products` — только активные товары с ≥1 активным вариантом,
  фильтры `categoryId`, `minPrice`, `maxPrice`, сортировка по `created_at DESC`.
- `GET /api/catalog/products/{productId}` — детальная карточка с цветами,
  размерами, ценами и доступностью.
- Ограничения: нет поиска, сортировки через `sort`, фильтров по цвету/размеру;
  нет API справочников; `primaryImage` — сырой `storageKey`.

### 3.4 Корзина (Implemented)

```mermaid
sequenceDiagram
    autonumber
    participant C as Customer
    participant CC as CartController
    participant CS as CartService
    participant CR as CartRepository
    participant VR as ProductVariantRepository
    participant DB as PostgreSQL

    C->>CC: POST /api/cart/items {variantId, quantity}
    CC->>CC: userId = principal.userId
    CC->>CS: addItem(userId, request)
    CS->>CR: findByUserIdWithItems(userId)
    CR->>DB: SELECT cart + items + variant + color + product + size + balance
    CS->>VR: findByIdWithDetails(variantId)
    VR->>DB: SELECT variant + productColor + product + size + balance
    alt variant не найден
        CS-->>C: 404 Variant not found
    else product inactive
        CS-->>C: 400 Product is inactive
    else variant inactive / quantity > 20
        CS-->>C: 400 (доменное исключение)
    else успех
        CS->>CS: cart.addItem(variant, quantity)
        CS->>CR: saveAndFlush(cart)
        CS->>CS: loadImages(productIds)
        CS-->>C: 201 CartItemResponse (imageUrl = /uploads/...)
    end
```

Особенности:
- Остаток **не проверяется** при добавлении/изменении: можно добавить больше,
  чем `availableQuantity`. Флаг `available` рассчитывается в `CartMapper`.
- `imageUrl` в корзине — `/uploads/{storageKey}`, в отличие от каталога.
- `totalPrice` включает недоступные позиции.
- Позиция ищется по `itemId` (`items[].id`), а не по `variantId`.

### 3.5 Оформление заказа — Planned / Not Implemented

В коде есть только `CreateOrderRequest`, `Order`, `OrderItem`, `OrderStatus`,
`OrderResponse`, `OrderItemResponse`, `UpdateOrderStatusRequest`.
`Order.addItem` и конструктор `OrderItem` закомментированы; контроллеров,
сервисов и репозиториев нет.

```mermaid
sequenceDiagram
    autonumber
    participant C as Customer
    participant OC as OrderController [PLANNED]
    participant OS as OrderService [PLANNED]
    participant CR as CartService [EXISTING]
    participant IS as InventoryReservationService [EXISTING]
    participant PS as PaymentService [PLANNED]
    participant DB as PostgreSQL

    Note over OC,PS: Компоненты [PLANNED] в коде отсутствуют
    C->>OC: POST /api/orders {addressId, phone}
    OC->>OS: checkout(userId, request)
    OS->>CR: getCart(userId)
    CR-->>OS: cart items
    OS->>IS: createReservation(orderId, variantId, qty, expiresAt)
    IS->>DB: reserve stock + INSERT inventory_reservations
    OS->>DB: INSERT orders + order_items (snapshots)
    OS->>PS: initPayment(order, amount)
    PS-->>C: redirect / payment link
    C->>PS: pay
    PS->>DB: payment SUCCEEDED, order PAID
    PS->>IS: consumeReservation (needs costPrice)
    PS->>DB: order PROCESSING / SALE movement
```

Пока сценарий не реализован, frontend не может вызвать checkout. Резерв товара
при оформлении не создаётся автоматически.

## 4. Административные сценарии

### 4.1 Создание товара с вариантами и изображениями (Implemented)

```mermaid
sequenceDiagram
    autonumber
    participant M as Manager/Admin
    participant PC as ProductController
    participant PS as ProductService
    participant CFS as CategoryRepository
    participant CR as ColorRepository
    participant SR as SizeRepository
    participant ISS as ImageStorageService
    participant PIS as ProductImageService
    participant PVS as ProductVariantService
    participant DB as PostgreSQL

    M->>PC: POST /api/admin/products (multipart: product + images)
    PC->>PS: createProduct(request, images)
    PS->>CFS: findById(categoryId)
    alt категория не найдена
        PS-->>M: 404 Category not found
    end
    PS->>PS: selectImages(images, commonImageIndexes)
    PS->>PIS: createImages(product, null, commonImages)
    PIS->>ISS: saveImage(file) → products/uuid.ext
    loop colors[]
        PS->>CR: findById(colorId)
        PS->>PS: ProductColor(product, color), addColor
        PS->>PIS: createImages(product, productColor, colorImages)
        PS->>PVS: createVariants(productColor, variants)
        PVS->>SR: findById(sizeId)
        PVS->>PVS: ProductVariant + InventoryBalance
        PVS->>DB: каскадное сохранение
    end
    PS->>DB: saveAndFlush(product)
    PS-->>M: 201 ProductResponse (url = storageKey)
```

Проверки и ошибки:
- Дубликат `colorId` в запросе → 400.
- Дубликат SKU в запросе/БД → 409 (`DuplicateSkuException`).
- Дубликат размера в цвете → 409 (`DuplicateProductVariantException`).
- Невалидное изображение → 400.
- > 10 изображений → `ProductImageLimitExceededException` (400, но проверка в
  `ProductImageService` может бросить `IllegalStateException` → 500 — см.
  отчёт о готовности).
- При ошибке транзакции загруженные файлы удаляются (обработка в
  `ProductImageService`/`ProductService`).

Ограничения админ-каталога:
- Списков категорий/цветов/размеров нет — id приходится брать из БД/ответов.
- `PUT /api/admin/products/{id}` не меняет `active`.
- Нет управления изображениями/цветами после создания.
- `GET .../variants` возвращает все варианты, а не только для указанного цвета.
- `PUT .../variants/{id}` для отсутствующего id даёт 500.

### 4.2 Склад: приход, резерв, продажа, истечение (Partially Implemented)

```mermaid
sequenceDiagram
    autonumber
    participant M as Manager/Admin
    participant IC as InventoryController
    participant IBS as InventoryBalanceService
    participant IRS as InventoryReservationService
    participant BR as InventoryBalanceRepository
    participant RR as InventoryReservationRepository
    participant MR as InventoryMovementRepository
    participant DB as PostgreSQL

    Note over M,DB: Приход
    M->>IC: POST /balances/{variantId}/receipt {quantity, reason}
    IC->>IBS: receive(variantId, request)
    IBS->>BR: findByVariantIdForUpdate(variantId) [FOR UPDATE]
    IBS->>DB: stock_quantity += quantity
    IBS->>MR: INSERT inventory_movements (RECEIPT)
    IBS-->>M: 200 InventoryBalanceResponse

    Note over M,DB: Резерв
    M->>IC: POST /reservations {variantId, orderId, quantity, expiresAt}
    IC->>IRS: createReservation(request)
    IRS->>BR: findByVariantIdForUpdate
    IRS->>DB: reserved_quantity += quantity (проверка available)
    IRS->>RR: INSERT inventory_reservations (ACTIVE)
    IRS-->>M: 201 InventoryReservationResponse

    Note over M,DB: Погашение (продажа)
    M->>IC: PUT /reservations/{id}/consumed {salePrice?}
    IC->>IRS: consumeReservation(id, request)
    IRS->>RR: findByIdForUpdate [FOR UPDATE]
    IRS->>BR: findByVariantIdForUpdate
    IRS->>DB: reservation CONSUMED; stock -= qty; reserved -= qty
    alt costPrice == null
        IRS-->>M: 500/400 (InventoryMovement требует costPrice)
    else costPrice задан
        IRS->>MR: INSERT inventory_movements (SALE, orderId, salePrice, costPrice)
        IRS-->>M: 204
    end

    Note over IRS: Каждые 60 c scheduler переводит просроченные ACTIVE → EXPIRED и возвращает reserved
```

Ключевые ограничения:
- `orderId` не проверяется на существование (FK отсутствует).
- `costPrice` нельзя задать через API → погашение на свежей БД невозможно.
- `GET /movements` падает из-за join `variant.product`.
- Повторный `release`/`consume` неактивного резерва → `IllegalStateException` → 500.

### 4.3 Аналитика (Partially Implemented)

- `GET /api/admin/analytics/financial` (ADMIN) — `REVENUE`/`GROSS_PROFIT` по
  `SALE`-движениям с `order_id IS NOT NULL`.
- `GET /api/admin/analytics/top-products` (MANAGER/ADMIN; `PROFIT` только ADMIN)
  — `SALES`/`PROFIT`, `page`, `size` (по умолчанию 3), `from`/`to`.
- `imageUrl` всегда `null`.
- Пока нет checkout/оплаты и не работает `consume`, данные аналитики пустые,
  если не созданы вручную.

## 5. Матрица «сценарий → состояние»

| Сценарий | Реализовано | Что мешает end-to-end |
|---|---|---|
| Регистрация → корзина | Да | Дубликат email → 500; профиль не сохраняется |
| Логин → корзина | Да | Нормализация email |
| Каталог → корзина | Да | URL изображений; нет проверки остатка |
| Checkout | Нет | Нет order API/service, нет адресов, закомментирован `Order.addItem` |
| Оплата | Нет | Нет интеграции, API, webhook |
| Доставка | Нет | Только модели/enum |
| Возврат | Нет | Только модели/enum |
| Склад: приход/списание/корректировка | Да | — |
| Склад: движения | Нет (падает) | Join `variant.product` |
| Склад: резерв → продажа | Частично | Нет `costPrice` API; нет заказов |
| Аналитика | Частично | Нет продаж; count для PROFIT неточен |

## 6. Связанные документы

- [USER_FLOWS.md](USER_FLOWS.md) — подробные пошаговые сценарии.
- [INVENTORY_AND_ORDER_LIFECYCLE.md](INVENTORY_AND_ORDER_LIFECYCLE.md) — состояния склада и заказа.
- [PAYMENT_AND_REFUNDS.md](PAYMENT_AND_REFUNDS.md) — план оплаты и возвратов.
- [API_DOCUMENTATION.md](API_DOCUMENTATION.md) — контракты endpoints.
