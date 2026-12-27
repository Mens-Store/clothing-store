# Inventory and Order Lifecycle — Mens Clothing Store backend

> Инварианты остатков, операции склада, жизненный цикл резерваций и заказов.
> Показывает, что реализовано в inventory, что существует только как модель
> заказа и где находятся критические разрывы.

## 1. Модель остатков

### Формула доступности

```
availableQuantity = stockQuantity - reservedQuantity
```

| Поле `InventoryBalance` | Смысл | По умолчанию |
|---|---|---|
| `stockQuantity` | Физический остаток на складе | 0 |
| `reservedQuantity` | Зарезервировано под заказы | 0 |
| `availableQuantity` | Вычисляемое: `stock - reserved` | 0 |
| `lowStockThreshold` | Порог низкого остатка | 3 |
| `costPrice` | Себестоимость для аналитики | `null` |
| `version` | Optimistic lock (`@Version`) | — |

Признак `lowStock` в `InventoryMapper`: `availableQuantity <= lowStockThreshold`.

### Инварианты (проверяются в `InventoryBalance`)

- `quantity > 0` для всех операций.
- `reservedQuantity >= 0`, `stockQuantity >= 0` (следует из проверок).
- `reservedQuantity <= stockQuantity` поддерживается операциями:
  - `reserve(q)`: требует `available >= q`, увеличивает `reserved`.
  - `writeOff(q)` / `adjustDecrease(q)`: требуют `available >= q`, уменьшают
    `stock` (нельзя списать зарезервированное).
  - `releaseReservation(q)`: требует `reserved >= q`, уменьшает `reserved`.
  - `consumeReservation(q)`: требует `reserved >= q` и `stock >= q`, уменьшает
    и `reserved`, и `stock`.
  - `receive(q)` / `adjustIncrease(q)`: увеличивают `stock`.
- `lowStockThreshold >= 0`.

> Инварианты живут только в Java-коде; в БД нет `CHECK`-ограничений
> (см. [DATABASE.md](DATABASE.md)).

## 2. Операции склада (Implemented)

Все изменяющие операции выполняются в транзакции и берут
`PESSIMISTIC_WRITE` на `InventoryBalance` (`findByVariantIdForUpdate`).

| Операция | Endpoint | Изменение | Тип движения |
|---|---|---|---|
| Приход | `POST /api/admin/inventory/balances/{variantId}/receipt` | `stock += q` | `RECEIPT` |
| Списание | `POST .../write-off` | `stock -= q` (проверка `available >= q`) | `WRITE_OFF` |
| Корректировка + | `POST .../adjustment` (`INCREASE`) | `stock += q` | `ADJUSTMENT_IN` |
| Корректировка − | `POST .../adjustment` (`DECREASE`) | `stock -= q` | `ADJUSTMENT_OUT` |
| Порог | `PATCH .../threshold` | `lowStockThreshold = t` | движение не создаётся |
| Резерв | `POST /api/admin/inventory/reservations` | `reserved += q` | не создаётся |
| Освобождение | `PATCH /api/admin/inventory/reservations/{id}/release` | `reserved -= q` | не создаётся |
| Погашение | `PUT /api/admin/inventory/reservations/{id}/consumed` | `reserved -= q`, `stock -= q` | `SALE` |
| Истечение | scheduler каждые 60 с | `reserved -= q`, статус `EXPIRED` | не создаётся |

### Движения (`inventory_movements`)

- `RECEIPT`, `WRITE_OFF`, `ADJUSTMENT_IN`, `ADJUSTMENT_OUT` создаются с
  `orderId = null`, `salePrice = variant.price`, `costPrice = balance.costPrice`.
- `SALE` создаётся при `consumeReservation`:
  - `salePrice = request.salePrice() != null ? request.salePrice() : variant.price`;
  - `costPrice = balance.getCostPrice()`;
  - `orderId = reservation.getOrderId()`.
- `InventoryMovement` для типа `SALE` **требует** непустые `salePrice > 0` и
  `costPrice >= 0`. Для остальных типов цены не обязательны.

### Критический разрыв: `costPrice`

- API не имеет endpoint/DTO для установки `InventoryBalance.costPrice`.
- На свежесозданном варианте `costPrice = null`.
- Поэтому `PUT .../reservations/{id}/consumed` на свежих данных падает:
  `InventoryMovement` бросает `IllegalArgumentException`
  (`"Cost price must be non-negative"`), а `consumeReservation` не является
  `@Transactional(noRollbackFor=...)` для этого случая.
- Следствие: продажа и аналитика (`SALE`-движения с `order_id`) недостижимы
  через API без ручного `UPDATE inventory_balances SET cost_price = ...`.

## 3. Жизненный цикл резервации (Implemented)

```mermaid
stateDiagram-v2
    [*] --> ACTIVE : createReservation()<br/>reserved += q
    ACTIVE --> CONSUMED : consumeReservation()<br/>expiresAt > now<br/>reserved -= q, stock -= q
    ACTIVE --> RELEASED : releaseReservation()<br/>reserved -= q
    ACTIVE --> EXPIRED : expire(now)<br/>scheduler или просрочка<br/>reserved -= q
    CONSUMED --> [*]
    RELEASED --> [*]
    EXPIRED --> [*]
```

Правила переходов (`InventoryReservation`):
- Создаётся только в статусе `ACTIVE`; `expiresAt` должно быть в будущем.
- `release()` и `expire()`/`consume()` требуют статус `ACTIVE`, иначе
  `IllegalStateException`.
- `expire(now)` требует, чтобы срок уже наступил (`expiresAt <= now`).
- `consume(now)` требует, чтобы срок ещё не истёк (`expiresAt > now`).

### Автоматическое истечение

- `@EnableScheduling` включён в `MensClothingStoreApplication`.
- `InventoryExpirationScheduler.expireReservations()` вызывается каждые 60 с
  (`@Scheduled(fixedDelay = 60_000)`).
- Алгоритм: найти id `ACTIVE` с `expiresAt <= now`, для каждого взять
  `FOR UPDATE` на резерв, повторно проверить статус/срок, взять `FOR UPDATE` на
  баланс, перевести в `EXPIRED` и вернуть `reserved`.
- Гонка с `consume`/`release` защищена повторной проверкой под блокировкой.

### Проблемы резерваций

| Проблема | Влияние |
|---|---|
| `orderId` — просто `Long` без FK и проверки существования | Можно зарезервировать под несуществующий заказ |
| Нет API установки `costPrice` | `consume` падает на свежих данных |
| `release`/`consume` по неактивному резерву → `IllegalStateException` → 500 | Не 409/400 |
| Нет endpoint ручного `expire` | Только scheduler |
| Нет идемпотентности `consume` | Повторный вызов даст 500 |
| Резервация не создаётся при checkout | Нет связи с заказами |

## 4. Жизненный цикл заказа (Partially Implemented — entity only)

`Order` и `OrderStatus` существуют, но контроллеров/сервисов/репозиториев нет.
Переходы ниже — фактические методы доменной модели, а не доступные HTTP-действия.

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT : new Order(user, orderNumber)
    PENDING_PAYMENT --> PENDING_PAYMENT : confirm()<br/>требует items не пуст
    PENDING_PAYMENT --> PAID : markAsPaid()
    PENDING_PAYMENT --> CANCELLED : cancel()
    PAID --> PROCESSING : startProcessing()
    PAID --> CANCELLED : cancel()
    PAID --> REFUNDED : markAsRefunded()
    PROCESSING --> SHIPPED : markAsShipped()
    PROCESSING --> CANCELLED : cancel()
    PROCESSING --> REFUNDED : markAsRefunded()
    SHIPPED --> DELIVERED : markAsDelivered()
    DELIVERED --> REFUNDED : markAsRefunded()
    CANCELLED --> [*]
    REFUNDED --> [*]
    DELIVERED --> [*]
```

Фактические правила `Order`:
- Начальный статус — `PENDING_PAYMENT`.
- `confirm()` — только из `PENDING_PAYMENT`, при непустом `items`; статус не
  меняется (фактически no-op).
- `markAsPaid()` — только из `PENDING_PAYMENT` → `PAID`.
- `startProcessing()` — только из `PAID` → `PROCESSING`.
- `markAsShipped()` — только из `PROCESSING` → `SHIPPED`.
- `markAsDelivered()` — только из `SHIPPED` → `DELIVERED`.
- `cancel()` — запрещён из `SHIPPED`, `DELIVERED`, `CANCELLED`, `REFUNDED`;
  разрешён из `PENDING_PAYMENT`, `PAID`, `PROCESSING`.
- `markAsRefunded()` — только из `PAID`, `PROCESSING`, `DELIVERED` → `REFUNDED`.
- `setDeliveryCost()` / `applyDiscount()` пересчитывают:
  `itemsTotal = sum(item.subtotal)`, `totalAmount = itemsTotal + deliveryCost - discount`;
  отрицательный итог запрещён.
- `items` — `@OneToMany(cascade=ALL, orphanRemoval=true)`.

### Что закомментировано / отсутствует

- `Order.addItem(ProductVariant, int)` — **закомментирован**.
- Конструктор `OrderItem(Order, ProductVariant, int)` — **закомментирован**.
- `OrderItem.changeQuantity()` есть, но создать позицию штатно нельзя.
- Нет `OrderRepository`, `OrderService`, `OrderController`.
- Нет связи checkout → резерв → заказ → платёж.
- `CreateOrderRequest`/`OrderResponse`/`UpdateOrderStatusRequest` — заготовки DTO.

### Snapshot-поля `OrderItem`

`productName`, `sku`, `colorName`, `sizeName`, `unitPrice`, `subtotal` —
purchase-time snapshot, чтобы заказ не зависел от будущих изменений каталога.

### Важные несоответствия модели заказа

- `Order` ссылается на `ProductVariant`, но `OrderItem` не имеет
  `@ManyToOne` на `Product`; productName хранится строкой — это корректный
  purchase-time snapshot.
- `Order` и `OrderResponse` согласованы: контакты/адрес берутся из связанного
  `Delivery`, статусы управляются методами `Order` (`markAsPaid`,
  `startProcessing`, `markAsShipped`, `markAsDelivered`, `markAsRefunded`,
  `cancel`).
- `orders`, `order_items`, `deliveries`, `payments`, `refunds` и таблицы
  возвратов создаются миграциями `V5`–`V7`; `V8` добавляет FK
  `inventory_movements.order_id` и `inventory_reservations.order_id` →
  `orders.id` (а также CHECK-ограничения и индексы).

## 5. Конкуренция и блокировки

| Операция | Блокировка | Порядок |
|---|---|---|
| `receive` / `writeOff` / `adjust` / `updateThreshold` | `InventoryBalance` FOR UPDATE | баланс |
| `createReservation` | `InventoryBalance` FOR UPDATE | баланс |
| `releaseReservation` | `InventoryReservation` FOR UPDATE → `InventoryBalance` FOR UPDATE | резерв → баланс |
| `consumeReservation` | `InventoryReservation` FOR UPDATE → `InventoryBalance` FOR UPDATE | резерв → баланс |
| `expireExpiredReservations` | `InventoryReservation` FOR UPDATE → `InventoryBalance` FOR UPDATE | резерв → баланс |

- `InventoryBalance` дополнительно имеет `@Version`, но основные изменяющие
  операции идут под pessimistic lock.
- Возможная точка внимания: `createReservation` блокирует только баланс, а
  `consume` — резерв, затем баланс. Цикла ожидания нет, так как `create` не
  берёт блокировку резерва. Но при появлении новых сценариев (например,
  массовая отмена заказа) порядок захвата блокировок нужно сохранять:
  **сначала резерв, потом баланс**.

## 6. Матрица статусов

| Возможность | Статус |
|---|---|
| Приход/списание/корректировка/порог | Implemented |
| Движения: запись | Implemented |
| Движения: чтение (`GET /movements`) | Implemented (join через `variant.productColor.product`, корректный `productName`) |
| Резервация: создание/список/release | Implemented (release идемпотентен для не-ACTIVE) |
| Резервация: consume | Implemented (`SALE`-движение допускает `null` costPrice; конфликты → 409) |
| Автоистечение резервов | Implemented (scheduler 60 с) |
| Заказ: доменная модель и переходы | Implemented |
| Checkout / связь с корзиной и складом | Implemented |
| Отмена заказа с освобождением резерва | Implemented (expiration и release идемпотентны) |
| Миграции таблиц | Implemented (`V1`–`V8` для всех таблиц; `ddl-auto: validate`) |

## 7. Рекомендации (кратко)

1. (Сделано) `InventoryMovementSearchDao` использует
   `variant.productColor.product`.
2. (Сделано) `InventoryMapper.toMovementResponse` берёт
   `variant.getProductColor().getProduct().getName()` для `productName`.
3. Открыто: API установки `costPrice` (PATCH balance или передача себестоимости
   в `receive`/`adjustment`) — требуется продуктовое решение.
4. (Сделано) Конфликты статусов резерва маппятся в 409 через
   `InventoryConflictException`; `release` идемпотентен, `consume` проверяет
   активность резерва.
5. (Сделано) Checkout создаёт заказ, резервы и платёж; интеграционные тесты
   покрывают reserve/consume/release/expire, гонки и checkout/refund.
6. (Сделано) FK `order_id` добавлены миграцией `V8` (`NOT VALID` для
   legacy-строк).

## 8. Связанные документы

- [BUSINESS_FLOWS.md](BUSINESS_FLOWS.md) — сценарии склада и заказов.
- [DATABASE.md](DATABASE.md) — таблицы и ограничения.
- [PAYMENT_AND_REFUNDS.md](PAYMENT_AND_REFUNDS.md) — оплата и возвраты.
- [BACKEND_READINESS_REPORT.md](BACKEND_READINESS_REPORT.md) — дефекты B2, B3 и др.
