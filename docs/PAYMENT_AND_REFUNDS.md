# Payment and Refunds — Mens Clothing Store backend

> Модель платежей и возвратов, фактические доменные переходы и план интеграции.
> Важно: на текущий момент платёжный и возвратный контуры **не реализованы**
> как API/сервисы — существуют только JPA-сущности, enum'ы и заготовки DTO.

## 1. Текущее состояние

| Компонент | Статус | Подтверждение |
|---|---|---|
| `Payment` entity | Partially Implemented | `payment/model/Payment.java` |
| `PaymentProvider` enum | Partially Implemented | `TBANK`, `YOOMONEY` |
| `PaymentStatus` enum | Partially Implemented | `PENDING`, `SUCCEEDED`, `FAILED`, `CANCELLED`, `REFUNDED` |
| `Payment` API / service / repository | Not Implemented | Каталоги `payment/controller`, `payment/service`, `payment/integration`, `payment/dto` пусты |
| Платёжная интеграция (адаптеры, webhook) | Not Implemented | Кода нет |
| `ReturnRequest` / `ReturnItem` | Partially Implemented | `order/model/ReturnRequest.java`, `ReturnItem.java` |
| `ReturnStatus` enum | Partially Implemented | `REQUESTED`, `UNDER_REVIEW`, `REJECTED`, `APPROVED`, `RECEIVED`, `REFUNDED` |
| Возвраты: API / service / repository | Not Implemented | Каталогов нет |
| Refund-операции / refund-таблица | Not Implemented | Нет сущности возврата денег |
| Checkout / заказы | Not Implemented | Нет API заказов |

### Ключевое следствие

Сейчас нельзя:
- создать платёж;
- получить статус платежа;
- обработать callback/webhook провайдера;
- вернуть деньги;
- создать заявку на возврат;
- привязать платёж к заказу через API (заказов тоже нет).

Frontend должен скрывать/заглушать оплату и возвраты до реализации backend —
см. [FRONTEND_INTEGRATION_GUIDE.md](FRONTEND_INTEGRATION_GUIDE.md).

## 2. Модель `Payment`

| Поле | Тип | Примечание |
|---|---|---|
| `id` | `Long` | PK |
| `order` | `Order` (ManyToOne, LAZY) | NOT NULL, FK `order_id` |
| `provider` | `PaymentProvider` | `TBANK` / `YOOMONEY` |
| `externalPaymentId` | `String(150)` | nullable, назначается один раз |
| `amount` | `BigDecimal(12,2)` | > 0 |
| `status` | `PaymentStatus` | по умолчанию `PENDING` |
| `createdAt` | `LocalDateTime` | `@PrePersist` |
| `paidAt` | `LocalDateTime` | nullable, ставится при успехе |
| `version` | `Long` | `@Version` |

Особенности конструктора/методов:
- `Payment(order, provider, amount)` проверяет non-null order/provider и
  `amount > 0`.
- `assignExternalPaymentId(id)` — только непустой и только один раз.
- `markAsSucceeded()` — только из `PENDING`; ставит `SUCCEEDED` и `paidAt=now()`.
- `markAsFailed()` — только из `PENDING`.
- `cancel()` — только из `PENDING`.
- `markAsRefunded()` — только из `SUCCEEDED`.

### Жизненный цикл платежа (доменные переходы)

```mermaid
stateDiagram-v2
    [*] --> PENDING : new Payment(order, provider, amount)
    PENDING --> SUCCEEDED : markAsSucceeded()<br/>paidAt = now()
    PENDING --> FAILED : markAsFailed()
    PENDING --> CANCELLED : cancel()
    SUCCEEDED --> REFUNDED : markAsRefunded()
    FAILED --> [*]
    CANCELLED --> [*]
    REFUNDED --> [*]
```

> Переходы существуют только как методы сущности. HTTP-эндпоинтов и сервисов,
> которые их вызывают, нет.

## 3. Модель возвратов

### `ReturnRequest`

| Поле | Тип | Примечание |
|---|---|---|
| `id` | `Long` | PK |
| `order` | `Order` (ManyToOne) | NOT NULL |
| `user` | `Users` (ManyToOne) | NOT NULL |
| `status` | `ReturnStatus` | NOT NULL |
| `reason` | `String` | NOT NULL |
| `createdAt` | `LocalDateTime` | NOT NULL |
| `updatedAt` | `LocalDateTime` | NOT NULL |
| `items` | `List<ReturnItem>` | cascade ALL, orphanRemoval |

### `ReturnItem`

| Поле | Тип | Примечание |
|---|---|---|
| `id` | `Long` | PK |
| `returnRequest` | `ReturnRequest` (ManyToOne) | NOT NULL |
| `orderItem` | `OrderItem` (ManyToOne) | NOT NULL |
| `quantity` | `Integer` | NOT NULL |

### `ReturnStatus`

```
REQUESTED → UNDER_REVIEW → REJECTED
                        → APPROVED → RECEIVED → REFUNDED
```

Важно: в коде **нет** методов смены статуса, lifecycle-колбэков и проверок
инвариантов у `ReturnRequest`/`ReturnItem`. Это заготовка модели; порядок
переходов выше — целевой, а не подтверждённый реализацией.

### Refund (возврат денег)

Отдельной сущности `Refund` нет. `PaymentStatus.REFUNDED` и
`ReturnStatus.REFUNDED` существуют как статусы, но:
- нет полей «сумма возврата», «дата возврата», «внешний refund id»;
- нет сервиса, который связывает `ReturnRequest` → `Payment.markAsRefunded()`;
- нет partial refund и истории нескольких возвратов по одному платежу.

## 4. Целевой сценарий оплаты (Planned)

Диаграмма ниже описывает **планируемый** поток. Компоненты с пометкой
`[PLANNED]` в коде отсутствуют.

```mermaid
sequenceDiagram
    autonumber
    participant C as Customer
    participant OC as OrderController [PLANNED]
    participant OS as OrderService [PLANNED]
    participant IS as InventoryReservationService [EXISTING]
    participant PS as PaymentService [PLANNED]
    participant PA as PaymentAdapter [PLANNED]
    participant PP as Payment Provider (TBANK/YOOMONEY)
    participant DB as PostgreSQL

    C->>OC: POST /api/orders (checkout)
    OC->>OS: checkout(userId, request)
    OS->>IS: createReservation(orderId, variantId, qty, expiresAt)
    IS->>DB: reserve stock (ACTIVE)
    OS->>DB: INSERT order (PENDING_PAYMENT) + items (snapshots)
    OS->>PS: initiatePayment(order)
    PS->>DB: INSERT payment (PENDING, provider, amount)
    PS->>PA: createPayment(order, amount, idempotencyKey)
    PA->>PP: API create payment
    PP-->>PA: externalPaymentId + paymentUrl
    PA-->>PS: externalPaymentId + paymentUrl
    PS->>DB: assignExternalPaymentId(...)
    PS-->>C: 201 {paymentUrl / redirect}

    C->>PP: оплата на стороне провайдера
    PP->>PA: webhook/callback (подписанный)
    PA->>PA: verify signature + идемпотентность
    PA->>PS: handleCallback(payload)
    PS->>DB: payment SUCCEEDED (paidAt)
    PS->>OS: markOrderPaid(order)
    OS->>DB: order PAID
    OS->>IS: consumeReservation(reservationId, salePrice)
    IS->>DB: reservation CONSUMED, stock -= qty, SALE movement
    Note over IS,DB: требуется costPrice (см. INVENTORY_AND_ORDER_LIFECYCLE.md)
    PS-->>C: редирект на success/cancel URL
```

### Целевой сценарий возврата (Planned)

```mermaid
sequenceDiagram
    autonumber
    participant C as Customer
    participant RS as ReturnController [PLANNED]
    participant RSS as ReturnService [PLANNED]
    participant IS as InventoryService [EXISTING]
    participant PS as PaymentService [PLANNED]
    participant PA as PaymentAdapter [PLANNED]
    participant PP as Payment Provider
    participant DB as PostgreSQL

    C->>RS: POST /api/returns {orderItemId, quantity, reason}
    RS->>RSS: createReturn(userId, request)
    RSS->>DB: INSERT return_request (REQUESTED) + return_items
    Note over RSS: Проверка: позиция принадлежит заказу, qty <= куплено, заказ доставлен
    RSS->>DB: status UNDER_REVIEW
    alt отклонён
        RSS->>DB: status REJECTED
    else одобрен
        RSS->>DB: status APPROVED
        C->>RS: вернуть товар (поступление на склад)
        RSS->>IS: принять возврат (RETURN movement, stock += qty)
        RSS->>DB: status RECEIVED
        RSS->>PS: refund(payment, amount)
        PS->>PA: refund(externalPaymentId, amount, idempotencyKey)
        PA->>PP: API refund
        PP-->>PA: refund id / SUCCEEDED
        PA-->>PS: success
        PS->>DB: payment REFUNDED
        RSS->>DB: return_request REFUNDED
    end
```

## 5. Что потребуется спроектировать и реализовать

### 5.1 Доменная модель

- `Payment`:
  - валюта (сейчас поля нет — нужно решить, хранить ли `currency` и в каких
    единицах; для российских провайдеров обычно RUB, но это решение, а не факт);
  - уникальность `externalPaymentId` (сейчас только колонка без unique);
  - связь с попытками оплаты (несколько `Payment` на заказ? сейчас ManyToOne).
- `Refund` (или поля в `Payment`):
  - `amount`, `status`, `externalRefundId`, `createdAt`, `completedAt`, `reason`;
  - поддержка частичных возвратов и нескольких возвратов.
- `ReturnRequest`:
  - доменные методы переходов и инварианты;
  - проверка, что возвращаемые позиции принадлежат заказу и не превышают
    купленное количество;
  - аудит.

### 5.2 Прикладной слой

- `PaymentService` / `ReturnService` с транзакционными границами.
- `PaymentAdapter` (порт) + реализации `TbankPaymentAdapter`,
  `YoomoneyPaymentAdapter`.
- Обработчик webhook с проверкой подписи и идемпотентностью.
- Синхронизация статусов `Payment` ↔ `Order` ↔ `InventoryReservation`.

### 5.3 Интеграционные требования

| Требование | Зачем |
|---|---|
| Идемпотентный ключ создания платежа и возврата | Защита от дублей при ретраях |
| Проверка подписи webhook | Защита от поддельных уведомлений |
| Идемпотентная обработка webhook (по `externalPaymentId` + статусу) | Повторные доставки не ломают состояние |
| Таймауты и retry с backoff для исходящих вызовов | Устойчивость к сбоям провайдера |
| Сохранение сырого payload/логов (без секретов) | Разбор инцидентов и сверка |
| Сверка (reconciliation) с провайдером | Потерянные webhook'и |
| Секреты провайдеров только из env/секрет-хранилища | Безопасность |
| Возврат денег только после `RETURNED/RECEIVED` и решения | Бизнес-инвариант |
| Отдельный статус/причина отказа | UX и аналитика |

### 5.4 Безопасность

- Webhook endpoint должен быть публичным по сети, но защищён подписью;
  нельзя доверять телу запроса без проверки.
- Суммы и статусы никогда не принимаются от клиента как истина — только
  сверяются с провайдером.
- Секреты (`TBANK_*`, `YOOMONEY_*`) не хранить в репозитории; в `pom.xml` и
  `application*.yml` сейчас нет никаких настроек провайдеров — это подтверждает,
  что интеграция не начата.

## 6. Риски текущей заготовки

| # | Риск | Уровень |
|---|---|---|
| P1 | `PaymentStatus.REFUNDED` без сущности refund и без суммы возврата | High (при реализации) |
| P2 | `externalPaymentId` не уникален на уровне БД | Medium |
| P3 | Нет валюты платежа | Medium |
| P4 | `ReturnRequest` без инвариантов и переходов | High (при реализации) |
| P5 | Нет идемпотентности и webhook-контура | High (при реализации) |
| P6 | Нет связи `ReturnRequest` → `Payment` | High (при реализации) |
| P7 | `PaymentMarkAsRefunded` только из `SUCCEEDED`; частичные возвраты не поддержаны | Medium |
| P8 | Заказы не реализованы, поэтому платёж некуда привязать | Blocker |

## 7. Матрица статусов

| Возможность | Статус |
|---|---|
| Entity/enum платежа | Partially Implemented |
| Доменные переходы `Payment` | Partially Implemented (методы есть, не вызываются) |
| Entity/enum возврата | Partially Implemented |
| Платёжный API | Not Implemented |
| Webhook-обработка | Not Implemented |
| Интеграции TBANK/YOOMONEY | Not Implemented (только enum) |
| Refund API и модель | Not Implemented |
| Сверка/идемпотентность | Not Implemented |

## 8. Связанные документы

- [INVENTORY_AND_ORDER_LIFECYCLE.md](INVENTORY_AND_ORDER_LIFECYCLE.md) — заказ и резервы.
- [DATABASE.md](DATABASE.md) — таблицы `payments`, `return_requests`, `return_items`.
- [ROADMAP.md](ROADMAP.md) — этапы внедрения оплаты и возвратов.
- [USER_FLOWS.md](USER_FLOWS.md) — Flow 11, 12.
