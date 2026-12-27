# Checkout and Payments

This document describes the checkout and payment flow of the store: domain
model, lifecycles, transaction boundaries, idempotency, REST API and the
points where a real payment provider can be plugged in.

## 1. Architecture overview

The feature follows the existing modular monolith layout:

| Module | Package | Responsibility |
| --- | --- | --- |
| Order | `order` | Order aggregate, order items and delivery snapshot, order queries |
| Payment | `payment` | Payment and refund aggregates, provider adapter (`PaymentGateway`), payment orchestration |
| Inventory | `inventory` | Existing stock reservation/consumption/release (reused, not rewritten) |
| Cart | `cart` | Existing cart; cleared inside the order-creation transaction |
| Delivery | `delivery` | Existing `Delivery` entity used as an immutable purchase-time snapshot |

Key classes:

- `CheckoutService` - facade for `POST /api/checkout`. It has **no**
  `@Transactional` on purpose: it coordinates short DB transactions and the
  external gateway call between them.
- `OrderService` - transactional order creation, validation, checkout
  idempotency lookup and read queries. Also owns the delivery snapshot.
- `PaymentFlowService` - payment orchestration (create session, process a
  provider status update). No `@Transactional`.
- `RefundService` - refund orchestration (reserve amount, call gateway, store
  result, retry PENDING refunds with the same idempotency key). No
  `@Transactional`.
- `RefundReconciliationScheduler` - periodically calls
  `RefundService.recoverPendingRefund(...)` for every `PENDING` refund
  (`app.payment.refund-reconciliation-ms`, default 60s).
- `PaymentService` - transactional payment/refund state transitions. Never
  calls a gateway.
- `OrderExpirationService` / `OrderExpirationScheduler` - expire unpaid orders
  using the existing `@EnableScheduling` infrastructure.
- `OrderMapper`, `PaymentMapper` - entity-to-DTO mapping performed inside the
  service transaction so lazy associations are never accessed outside a
  session.

### Transaction boundary rule

External calls must never run inside a database transaction. Every flow is
split into:

1. **Short DB transaction** - reserve/validate state and commit.
2. **Gateway call** - outside any transaction.
3. **Short DB transaction** - persist the gateway result or compensate.

An exception in the gateway does not roll back an already committed order,
reservation or captured payment; compensating actions are explicit and stored
as ordinary state transitions (`FAILED`, `CANCELLED`, refund records).

### Lock ordering

All flows that lock both an order and a payment lock them in the order
**Order -> Payment -> Refund**:

- `PaymentService.applyProviderResult` - order, payment.
- `PaymentService.failGatewayCreation` - order, payment.
- `PaymentService.completeRefund` - order, payment, refund.
- `OrderExpirationService.expireOrder` - order, then payment rows.

This prevents deadlocks between webhook confirmation, order expiration and
refund processing.

## 2. Domain model

### Order

`Order` is the aggregate root. It stores:

- `orderNumber` - unique, human-readable (`ORD-yyyyMMddHHmmss-XXXXXXXX`).
- `user` - owner, always taken from the authenticated principal.
- `status` - `OrderStatus`.
- `items` (`OrderItem`) - purchase-time snapshots of product name, SKU,
  colour, size, unit price, quantity and subtotal. Prices are read from
  `ProductVariant` at checkout and never from the request.
- `delivery` - one-to-one `Delivery` snapshot (recipient, address or pickup
  point, delivery cost). The order does not reference a mutable user address.
- totals: `itemsTotal`, `deliveryCost`, `discount`, `totalAmount`.
- `paymentExpiresAt` - end of the payment window (same as reservation expiry).
- `checkoutKey` - optional idempotency key, unique per user
  (`(user_id, checkout_key)`).

Order items have no public mutators and no repository of their own; they can
only be created through `Order.addItem(...)` during `PENDING_PAYMENT`.

### Delivery snapshot

`DeliveryDetailsRequest` contains `recipientName`, `recipientPhone`,
`provider`, `method`, `country`, `region`, `city`, `postalCode` and either:

- `COURIER`: `street`, `house`, optional `apartment`; or
- `PICKUP_POINT`: `pickupPointCode`, `pickupPointName`,
  `pickupPointAddress`, `latitude`, `longitude`.

The snapshot is stored in the existing `Delivery` entity. Changing a user's
address later or editing catalog data never changes a placed order.

### Payment and Refund

`Payment` stores:

- `order` (many-to-one), `provider`, `externalPaymentId` (unique),
  `amount`, `currency`, `status`, `paymentUrl`.
- `idempotencyKey` (unique), `refundedAmount`, timestamps (`createdAt`,
  `updatedAt`, `paidAt`, `refundedAt`).
- `@Version` for optimistic locking in addition to pessimistic locks.

`Refund` stores the payment, amount, currency, status, external refund ID
(unique), its own unique `idempotencyKey` and timestamps.

Order and payment statuses are independent state machines and are never mixed
in one service method.

## 3. Lifecycles

### OrderStatus

```text
PENDING_PAYMENT --(payment succeeded + reservations valid)--> PAID
PENDING_PAYMENT --(expiry / failure / late capture conflict)--> CANCELLED
PAID --> PROCESSING --> SHIPPED --> DELIVERED
PAID / PROCESSING / SHIPPED / DELIVERED --(full refund)--> REFUNDED
```

A late capture on a `CANCELLED` order does not change the order status back:
the order stays `CANCELLED` and the captured payment is refunded automatically.

Transitions are enforced by rich methods on `Order`:

- `markAsPaid()` only from `PENDING_PAYMENT` and only with items.
- `cancel()` only from `PENDING_PAYMENT`.
- `markAsRefunded()` only from `PAID`, `PROCESSING`, `SHIPPED`, `DELIVERED`.
- `isPaymentExpired(now)` is true only while status is `PENDING_PAYMENT` and
  `paymentExpiresAt <= now`.

A `CANCELLED` order is never moved back to `PAID`. A late provider capture for
a cancelled or expired order is compensated with a refund (see section 6).

### PaymentStatus

```text
PENDING --> SUCCEEDED --> PARTIALLY_REFUNDED --> REFUNDED
PENDING --> FAILED
PENDING --> CANCELLED
SUCCEEDED/PARTIALLY_REFUNDED --> PARTIALLY_REFUNDED/SUCCEEDED (failed refund reverted)
```

- `markAsSucceeded()` is allowed strictly from `PENDING` (`paidAt` is set).
- `markAsSucceededLate()` is used when the provider captured money after the
  local payment was already `FAILED` or `CANCELLED`; the payment becomes
  `SUCCEEDED` and must be refunded.
- `registerRefund(amount, now)` reserves the amount out of the refundable sum
  and moves to `PARTIALLY_REFUNDED` or `REFUNDED`.
- `revertRefund(amount)` is called only when the provider rejects a refund.

### RefundStatus

`PENDING -> SUCCEEDED` or `PENDING -> FAILED`.

### InventoryReservation lifecycle

The checkout flow reuses the existing `InventoryReservationService` and
`InventoryBalance` pessimistic locking:

- `ACTIVE` - created per order item with expiry equal to
  `Order.paymentExpiresAt`.
- `ACTIVE -> CONSUMED` (`consumeReservation`) - when payment is confirmed;
  `stockQuantity` decreases and an `InventoryMovement(SALE)` is written.
- `ACTIVE -> RELEASED` (`releaseReservation`) - when the order is cancelled
  or expires; `reservedQuantity` decreases.
- `ACTIVE -> EXPIRED` - existing scheduler for reservations whose own expiry
  passed.
- A consumed, released or expired reservation cannot be consumed/released
  again (`InventoryReservation` throws on invalid transitions).
- `InventoryReservationService` locks the `InventoryBalance` row and refreshes
  it under the lock (`entityManager.refresh(..., PESSIMISTIC_WRITE)`), because
  the cart query may have loaded the same balance into the persistence context
  before checkout. The reservation/consumption decision is therefore made on
  the latest committed `reservedQuantity`/`stockQuantity`.

Because every operation locks the balance row and validates its status,
parallel checkouts cannot reserve more than available stock, and a duplicate
payment notification cannot consume stock twice.

## 4. Checkout sequence

```mermaid
sequenceDiagram
    participant C as Client
    participant CC as CheckoutController
    participant CS as CheckoutService
    participant OS as OrderService (TX)
    participant RS as InventoryReservationService (TX)
    participant PF as PaymentFlowService
    participant PS as PaymentService (TX)
    participant GW as PaymentGateway

    C->>CC: POST /api/checkout (Idempotency-Key, delivery)
    CC->>CS: checkout(userId, request, key)
    CS->>OS: createPendingOrder(userId, request, key)
    Note over OS: validate user, cart not empty,<br/>variant/product active, price > 0,<br/>available stock; snapshot prices
    OS->>OS: save Order + OrderItems + Delivery
    OS->>RS: createReservation(variantId, orderId, qty, expiresAt)
    RS-->>OS: reservation ACTIVE
    OS->>OS: clear cart
    OS-->>CS: OrderCreationResult(orderId, created=true)
    CS->>PF: initiatePayment(orderId, key)
    PF->>PS: createOrGetPendingPayment(orderId, key)
    PS-->>PF: PaymentAttempt (PENDING, no external id)
    PF->>GW: createPayment(GatewayPaymentRequest)
    GW-->>PF: GatewayPayment(externalPaymentId, paymentUrl, PENDING)
    PF->>PS: attachGatewayDetails(paymentId, externalId, paymentUrl)
    PS-->>PF: committed PENDING payment
    PF-->>CS: PaymentResponse
    CS->>OS: getOwnedOrder(userId, orderId)
    CS-->>CC: CheckoutResponse(order, payment)
    CC-->>C: 201 Created
```

If `Idempotency-Key` is repeated by the same user:

1. `OrderService` first looks up `(user_id, checkout_key)`. If the order
   exists, checkout returns it and the latest payment (or starts a payment if
   the previous attempt crashed before creating one).
2. A concurrent duplicate that hits the unique constraint throws
   `DataIntegrityViolationException`; `CheckoutService` catches it and reads
   the existing order for the same key.

Validation failures roll back the short order transaction, so no order,
reservation or cart change is persisted:

- missing/empty cart -> `409 Conflict` (`EmptyCartException`);
- inactive product/variant or missing attributes -> `409 Conflict`
  (`ProductUnavailableException`);
- insufficient available stock -> `409 Conflict` (`InsufficientStockException`),
  including a race detected by the locked reservation step.

The client never supplies prices, totals, `userId` or stock quantities.

### Gateway creation failure

If `gateway.createPayment(...)` throws, returns no external ID, or the
configured provider does not match the active gateway:

1. `PaymentFlowService` calls `PaymentService.failGatewayCreation(paymentId)`
   in a new transaction.
2. The payment is marked `FAILED`, the unpaid order is cancelled, the delivery
   snapshot is cancelled and active reservations are released.
3. The client receives `502 Bad Gateway` (`PaymentGatewayException`).

A retry uses `POST /api/orders/{orderId}/payments` with a **new**
`Idempotency-Key` (or without a key): the order is already `CANCELLED`, so the
retry is rejected with `409 Conflict`; the user must create a new order from a
non-empty cart. An existing `PENDING` payment is reused if the same key is
sent again.

## 5. Payment confirmation (webhook)

Provider status updates enter through `PaymentFlowService.handleProviderStatusUpdate(externalPaymentId)`:

1. `gateway.getPaymentStatus(externalPaymentId)` - called outside a
   transaction.
2. `PaymentService.applyProviderResult(externalPaymentId, gatewayPayment)` -
   in one transaction:
   - lock Order -> Payment;
   - verify provider amount and currency match the local payment
     (`PaymentVerificationException`, `409`);
   - transition according to provider status.

Outcomes (`ConfirmationOutcome`):

| Provider status | Local result |
| --- | --- |
| `PENDING` | unchanged, `PENDING` |
| `FAILED` / `CANCELLED` | `PENDING -> FAILED`; order stays `PENDING_PAYMENT` |
| `SUCCEEDED`, order payable and reservations valid | `CONFIRMED`: payment `SUCCEEDED`, order `PAID`, reservations consumed |
| `SUCCEEDED`, already captured | `ALREADY_CONFIRMED`: no-op (duplicate webhook is idempotent) |
| `SUCCEEDED`, order cancelled/expired or reservations released/expired/mismatched | `REFUND_REQUIRED`: payment `markAsSucceededLate()`, pending order cancelled and reservations released, then automatic full refund |

Duplicate delivery of the same success notification does not consume stock
twice: `applySuccess` checks `payment.isSucceeded()` first and returns
`ALREADY_CONFIRMED`. The `PaymentService.applyProviderResult` transaction also
guards against a stale failure notification after capture.

`REFUND_REQUIRED` is handled by `PaymentFlowService` outside that transaction:
it calls `RefundService.refundPayment(paymentId, amount, "late-refund-" + externalPaymentId)`.
The idempotency key makes repeated late webhooks safe.

> In production only a verified provider webhook (signature/IP/allowlist
> validation per provider) may call `handleProviderStatusUpdate`. A frontend
> redirect must never confirm a payment. A real webhook controller with
> signature verification is intentionally not implemented yet - see section 10.

## 6. Order expiration and cancellation

Unpaid orders are expired by `OrderExpirationScheduler`:

- `@Scheduled(fixedDelayString = "${app.payment.expiration-check-ms:60000}")`.
- `OrderExpirationService.findExpiredOrderIds(now)` selects ids of
  `PENDING_PAYMENT` orders with `payment_expires_at <= now`.
- `expireOrder(orderId, now)` runs one transaction per order:
  lock order, re-check expiry, `order.cancel()`, cancel delivery, release all
  `ACTIVE` reservations for the order, cancel all `PENDING` payments.

If the existing `InventoryExpirationScheduler` releases a reservation first,
`releaseReservation` throws and the expiration transaction rolls back; the
order stays `PENDING_PAYMENT` and is retried on the next scheduler tick.
Starting a payment for an expired order returns `409 Conflict`.

A payment captured by the provider after expiration (late webhook) goes
through the `REFUND_REQUIRED` path above: the `CANCELLED` order is never
revived, and the money is refunded.

## 7. Refunds

Refunds are admin-only (`ROLE_ADMIN`) via `POST /api/admin/orders/{orderId}/refund`
with a mandatory `Idempotency-Key` header.

Sequence:

```mermaid
sequenceDiagram
    participant A as Admin
    participant RC as AdminOrderController
    participant RS as RefundService
    participant PS as PaymentService (TX)
    participant GW as PaymentGateway

    A->>RC: POST /api/admin/orders/{id}/refund (Idempotency-Key, amount)
    RC->>RS: refundOrder(orderId, amount, key)
    RS->>PS: findRefundablePaymentId(orderId)
    PS-->>RS: paymentId
    RS->>PS: reserveRefund(paymentId, amount, key) [TX]
    Note over PS: lock payment, check key,<br/>check SUCCEEDED/PARTIALLY_REFUNDED,<br/>check remaining amount,<br/>registerRefund() reserves amount
    PS-->>RS: RefundBooking(refundId, existing=false)
    RS->>PS: getRefundGatewayData(refundId)
    PS-->>RS: externalPaymentId, amount, currency, key
    RS->>GW: refund(GatewayRefundRequest)
    GW-->>RS: GatewayRefund(externalRefundId, SUCCEEDED)
    RS->>PS: completeRefund(refundId, externalRefundId) [TX]
    Note over PS: lock Order -> Payment -> Refund,<br/>refund SUCCEEDED,<br/>full refund -> Order REFUNDED
    PS-->>RS: done
    RS->>PS: getRefundResponse(refundId)
    RS-->>RC: RefundResponse
    RC-->>A: 201 Created
```

- Partial and full refunds are supported; cumulative refunds cannot exceed the
  captured amount.
- The amount is reserved in `Payment.refundedAmount` **before** the gateway
  call, so two concurrent refunds cannot over-refund.
- Repeating the same `Idempotency-Key` with the same payment and amount
  returns the existing refund without calling the gateway again. Reusing a
  key for a different payment or amount returns `409 Conflict`.
- Gateway rejection/failure marks the refund `FAILED` and reverts the reserved
  amount in a new transaction (`failRefund`). No ordinary DB rollback can undo
  an already executed external financial operation.
- A failed external capture on a cancelled order triggers an automatic full
  refund (`late-refund-<externalPaymentId>`).
- Auto-refund failures are not retried yet (see limitations).

## 8. Idempotency and concurrency summary

| Operation | Mechanism |
| --- | --- |
| Checkout | `Idempotency-Key` header -> `Order.checkoutKey`; unique `(user_id, checkout_key)`; race caught by `DataIntegrityViolationException`; repeat returns existing order + latest payment |
| Order number | `OrderNumberGenerator` (`ORD-yyyyMMddHHmmss-8 hex chars`) + unique `order_number` |
| Payment creation | `Payment.idempotencyKey` unique; same key returns existing payment; existing `PENDING` payment is reused; default key `orderNumber-pay-N` |
| Provider capture | Duplicate notification returns `ALREADY_CONFIRMED`; inventory consumed once |
| Order cancellation | `Order.cancel()` only from `PENDING_PAYMENT`; reservation release guarded by `ACTIVE` status; idempotent re-check after lock |
| Refund | `Refund.idempotencyKey` unique; amount reserved before gateway call; repeat returns existing refund |
| Late capture after cancel/expiry | `markAsSucceededLate()` + automatic full refund with `late-refund-<externalId>` key |
| DB-level protection | Unique constraints in `V5__create_orders_and_delivery_tables.sql` (`orders`, `deliveries`) and `V6__create_payments_and_refunds_tables.sql` (`payments`, `refunds`); `@Version` on Order, Delivery, Payment, Refund + pessimistic locks for state transitions |

## 9. REST API

All endpoints return the project's `ApiErrorResponse` JSON on errors.
Authentication is the existing JWT Bearer token; the user is always taken from
`UserPrincipal`, never from the body.

### POST `/api/checkout`

- Auth: authenticated user.
- Headers: optional `Idempotency-Key` (max 100 chars).
- Body (`CreateOrderRequest`):

```json
{
  "delivery": {
    "recipientName": "Ivan Petrov",
    "recipientPhone": "+79991234567",
    "provider": "CDEK",
    "method": "COURIER",
    "country": "Russia",
    "region": "Moscow",
    "city": "Moscow",
    "postalCode": "101000",
    "street": "Tverskaya",
    "house": "1",
    "apartment": "10"
  }
}
```

For `PICKUP_POINT` send `pickupPointCode`, `pickupPointName`,
`pickupPointAddress`, `latitude`, `longitude` instead of street fields.

- `201 Created` - `CheckoutResponse { order: OrderResponse, payment: PaymentResponse }`.
- `400` - validation error / malformed body.
- `401` - anonymous.
- `404` - cart not found.
- `409` - empty cart, inactive product/variant, insufficient stock, expired
  payment window, order not awaiting payment.
- `502` - payment provider failure (the order is cancelled and stock released).

### GET `/api/orders?page=0&size=20`

Current user's orders, newest first, returned as `PagedModel<OrderResponse>`
(`content`, `page`). `401` when anonymous.

### GET `/api/orders/{orderId}`

`200` with `OrderResponse` if the order belongs to the current user; `404`
otherwise (foreign orders are indistinguishable from missing ones - IDOR
protection).

### GET `/api/orders/{orderId}/payment`

Latest `PaymentResponse` for the owned order. `404` for a foreign/missing order
or when no payment exists.

### POST `/api/orders/{orderId}/payments`

Starts or resumes a payment for an owned order awaiting payment.

- Headers: optional `Idempotency-Key`.
- `200` with `PaymentResponse` (including `paymentUrl`).
- `404` - order not owned / missing.
- `409` - order not awaiting payment or payment window expired.
- `502` - provider creation failure (payment `FAILED`, order cancelled).

### POST `/api/admin/orders/{orderId}/refund`

- Auth: `ROLE_ADMIN` only (`401` anonymous, `403` customer/manager).
- Headers: required `Idempotency-Key`.
- Body: `{ "amount": 500.00 }` (positive, max 2 decimal places).
- `201 Created` - `RefundResponse`.
- `400` - missing key / invalid amount.
- `404` - order or refundable payment missing.
- `409` - payment is not refundable or amount exceeds the remaining sum.
- `502` - provider rejected or failed the refund.

### POST `/api/dev/payments/{externalPaymentId}/simulate` (dev/test only)

Registered only when the `prod` profile is not active
(`DevPaymentController` and `FakePaymentGateway` are `@Profile("!prod")`).
In production neither the controller nor the fake gateway bean exists; the
`@Profile("prod")` `UnconfiguredPaymentGateway` fails closed with `502` for
payment operations until a real adapter is configured.

- Body: `{ "outcome": "SUCCESS" }` or `{ "outcome": "FAILURE" }`.
- Calls `FakePaymentGateway.simulateOutcome(...)` (`PENDING -> SUCCEEDED/FAILED`)
  and then `PaymentFlowService.handleProviderStatusUpdate(externalId)`.
- `200` with the updated `PaymentResponse`.
- `400` - missing/unknown outcome.
- `404` - unknown external payment id.
- `409` - payment is already final.

## 10. PaymentGateway contract

`com.example.mens_clothing_store.payment.gateway.PaymentGateway`:

```java
public interface PaymentGateway {
    PaymentProvider provider();
    GatewayPayment createPayment(GatewayPaymentRequest request);
    GatewayPayment getPaymentStatus(String externalPaymentId);
    GatewayRefund refund(GatewayRefundRequest request);
}
```

Internal DTOs (no provider SDK types leak into the domain):

- `GatewayPaymentRequest(idempotencyKey, orderId, orderNumber, amount, currency, description)`
- `GatewayPayment(externalPaymentId, paymentUrl, status, amount, currency)`
  where `status` is `PENDING | SUCCEEDED | FAILED | CANCELLED`.
- `GatewayRefundRequest(idempotencyKey, externalPaymentId, amount, currency)`
- `GatewayRefund(externalRefundId, status)` where `status` is
  `SUCCEEDED | FAILED`.

Contract expectations for a real adapter:

- `createPayment` is idempotent by `idempotencyKey` and returns `PENDING`
  together with the provider payment URL; it must not return `SUCCEEDED`
  immediately without a verified provider confirmation.
- `getPaymentStatus` returns the authoritative provider state, amount and
  currency for the external payment ID.
- `refund` is idempotent by `idempotencyKey`, validates currency and remaining
  refundable amount on the provider side, and returns a non-blank
  `externalRefundId` plus status.
- Errors are translated to `PaymentGatewayException`; unknown IDs to
  `PaymentNotFoundException`.

### FakePaymentGateway

- In-memory (`ConcurrentHashMap`), enabled on `@Profile("!prod")`.
- `provider() == FAKE`.
- Stores payments/refunds in memory (not durable across restarts) with
  idempotency maps for create and refund.
- New payments are always `PENDING`; they are never auto-confirmed.
- `simulateOutcome` allows one transition from `PENDING` to `SUCCEEDED` or
  `FAILED`; a second simulation fails with `409`.
- `paymentUrl` for a pending fake payment is
  `/api/dev/payments/{externalPaymentId}/simulate` - the dev endpoint that
  emulates a provider webhook (send it a POST with `{"outcome":"SUCCESS"}`).
- Refunds are accepted only for `SUCCEEDED` payments, up to the captured
  amount and with a matching currency.

### Connecting a real provider

1. Implement `PaymentGateway` in a new adapter class (for example under
   `payment/gateway/tbank` or `payment/gateway/yoomoney`) returning the
   matching `PaymentProvider` value.
2. Register it as a Spring bean under the desired profile
   (`@Profile("prod")` or `@ConditionalOnProperty(app.payment.provider=...)`).
   In `prod` the fake bean is absent; `UnconfiguredPaymentGateway` currently
   occupies the prod bean slot and fails closed, so replace/override it with a
   real adapter when the provider integration is implemented.
3. Configure `app.payment.provider`, `app.payment.currency`,
   `app.payment.payment-ttl` via environment variables
   (`PAYMENT_PROVIDER`, `PAYMENT_CURRENCY`, `PAYMENT_TTL`).
4. Add a provider webhook controller that validates the provider signature,
   resolves the external payment ID, and calls
   `PaymentFlowService.handleProviderStatusUpdate(externalPaymentId)`.
   Never confirm from a frontend redirect.
5. Keep secrets in environment variables; none are required by the current
   fake implementation.

## 11. Configuration

```yaml
app:
  payment:
    provider: ${PAYMENT_PROVIDER:FAKE}
    currency: ${PAYMENT_CURRENCY:RUB}
    payment-ttl: ${PAYMENT_TTL:PT30M}
    expiration-check-ms: ${PAYMENT_EXPIRATION_CHECK_MS:60000}
```

## 12. Database migration

Flyway is enabled in all profiles (`spring.flyway.enabled: true`,
`locations: classpath:db/migration`) and Hibernate uses `ddl-auto: validate`.
The order/payment schema is split by module:

- `V5__create_orders_and_delivery_tables.sql` creates `orders`, `order_items`
  and `deliveries`.
- `V6__create_payments_and_refunds_tables.sql` creates `payments` and `refunds`.
- `V7__create_return_tables.sql` creates `return_requests` and `return_items`.
- `V8__add_integrity_constraints_and_indexes.sql` adds CHECK constraints
  (non-negative quantities/prices/amounts, `reserved_quantity <= stock_quantity`,
  enum value checks), FK `inventory_movements.order_id` /
  `inventory_reservations.order_id` -> `orders(id)` and missing FK indexes.
  Constraints are declared `NOT VALID` for compatibility with legacy rows;
  PostgreSQL still enforces them for all new/updated rows.

Key database constraints:

- `orders`: unique `order_number`, unique `(user_id, checkout_key)`, indexes on
  `user_id` and `(status, payment_expires_at)`.
- `payments`: unique `external_payment_id`, unique `idempotency_key`, indexes
  on `order_id` and `status`.
- `refunds`: unique `idempotency_key`, unique `external_refund_id`, index on
  `payment_id`.
- `deliveries`: unique `order_id`, index on `tracking_number`.

The full `V1`-`V8` set is verified on a clean PostgreSQL 17 database by
`FlywayMigrationIntegrationTest` together with Hibernate schema validation and
checks for the V8 constraints/indexes.

## 13. Known limitations / MVP trade-offs

- **Free delivery**: `OrderService.MVP_DELIVERY_COST = 0`. Delivery tariff
  calculation will come with a delivery provider adapter; the client cannot
  supply the price.
- **Address book missing**: there is no `AddressRepository` or address API in
  the project, so checkout accepts a delivery snapshot in the request instead
  of `addressId`.
- **Unknown cost price**: `InventoryBalance.costPrice` is not populated by the
  catalog API (`null` by default). `InventoryMovement` accepts `null` cost price
  for `SALE`; profit analytics excludes `cost_price IS NULL` rows and
  `totalElements` for `PROFIT` counts only products with known cost.
- **Fake payments are in-memory**: dev/test data disappears on restart. In
  `prod` the `FakePaymentGateway` bean is absent and `UnconfiguredPaymentGateway`
  is active: the context starts, but every payment operation fails with `502`
  until a real `PaymentGateway` adapter is provided (no provider credentials or
  API contract are currently configured).
- **Webhook endpoint for real providers** (signature verification, IP
  allowlisting) is not implemented; only the dev simulation endpoint exists.
  This depends on the chosen provider and is intentionally out of scope until
  credentials/API documentation are available.
- **Refund reconciliation**: if the gateway refunds money but the local
  `completeRefund` transaction fails, the refund stays `PENDING` with the
  amount reserved. `RefundReconciliationScheduler` retries pending refunds via
  the same `PaymentGateway.refund` idempotency key; a repeated request with the
  same idempotency key does the same. A definitive provider decline marks the
  refund `FAILED` and releases the reserved amount; transient errors keep it
  `PENDING` for a later retry.
- **Tests**: Testcontainers integration tests cover `Flyway` V1-V8 constraints,
  inventory reserve/consume/release/expire and concurrent reservation
  (no overselling), checkout -> payment -> refund flows (including refund of a
  `SHIPPED` order, idempotent checkout/refund, expired order with late capture),
  and Redis cache failure fallback. Unit tests cover the remaining domain and
  web-slice behavior; see `TESTING.md`.
