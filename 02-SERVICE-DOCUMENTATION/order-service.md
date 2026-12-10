# Order Management Service

**Service:** `order-service` · **Database:** `order_db` · **Port (local):** 8087

**Purpose:** own checkout orchestration and the authoritative order lifecycle — one parent order, one seller order per seller, immutable snapshots, and a saga that keeps money and stock consistent without distributed transactions.

**Related:** [cart-service](cart-service.md) · [inventory-service](inventory-service.md) · [payment-service](payment-service.md) · [shipping-service](shipping-service.md) · [commission-service](commission-service.md) · [integration workflows](../04-INTEGRATION/integration-workflows.md)

## Table of contents

1. [Service overview](#1-service-overview)
2. [Functional requirements](#2-functional-requirements)
3. [Internal module structure](#3-internal-module-structure)
4. [Database design](#4-database-design)
5. [Entity relationship diagram](#5-entity-relationship-diagram)
6. [API documentation](#6-api-documentation)
7. [Kafka events](#7-kafka-events)
8. [Service communication](#8-service-communication)
9. [Security](#9-security)
10. [Business workflows and state transitions](#10-business-workflows-and-state-transitions)
11. [Testing strategy](#11-testing-strategy)

---

## 1. Service overview

### 1.1 Business purpose

Turn a validated basket into a legally meaningful order that can be paid once, fulfilled by several sellers, partially cancelled or returned, and audited years later — even though the product data, stock and money live in other services.

### 1.2 Responsibilities

| Responsibility | Detail |
|---|---|
| Checkout orchestration | Validate, snapshot, reserve, initiate payment, confirm |
| Order composition | One parent order, one seller order per seller, items with immutable snapshots |
| Idempotency | Accept `Idempotency-Key`; replay the original response for a duplicate |
| Saga state | Persist progress so a crash can be resumed or compensated |
| Order lifecycle | Parent and seller-order state machines with explicit transitions |
| Cancellation | Requests, eligibility, partial cancellation per seller order |
| Returns | Return requests per item with a decision trail |
| Status history | Every transition recorded with actor, source and reason |
| Order read models | Customer, seller and admin views with filters and pagination |

### 1.3 Scope

Included: checkout, orders, seller orders, items and snapshots, status history, cancellation and return requests, saga state, idempotency, order reads.

Excluded: payment capture (Payment), stock ledger (Inventory), shipment records (Shipping), commission ledger (Commission), cart state (Cart), invoices and tax documents (`Not in MVP Scope`; PD-04), exchange/replacement flows (`Pending Decision` PD-12).

### 1.4 Dependencies

| Direction | Service | Why |
|---|---|---|
| Depends on | Catalog | Authoritative prices, product status, seller of each SKU |
| Depends on | Seller | Eligibility of every seller in the basket |
| Depends on | User | Address validation and snapshot |
| Depends on | Inventory | Reserve, commit, release |
| Depends on | Payment | Create the platform payment |
| Depends on | Auth | Customer identity |
| Depended on by | Payment | Payment context (amount, currency, order state) |
| Depended on by | Shipping | Seller-order details for shipment creation |
| Depended on by | Commission | Seller-order amounts for commission |
| Depended on by | Notification | Order lifecycle events |

## 2. Functional requirements

### F-ORD-01 — Checkout

| Aspect | Detail |
|---|---|
| Description | Create a parent order and seller orders from validated lines, reserve stock and initiate one platform payment |
| Actors | `CUSTOMER` |
| Preconditions | Authenticated; `Idempotency-Key` supplied; at least one line; a saved owned address |
| Main workflow | See §10.2. Validate → resolve prices → group by seller → write order + seller orders + items + snapshots + saga row → reserve inventory → create payment → commit → return payment handle |
| Validation | 1–50 lines; quantity 1–10 per line; one line per SKU; `addressId` belongs to the caller; all lines valid per Catalog; all sellers eligible; address serviceable (when serviceability is enforced, PD-07); total > 0 |
| Outcome | `201` with `orderId`, `orderNumber`, `status: PAYMENT_PENDING`, seller order breakdown, `payment` handle and `expiresAt` |
| Failures | Invalid line → `422 CHECKOUT_VALIDATION_FAILED` with per-line reasons; ineligible seller → `422 SELLER_NOT_ELIGIBLE`; insufficient stock → `409 INSUFFICIENT_STOCK`; dependency down → `503`; duplicate key with a different body → `409 IDEMPOTENCY_KEY_REUSED` |
| Business rules | No order exists without reserved stock. No payment is created before a successful reservation. Prices come from Catalog at this moment and are frozen in snapshots. The parent total equals the sum of seller-order totals |

### F-ORD-02 — Idempotent checkout replay

| Aspect | Detail |
|---|---|
| Description | A repeated checkout with the same key and identical body returns the original response |
| Actors | `CUSTOMER` |
| Preconditions | Key previously used by the same customer for the same endpoint |
| Workflow | Hash the canonical request body → compare with the stored hash → identical: return the stored status, body and order; different: `409 IDEMPOTENCY_KEY_REUSED` |
| Business rules | Keys are scoped to `(customer, endpoint, key)` and retained for 24 hours `Proposed`. A replay never reserves stock or creates a second payment |

### F-ORD-03 — Order confirmation after verified payment

| Aspect | Detail |
|---|---|
| Description | Move the order to `CONFIRMED` only after Payment reports verified capture |
| Actors | System (`PAYMENT_SUCCESSFUL`) |
| Preconditions | Order `PAYMENT_PENDING` or `INVENTORY_RESERVED`; reservation still active |
| Workflow | Deduplicate → confirm parent and all seller orders → commit reservations → write history → outbox `ORDER_CONFIRMED` and `SELLER_ORDER_CONFIRMED` per seller |
| Validation | Paid amount equals the order total and currency matches; payment belongs to this order |
| Outcome | Orders confirmed, stock committed |
| Failures | Amount mismatch → order stays `PAYMENT_PENDING`, reconciliation alert, no confirmation; reservation expired → §10.5 late-payment path |
| Business rules | A browser success screen never confirms an order. Confirmation is idempotent: duplicate payment events produce one transition |

### F-ORD-04 — Customer order list and detail

| Aspect | Detail |
|---|---|
| Description | A customer sees their orders with status, totals, seller breakdown and tracking links |
| Actors | `CUSTOMER` (owner) |
| Filters | `status`, `placedFrom`, `placedTo`, `sellerId` |
| Sort | `placedAt` (default desc) |
| Outcome | `200` paginated |
| Failures | Another customer's order → `404` |
| Business rules | Detail includes seller orders, items with snapshots, status history summary and shipment references |

### F-ORD-05 — Cancel a seller order

| Aspect | Detail |
|---|---|
| Description | Customer cancels an unshipped seller order, or the whole order when every seller order is cancellable |
| Actors | `CUSTOMER` (owner), `ADMIN` (`order.cancel.any`) |
| Preconditions | Seller order `CONFIRMED` or `PROCESSING` and not yet `PACKED`/`SHIPPED` (cut-off PD-11) |
| Workflow | Create `cancellation_requests` → decide automatically when eligible → set seller order `CANCELLED` → release or return stock per state → request refund for the seller-order portion → history → outbox `ORDER_CANCELLED` |
| Validation | Reason code required (`CHANGED_MIND`, `DELIVERY_TOO_SLOW`, `WRONG_ITEM`, `PRICE_ISSUE`, `OTHER`) |
| Outcome | `202` with the cancellation request and expected refund amount |
| Failures | Not cancellable → `409 CANCELLATION_NOT_ALLOWED`; already cancelled → `200` idempotent |
| Business rules | Cancellation is per seller order; the parent order may be partially cancelled. Stock is released if not committed, returned if committed. Refund amount is computed from the seller order's snapshots, never from current prices |

### F-ORD-06 — Seller order processing

| Aspect | Detail |
|---|---|
| Description | Seller moves a confirmed order through `PROCESSING` and `PACKED`, or cancels before packing |
| Actors | `SELLER` (own seller order) |
| Preconditions | Seller order `CONFIRMED` or `PROCESSING` |
| Workflow | Validate transition → update status → history → outbox `SELLER_ORDER_STATUS_CHANGED` |
| Validation | Only forward transitions to `PROCESSING` then `PACKED`; `SHIPPED` and later come only from Shipping events |
| Outcome | `200` |
| Failures | Invalid transition → `409 INVALID_STATE_TRANSITION`; another seller's order → `404` |
| Business rules | A seller cannot mark an order delivered. Delivery is Shipping's authority |

### F-ORD-07 — Return request

| Aspect | Detail |
|---|---|
| Description | Customer requests a return for a delivered item; admin decides |
| Actors | `CUSTOMER` (request), `ADMIN` (decision) |
| Preconditions | Seller order `DELIVERED`; item not already returned; within the return window (PD-12) |
| Workflow | Create `return_requests` `REQUESTED` → admin approves or rejects → approved: `PICKUP_SCHEDULED` → `RECEIVED` → refund and commission adjustment |
| Validation | Reason code (`DAMAGED`, `WRONG_ITEM`, `NOT_AS_DESCRIBED`, `SIZE_FIT`, `OTHER`); quantity ≤ ordered quantity; one open request per item |
| Outcome | `201` then `200` on decision |
| Failures | Window closed → `422 RETURN_WINDOW_CLOSED`; duplicate open request → `409 RETURN_ALREADY_REQUESTED` |
| Business rules | Return approval is separate from refund execution. Refund follows the approved return and is executed by Payment |

### F-ORD-08 — Admin order oversight

| Aspect | Detail |
|---|---|
| Description | Admins and support view and act on orders across the platform |
| Actors | `ADMIN`, `SUPPORT` (read), `SUPER_ADMIN` |
| Filters | `status`, `customerEmail`, `sellerId`, `orderNumber`, date range |
| Actions | Cancel, decide cancellation and return requests |
| Business rules | `SUPPORT` reads only. Every admin action records the actor |

### F-ORD-09 — Status aggregation

| Aspect | Detail |
|---|---|
| Description | Parent status is derived from seller-order states and the payment/refund situation |
| Actors | System |
| Business rules | See the derivation matrix in §10.4. The parent is never set directly to a fulfilment status by an external actor |

### F-ORD-10 — Payment context for Payment Service

| Aspect | Detail |
|---|---|
| Description | Internal endpoint returning the amount, currency and state for a payment |
| Actors | Payment Service |
| Outcome | `200` with `orderId, orderNumber, amountPaise, currency, status, customerAuthUserId` |
| Failures | Unknown order → `404`; order not payable → `409 ORDER_NOT_PAYABLE` |
| Business rules | Payment creates a gateway order only for a payable parent order |

## 3. Internal module structure

```text
src/main/java/com/slicko/order/
├── OrderServiceApplication.java
├── config/        (SecurityConfig, KafkaConfig, ClientsConfig, SchedulingConfig, OpenApiConfig)
├── controller/
│   ├── CheckoutController.java
│   ├── CustomerOrderController.java
│   ├── SellerOrderController.java
│   ├── admin/OrderAdminController.java
│   ├── admin/CancellationAdminController.java
│   ├── admin/ReturnAdminController.java
│   └── internal/InternalOrderController.java
├── dto/
│   ├── request/  (CheckoutRequest, CancelRequest, ReturnRequest, SellerStatusRequest, DecisionRequest)
│   └── response/ (CheckoutResponse, OrderSummaryResponse, OrderDetailResponse, SellerOrderResponse, CancellationResponse)
├── entity/       (Order, SellerOrder, OrderItem, OrderStatusHistory, SellerOrderStatusHistory,
│                  CancellationRequest, ReturnRequest, SagaState, OutboxEvent, ProcessedEvent, IdempotencyKey)
├── enums/        (OrderStatus, SellerOrderStatus, ItemStatus, FulfilmentType, CancellationStatus, ReturnStatus, SagaStep, SagaStatus)
├── exception/    (GlobalExceptionHandler, CheckoutException, InvalidTransitionException, ErrorCode)
├── mapper/       (OrderMapper, SellerOrderMapper, ItemMapper)
├── repository/   (OrderRepository, SellerOrderRepository, OrderItemRepository, StatusHistoryRepository,
│                  CancellationRepository, ReturnRepository, SagaRepository, IdempotencyRepository)
├── service/
│   ├── CheckoutService.java
│   ├── CheckoutValidator.java
│   ├── SnapshotFactory.java
│   ├── SellerGroupingService.java
│   ├── SagaOrchestrator.java
│   ├── OrderStateMachine.java
│   ├── ParentStatusDeriver.java
│   ├── CancellationService.java
│   ├── ReturnService.java
│   ├── OrderQueryService.java
│   └── IdempotencyService.java
├── client/       (CatalogClient, SellerClient, UserClient, InventoryClient, PaymentClient)
├── messaging/
│   ├── outbox/   (OutboxRelay)
│   ├── producer/OrderEventPublisher.java
│   └── consumer/ (PaymentResultListener, ShipmentListener, RefundListener)
└── util/         (MoneyMath, RequestHasher, OrderNumberGenerator)
```

## 4. Database design

Database: `order_db`. Eleven domain tables plus standard `outbox_events` and `processed_events`.

### 4.1 `orders`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public order ID |
| order_number | VARCHAR(24) | — | — | No | — | `UNIQUE` | Human reference |
| customer_auth_user_id | UUID | — | — | No | — | indexed, no FK | Buyer |
| customer_email | VARCHAR(320) | — | — | No | — | — | Receipt email snapshot |
| currency | CHAR(3) | — | — | No | `'INR'` | `CHECK (currency = 'INR')` | Currency |
| status | VARCHAR(24) | — | — | No | `'PENDING'` | `CHECK (status IN ('PENDING','INVENTORY_RESERVED','PAYMENT_PENDING','CONFIRMED','PARTIALLY_FULFILLED','COMPLETED','CANCELLED','REFUND_PENDING','REFUNDED'))` | Parent state |
| item_count | INT | — | — | No | `0` | `CHECK (item_count > 0)` | Total units |
| seller_count | INT | — | — | No | `0` | `CHECK (seller_count > 0)` | Distinct sellers |
| subtotal_paise | BIGINT | — | — | No | — | `CHECK (subtotal_paise >= 0)` | Sum of line subtotals |
| discount_paise | BIGINT | — | — | No | `0` | `CHECK (discount_paise >= 0)` | Reserved for future promotions; 0 in MVP |
| tax_paise | BIGINT | — | — | No | `0` | `CHECK (tax_paise >= 0)` | Sum of line tax |
| shipping_paise | BIGINT | — | — | No | `0` | `CHECK (shipping_paise >= 0)` | Sum of seller-order shipping |
| grand_total_paise | BIGINT | — | — | No | — | `CHECK (grand_total_paise = subtotal_paise - discount_paise + tax_paise + shipping_paise)` | Payable |
| payment_id | UUID | — | — | Yes | NULL | indexed, no FK | Payment reference |
| payment_status | VARCHAR(20) | — | — | Yes | NULL | `CHECK (... IS NULL OR ... IN ('CREATED','AUTHORIZED','CAPTURED','FAILED','EXPIRED'))` | Projection |
| shipping_address_snapshot | JSONB | — | — | No | — | — | Immutable address |
| billing_address_snapshot | JSONB | — | — | Yes | NULL | — | Usually equal to shipping |
| idempotency_key | VARCHAR(128) | — | — | Yes | NULL | — | Original checkout key |
| placed_at | TIMESTAMPTZ | — | — | No | `now()` | — | Order creation |
| confirmed_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Verified payment |
| cancelled_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Full cancellation |
| completed_at | TIMESTAMPTZ | — | — | Yes | NULL | — | All seller orders terminal |
| version | BIGINT | — | — | No | `0` | Optimistic lock | Concurrency |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Indexes: `uq_orders_public_id`, `uq_orders_number`, `ix_orders_customer_placed (customer_auth_user_id, placed_at DESC)`, `ix_orders_status_placed (status, placed_at DESC)`, `ix_orders_payment (payment_id)`.

### 4.2 `seller_orders`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public seller-order ID |
| order_id | BIGINT | — | `orders.id` | No | — | `ON DELETE CASCADE` | Parent |
| seller_order_number | VARCHAR(32) | — | — | No | — | `UNIQUE` | e.g. `SO-2026-000123-A` |
| seller_id | UUID | — | — | No | — | indexed, no FK | Seller |
| seller_name_snapshot | VARCHAR(120) | — | — | No | — | — | Frozen name |
| fulfilment_type | VARCHAR(20) | — | — | No | — | `CHECK (fulfilment_type IN ('SELLER_FULFILLED','PLATFORM_ARRANGED'))` | Hybrid fulfilment |
| status | VARCHAR(24) | — | — | No | `'CREATED'` | `CHECK (status IN ('CREATED','CONFIRMED','PROCESSING','PACKED','SHIPPED','OUT_FOR_DELIVERY','DELIVERED','CANCELLED','RETURN_REQUESTED','RETURNED','REFUND_PENDING','REFUNDED'))` | Seller-order state |
| subtotal_paise | BIGINT | — | — | No | — | `CHECK (subtotal_paise >= 0)` | Lines only |
| discount_paise | BIGINT | — | — | No | `0` | `CHECK (discount_paise >= 0)` | Reserved |
| tax_paise | BIGINT | — | — | No | `0` | `CHECK (tax_paise >= 0)` | Tax |
| shipping_paise | BIGINT | — | — | No | `0` | `CHECK (shipping_paise >= 0)` | Shipping for this seller |
| total_paise | BIGINT | — | — | No | — | `CHECK (total_paise = subtotal_paise - discount_paise + tax_paise + shipping_paise)` | Seller-order total |
| confirmed_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Confirmation |
| shipped_at | TIMESTAMPTZ | — | — | Yes | NULL | — | First shipment dispatched |
| delivered_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Delivery |
| cancelled_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Cancellation |
| version | BIGINT | — | — | No | `0` | Optimistic lock | Concurrency |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Indexes: `uq_seller_orders_public_id`, `uq_seller_orders_number`, `ix_seller_orders_order (order_id)`, `ix_seller_orders_seller_status (seller_id, status, created_at DESC)`.

### 4.3 `order_items`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public item ID |
| order_id | BIGINT | — | `orders.id` | No | — | `ON DELETE CASCADE` | Parent order |
| seller_order_id | BIGINT | — | `seller_orders.id` | No | — | `ON DELETE CASCADE` | Owning seller order |
| product_id | UUID | — | — | No | — | — | External product reference |
| variant_id | UUID | — | — | Yes | NULL | — | External variant reference |
| sku | VARCHAR(64) | — | — | No | — | indexed | SKU snapshot |
| product_name_snapshot | VARCHAR(200) | — | — | No | — | — | Frozen name |
| variant_name_snapshot | VARCHAR(120) | — | — | Yes | NULL | — | Frozen variant |
| image_key_snapshot | VARCHAR(512) | — | — | Yes | NULL | — | Frozen image |
| seller_id | UUID | — | — | No | — | — | Frozen seller reference |
| unit_price_paise | BIGINT | — | — | No | — | `CHECK (unit_price_paise > 0)` | Frozen price |
| mrp_paise | BIGINT | — | — | Yes | NULL | — | Frozen MRP |
| quantity | INT | — | — | No | — | `CHECK (quantity BETWEEN 1 AND 10)` | Units |
| discount_paise | BIGINT | — | — | No | `0` | `CHECK (discount_paise >= 0)` | Line discount |
| tax_rate_bps | INT | — | — | No | `0` | `CHECK (tax_rate_bps BETWEEN 0 AND 5000)` | Frozen pre-tax rate |
| tax_paise | BIGINT | — | — | No | `0` | `CHECK (tax_paise >= 0)` | Frozen tax |
| line_total_paise | BIGINT | — | — | No | — | `CHECK (line_total_paise = unit_price_paise * quantity - discount_paise + tax_paise)` | Line payable |
| currency | CHAR(3) | — | — | No | `'INR'` | — | Currency |
| status | VARCHAR(20) | — | — | No | `'ORDERED'` | `CHECK (status IN ('ORDERED','CANCELLED','RETURN_REQUESTED','RETURNED','REFUNDED'))` | Item state |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Indexes: `ix_order_items_order (order_id)`, `ix_order_items_seller_order (seller_order_id)`, `ix_order_items_sku (sku)`.

Note on tax: `tax_paise` is a frozen component of `line_total_paise`. With tax-exclusive pricing `tax_paise = round(unit_price * qty * rate)`. With inclusive pricing (PD-04) the computation changes but the column set does not; `line_total_paise` remains the payable amount.

### 4.4 `order_status_history`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| order_id | BIGINT | — | `orders.id` | No | — | `ON DELETE CASCADE` | Order |
| from_status | VARCHAR(24) | — | — | Yes | NULL | — | Previous |
| to_status | VARCHAR(24) | — | — | No | — | — | New |
| reason_code | VARCHAR(40) | — | — | Yes | NULL | — | Reason |
| reason | VARCHAR(500) | — | — | Yes | NULL | — | Note |
| actor_auth_user_id | UUID | — | — | Yes | NULL | — | Actor |
| actor_role | VARCHAR(20) | — | — | Yes | NULL | — | Role |
| source | VARCHAR(16) | — | — | No | `'SYSTEM'` | `CHECK (source IN ('CUSTOMER','SELLER','ADMIN','SYSTEM'))` | Who acted |
| correlation_id | VARCHAR(64) | — | — | Yes | NULL | — | Trace |
| occurred_at | TIMESTAMPTZ | — | — | No | `now()` | — | When |

Index: `ix_order_status_history_order (order_id, occurred_at)`.

### 4.5 `seller_order_status_history`

Same shape as `order_status_history`, with `seller_order_id BIGINT FK seller_orders.id` and an additional `order_id` for fast parent views. Index: `ix_seller_order_history_seller_order (seller_order_id, occurred_at)`.

### 4.6 `cancellation_requests`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| order_id | BIGINT | — | `orders.id` | No | — | — | Parent |
| seller_order_id | BIGINT | — | `seller_orders.id` | Yes | NULL | — | Target; NULL means whole order |
| requested_by_auth_user_id | UUID | — | — | No | — | — | Requester |
| requester_role | VARCHAR(20) | — | — | No | — | — | Role |
| scope | VARCHAR(16) | — | — | No | `'SELLER_ORDER'` | `CHECK (scope IN ('ORDER','SELLER_ORDER','ITEM'))` | Granularity |
| reason_code | VARCHAR(40) | — | — | No | — | — | Coded reason |
| reason | VARCHAR(500) | — | — | Yes | NULL | — | Note |
| status | VARCHAR(16) | — | — | No | `'REQUESTED'` | `CHECK (status IN ('REQUESTED','APPROVED','REJECTED','COMPLETED'))` | State |
| refund_amount_paise | BIGINT | — | — | Yes | NULL | `CHECK (refund_amount_paise IS NULL OR refund_amount_paise >= 0)` | Computed |
| decided_by | UUID | — | — | Yes | NULL | — | Admin |
| decided_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Decision |
| decision_note | VARCHAR(500) | — | — | Yes | NULL | — | Note |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

### 4.7 `return_requests`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| order_id | BIGINT | — | `orders.id` | No | — | — | Parent |
| seller_order_id | BIGINT | — | `seller_orders.id` | No | — | — | Seller order |
| order_item_id | BIGINT | — | `order_items.id` | No | — | — | Item |
| requested_by_auth_user_id | UUID | — | — | No | — | — | Requester |
| quantity | INT | — | — | No | `1` | `CHECK (quantity > 0)` | Returned units |
| reason_code | VARCHAR(40) | — | — | No | — | — | Coded reason |
| reason | VARCHAR(500) | — | — | Yes | NULL | — | Note |
| status | VARCHAR(20) | — | — | No | `'REQUESTED'` | `CHECK (status IN ('REQUESTED','APPROVED','REJECTED','PICKUP_SCHEDULED','RECEIVED','COMPLETED'))` | State |
| refund_amount_paise | BIGINT | — | — | Yes | NULL | — | Computed |
| decided_by | UUID | — | — | Yes | NULL | — | Admin |
| decided_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Decision |
| received_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Warehouse receipt |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Partial unique: `uq_return_requests_open UNIQUE (order_item_id) WHERE status IN ('REQUESTED','APPROVED','PICKUP_SCHEDULED')`.

### 4.8 `saga_state`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| saga_id | UUID | — | — | No | — | `UNIQUE` | Saga identity (= checkout attempt) |
| saga_type | VARCHAR(20) | — | — | No | `'CHECKOUT'` | `CHECK (saga_type IN ('CHECKOUT'))` | Kind |
| order_id | UUID | — | — | Yes | NULL | — | Set once the order exists |
| customer_auth_user_id | UUID | — | — | No | — | — | Buyer |
| current_step | VARCHAR(32) | — | — | No | `'VALIDATED'` | `CHECK (current_step IN ('VALIDATED','ORDER_WRITTEN','INVENTORY_RESERVED','PAYMENT_CREATED','AWAITING_PAYMENT','CONFIRMED','COMPENSATING','COMPENSATED'))` | Progress |
| status | VARCHAR(16) | — | — | No | `'IN_PROGRESS'` | `CHECK (status IN ('STARTED','IN_PROGRESS','COMPLETED','COMPENSATING','COMPENSATED','FAILED'))` | Outcome |
| payload | JSONB | — | — | Yes | NULL | — | Requested lines, reservation IDs, payment ID |
| last_error | TEXT | — | — | Yes | NULL | — | Diagnostic |
| attempts | INT | — | — | No | `0` | `CHECK (attempts >= 0)` | Retry count |
| started_at | TIMESTAMPTZ | — | — | No | `now()` | — | Start |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |
| completed_at | TIMESTAMPTZ | — | — | Yes | NULL | — | End |
| version | BIGINT | — | — | No | `0` | Optimistic lock | Concurrency |

Index: `ix_saga_state_status (status, updated_at)` for recovery scans.

### 4.9 `idempotency_keys`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| customer_auth_user_id | UUID | — | — | No | — | — | Scope |
| endpoint | VARCHAR(120) | — | — | No | — | — | e.g. `POST /api/v1/checkout` |
| idempotency_key | VARCHAR(128) | — | — | No | — | — | Client key |
| request_hash | CHAR(64) | — | — | No | — | — | SHA-256 of the canonical body |
| response_status | INT | — | — | No | — | — | Stored status |
| response_body | JSONB | — | — | No | — | — | Stored body |
| order_id | UUID | — | — | Yes | NULL | — | Created order |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| expires_at | TIMESTAMPTZ | — | — | No | — | — | Retention boundary |

Unique: `uq_idempotency_scope UNIQUE (customer_auth_user_id, endpoint, idempotency_key)`.

### 4.10 Business validations

1. Parent total equals the sum of seller-order totals; each seller-order total equals its items plus shipping and tax.
2. Every order item belongs to a seller order of the same parent order.
3. Snapshots are written once and never updated.
4. A parent order has at least one seller order and at least one item.
5. Status transitions are validated by `OrderStateMachine`; the database stores the result.
6. Idempotency keys are unique per customer, endpoint and key.
7. One open return request per item.

## 5. Entity relationship diagram

```mermaid
erDiagram
    ORDERS ||--o{ SELLER_ORDERS : "splits into"
    ORDERS ||--o{ ORDER_ITEMS : "contains"
    SELLER_ORDERS ||--o{ ORDER_ITEMS : "owns"
    ORDERS ||--o{ ORDER_STATUS_HISTORY : "records"
    SELLER_ORDERS ||--o{ SELLER_ORDER_STATUS_HISTORY : "records"
    ORDERS ||--o{ CANCELLATION_REQUESTS : "receives"
    SELLER_ORDERS ||--o{ CANCELLATION_REQUESTS : "targeted by"
    ORDERS ||--o{ RETURN_REQUESTS : "receives"
    ORDER_ITEMS ||--o{ RETURN_REQUESTS : "targeted by"

    ORDERS {
        bigint id PK
        uuid public_id UK
        varchar order_number UK
        uuid customer_auth_user_id
        varchar status
        bigint grand_total_paise
    }
    SELLER_ORDERS {
        bigint id PK
        uuid public_id UK
        bigint order_id FK
        uuid seller_id
        varchar fulfilment_type
        varchar status
        bigint total_paise
    }
    ORDER_ITEMS {
        bigint id PK
        uuid public_id UK
        bigint order_id FK
        bigint seller_order_id FK
        varchar sku
        varchar product_name_snapshot
        bigint unit_price_paise
        int quantity
        bigint line_total_paise
    }
    ORDER_STATUS_HISTORY {
        bigint id PK
        bigint order_id FK
        varchar to_status
        timestamptz occurred_at
    }
    SELLER_ORDER_STATUS_HISTORY {
        bigint id PK
        bigint seller_order_id FK
        varchar to_status
    }
    CANCELLATION_REQUESTS {
        bigint id PK
        uuid public_id UK
        bigint order_id FK
        bigint seller_order_id FK
        varchar status
        bigint refund_amount_paise
    }
    RETURN_REQUESTS {
        bigint id PK
        uuid public_id UK
        bigint order_id FK
        bigint order_item_id FK
        varchar status
    }
    SAGA_STATE {
        bigint id PK
        uuid saga_id UK
        varchar current_step
        varchar status
    }
    IDEMPOTENCY_KEYS {
        bigint id PK
        uuid customer_auth_user_id
        varchar idempotency_key
        varchar request_hash
    }
```

## 6. API documentation

Base path `/api/v1`. Endpoint count: **19** (5 customer, 4 seller, 7 admin, 3 internal).

### 6.1 Endpoint summary

| # | Method | Endpoint | Description | Auth | Authorization |
|---|---|---|---|---|---|
| 1 | POST | `/checkout` | Create order + reserve + payment | Yes | `CUSTOMER` |
| 2 | GET | `/orders` | Customer order list | Yes | Owner |
| 3 | GET | `/orders/{orderId}` | Customer order detail | Yes | Owner |
| 4 | POST | `/orders/{orderId}/cancel` | Cancel whole or seller orders | Yes | Owner |
| 5 | POST | `/orders/{orderId}/returns` | Request a return | Yes | Owner |
| 6 | GET | `/seller-orders` | Seller order list | Yes | `SELLER` |
| 7 | GET | `/seller-orders/{sellerOrderId}` | Seller order detail | Yes | Owner seller |
| 8 | PATCH | `/seller-orders/{sellerOrderId}/status` | Processing / packed | Yes | Owner seller |
| 9 | POST | `/seller-orders/{sellerOrderId}/cancel` | Seller cancel before packing | Yes | Owner seller |
| 10 | GET | `/admin/orders` | Platform order search | Yes | `order.read.all` |
| 11 | GET | `/admin/orders/{orderId}` | Platform order detail | Yes | `order.read.all` |
| 12 | POST | `/admin/orders/{orderId}/cancel` | Admin cancellation | Yes | `order.cancel.any` |
| 13 | GET | `/admin/cancellation-requests` | Cancellation queue | Yes | `order.read.all` |
| 14 | POST | `/admin/cancellation-requests/{requestId}/decide` | Approve/reject cancellation | Yes | `order.cancel.any` |
| 15 | GET | `/admin/return-requests` | Return queue | Yes | `order.read.all` |
| 16 | POST | `/admin/return-requests/{requestId}/decide` | Approve/reject return | Yes | `order.cancel.any` |
| 17 | GET | `/internal/v1/orders/{orderId}/payment-context` | Amount for payment | Yes | Payment Service |
| 18 | GET | `/internal/v1/orders/seller-orders/{sellerOrderId}` | Seller-order detail for Shipping/Commission | Yes | Service allowlist |
| 19 | GET | `/internal/v1/orders/{orderId}/summary` | Order summary for repair and audit | Yes | Service allowlist |

### 6.2 Checkout

`POST /api/v1/checkout`
Headers: `Idempotency-Key: 7c1e9f30-2b4a-4d6c-9f8e-1a2b3c4d5e6f`

```json
{
  "addressId": "c2f9a1b7-6d44-4e0a-9b3c-1a2b3c4d5e6f",
  "lines": [
    { "sku": "PRIYA-SAREE-INDIGO-01", "quantity": 1, "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55" },
    { "sku": "KRAFT-MUG-350", "quantity": 2, "sellerId": "c14a2b3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d" }
  ],
  "paymentMethod": "RAZORPAY"
}
```

`201 Created`

```json
{
  "data": {
    "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "orderNumber": "ORD-2026-000123",
    "status": "PAYMENT_PENDING",
    "currency": "INR",
    "amountPaise": 764700,
    "reservationExpiresAt": "2026-12-08T10:15:00Z",
    "payment": {
      "paymentId": "e2d1c0b9-8a7f-4e6d-8c5b-4a3f2e1d0c9b",
      "gateway": "RAZORPAY",
      "gatewayOrderId": "order_Nq1xYzABC123",
      "amountPaise": 764700,
      "currency": "INR",
      "checkoutKey": "rzp_test_..."
    },
    "sellerOrders": [
      {
        "sellerOrderId": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
        "sellerOrderNumber": "SO-2026-000123-A",
        "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
        "sellerName": "Priya Handlooms",
        "fulfilmentType": "SELLER_FULFILLED",
        "status": "CREATED",
        "totalPaise": 249900
      },
      {
        "sellerOrderId": "b2c3d4e5-f6a7-4b8c-9d0e-1f2a3b4c5d6e",
        "sellerOrderNumber": "SO-2026-000123-B",
        "sellerId": "c14a2b3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d",
        "sellerName": "Kraft Studio",
        "fulfilmentType": "PLATFORM_ARRANGED",
        "status": "CREATED",
        "totalPaise": 514800
      }
    ]
  },
  "meta": { "correlationId": "..." }
}
```

Replay with the same key and identical body returns `201` with the same body and the same `orderId`. A different body on the same key returns `409 IDEMPOTENCY_KEY_REUSED`.

Insufficient stock:

`409 Conflict`

```json
{
  "timestamp": "2026-12-08T10:00:04Z",
  "status": 409,
  "code": "INSUFFICIENT_STOCK",
  "message": "One or more items are no longer available",
  "path": "/api/v1/checkout",
  "correlationId": "...",
  "fieldErrors": [
    { "field": "lines[1].sku", "code": "INSUFFICIENT_STOCK", "message": "Only 0 available" }
  ]
}
```

No order row survives this failure; the transaction that wrote it is rolled back or compensated before returning.

### 6.3 Order detail

`GET /api/v1/orders/{orderId}`

```json
{
  "data": {
    "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "orderNumber": "ORD-2026-000123",
    "status": "PARTIALLY_FULFILLED",
    "placedAt": "2026-12-08T10:00:00Z",
    "confirmedAt": "2026-12-08T10:01:12Z",
    "currency": "INR",
    "amounts": {
      "subtotalPaise": 749700,
      "discountPaise": 0,
      "taxPaise": 0,
      "shippingPaise": 15000,
      "grandTotalPaise": 764700
    },
    "shippingAddress": {
      "recipientName": "Priya Sharma",
      "line1": "42, Rose Villa",
      "city": "Bengaluru",
      "state": "Karnataka",
      "postalCode": "560038",
      "countryCode": "IN"
    },
    "sellerOrders": [
      {
        "sellerOrderId": "a1b2c3d4-...",
        "sellerName": "Priya Handlooms",
        "status": "SHIPPED",
        "fulfilmentType": "SELLER_FULFILLED",
        "shipment": { "shipmentId": "f1e2...", "carrier": "Delhivery", "trackingNumber": "DL123456789", "status": "IN_TRANSIT" },
        "items": [
          { "sku": "PRIYA-SAREE-INDIGO-01", "productName": "Handwoven Cotton Saree", "variantName": "Indigo / Free Size", "quantity": 1, "unitPricePaise": 249900, "status": "ORDERED" }
        ],
        "totalPaise": 249900
      },
      {
        "sellerOrderId": "b2c3d4e5-...",
        "sellerName": "Kraft Studio",
        "status": "CONFIRMED",
        "fulfilmentType": "PLATFORM_ARRANGED",
        "items": [
          { "sku": "KRAFT-MUG-350", "productName": "Kraft Ceramic Mug 350ml", "quantity": 2, "unitPricePaise": 249900, "status": "ORDERED" }
        ],
        "totalPaise": 514800
      }
    ]
  }
}
```

### 6.4 Cancel

`POST /api/v1/orders/{orderId}/cancel`

```json
{
  "scope": "SELLER_ORDER",
  "sellerOrderId": "b2c3d4e5-f6a7-4b8c-9d0e-1f2a3b4c5d6e",
  "reasonCode": "CHANGED_MIND",
  "reason": "Ordered the wrong size"
}
```

`202 Accepted`

```json
{
  "data": {
    "cancellationRequestId": "9f8e7d6c-5b4a-4c3d-8e2f-1a0b9c8d7e6f",
    "status": "APPROVED",
    "cancelledSellerOrderId": "b2c3d4e5-...",
    "refundAmountPaise": 514800,
    "refundStatus": "INITIATED"
  }
}
```

Errors: `409 CANCELLATION_NOT_ALLOWED` (already shipped), `404 ORDER_NOT_FOUND` (not owner), `409 INVALID_STATE_TRANSITION`.

### 6.5 Seller order status

`PATCH /api/v1/seller-orders/{sellerOrderId}/status`

```json
{ "status": "PACKED", "note": "Packed and ready for pickup" }
```

Allowed values from a seller: `PROCESSING`, `PACKED`. `SHIPPED`, `OUT_FOR_DELIVERY`, `DELIVERED` are rejected with `409 TRANSITION_OWNED_BY_SHIPPING`.

`200 OK` returns the seller order with the new status.

### 6.6 Payment context

`GET /internal/v1/orders/{orderId}/payment-context`

```json
{
  "data": {
    "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "orderNumber": "ORD-2026-000123",
    "amountPaise": 764700,
    "currency": "INR",
    "status": "PAYMENT_PENDING",
    "customerAuthUserId": "4f7c2b1e-9a3d-4c21-8b55-2e6f7a9c0d11"
  }
}
```

### 6.7 Filtering and sorting

| Endpoint | Filters | Sort allowlist |
|---|---|---|
| `GET /orders` | `status`, `placedFrom`, `placedTo`, `sellerId` | `placedAt` |
| `GET /seller-orders` | `status`, `placedFrom`, `placedTo` | `placedAt`, `status` |
| `GET /admin/orders` | `status`, `orderNumber`, `customerEmail`, `sellerId`, date range | `placedAt`, `grandTotalPaise`, `status` |

All lists are zero-based paginated with `size ≤ 100`.

## 7. Kafka events

### 7.1 Produced

Topic `slicko.order.order.v1`, key = order `public_id`.

| Event | Trigger | Payload | Consumers |
|---|---|---|---|
| `ORDER_CREATED` | Order written before payment | `orderId, orderNumber, customerAuthUserId, amountPaise, currency, sellerOrders[]` | Payment, Notification, Inventory (audit) |
| `ORDER_CONFIRMED` | Verified payment | `orderId, orderNumber, confirmedAt, sellerOrders[]` | Shipping, Notification, Payment (audit) |
| `SELLER_ORDER_CONFIRMED` | Per seller order | `orderId, sellerOrderId, sellerId, amounts, items[]` | Commission, Shipping, Notification |
| `SELLER_ORDER_STATUS_CHANGED` | Seller or system transition | `orderId, sellerOrderId, sellerId, fromStatus, toStatus, occurredAt` | Notification, Commission |
| `ORDER_PARTIALLY_FULFILLED` | First seller order shipped while another is not | `orderId, shippedSellerOrders[], pendingSellerOrders[]` | Notification |
| `ORDER_COMPLETED` | All seller orders delivered | `orderId, completedAt` | Commission, Notification |
| `ORDER_CANCELLED` | Seller order or whole order cancelled | `orderId, sellerOrderId?, cancelledBy, reasonCode, cancelledAmountPaise` | Inventory, Payment, Commission, Notification |
| `ORDER_REFUND_PENDING` | Refund requested for a cancelled or returned amount | `orderId, sellerOrderId, refundRequestId, amountPaise` | Payment, Notification |
| `ORDER_REFUNDED` | Refund confirmed | `orderId, sellerOrderId, refundId, amountPaise` | Commission, Notification |

### 7.2 Consumed

| Topic | Event | Effect |
|---|---|---|
| `slicko.payment.payment.v1` | `PAYMENT_SUCCESSFUL` | Confirm order and seller orders, commit inventory, publish confirmation events |
| | `PAYMENT_FAILED`, `PAYMENT_EXPIRED` | Cancel the order (or leave it payable if retry is allowed `Proposed`), release stock, publish `ORDER_CANCELLED` |
| | `REFUND_COMPLETED` | Move to `REFUNDED` when the full amount is refunded; adjust seller order |
| | `REFUND_FAILED` | Keep `REFUND_PENDING`, raise an operational case |
| `slicko.shipping.shipment.v1` | `SHIPMENT_CREATED` | Store shipment reference on the seller order |
| | `ORDER_SHIPPED` | Seller order `SHIPPED`; publish `SELLER_ORDER_STATUS_CHANGED` and possibly `ORDER_PARTIALLY_FULFILLED` |
| | `ORDER_DELIVERED` | Seller order `DELIVERED`; derive parent `COMPLETED` when all delivered |
| | `SHIPMENT_DELIVERY_FAILED` | Record the attempt; policy for re-attempt is PD-16 |
| `slicko.inventory.inventory.v1` | `INVENTORY_RESERVED`, `INVENTORY_REJECTED` | Saga advance or compensation (normally the synchronous response already handled it; events are the safety net) |

### 7.3 Idempotency

Every consumer writes `processed_events` in the same transaction as its effect. The order state machine is also transition-guarded, so a duplicate `PAYMENT_SUCCESSFUL` cannot confirm twice and a duplicate `ORDER_DELIVERED` cannot complete twice.

## 8. Service communication

| Direction | Counterpart | Mechanism | Purpose | Timeout | Failure |
|---|---|---|---|---|---|
| Outbound | Auth | `GET /internal/v1/auth/users/{id}` | Customer identity and email | 3 s | Abort checkout |
| Outbound | User | `GET .../addresses/{addressId}` | Address snapshot | 3 s | Abort checkout |
| Outbound | Catalog | `POST /internal/v1/products/checkout-validation` | Authoritative prices and status | 3 s | Abort checkout |
| Outbound | Seller | `POST /internal/v1/sellers/eligibility/bulk` | Seller eligibility | 3 s | Abort checkout |
| Outbound | Inventory | `POST /internal/v1/inventory/reservations` | Reserve all lines | 5 s | Compensate, then fail |
| Outbound | Inventory | `.../commit`, `.../release` | Confirm or compensate | 5 s | Retry; events are the safety net |
| Outbound | Payment | `POST /internal/v1/payments` | Create gateway payment | 8 s | Retry with the same key, then release stock and fail |
| Inbound | Payment | Events | Payment and refund outcomes | — | Retry then DLT |
| Inbound | Shipping | Events | Fulfilment progress | — | Retry then DLT |
| Inbound | Payment, Shipping, Commission | Internal reads | Context for their operations | 3 s | Their operation fails |

## 9. Security

| Concern | Rule |
|---|---|
| Ownership | Customer endpoints resolve orders by `customer_auth_user_id = sub`; a foreign order returns `404` |
| Seller isolation | Seller endpoints filter by the seller resolved from the token; a foreign seller order returns `404` |
| Price integrity | Prices, tax and totals are server-side; any client-sent amount is ignored |
| Idempotency abuse | Keys are scoped per customer; a replayed key with a different body is rejected |
| Admin actions | Permission-checked and audited with actor and reason |
| Snapshot privacy | Address snapshots are returned only to the owner and permitted staff |
| Internal endpoints | Caller allowlist; no public route |
| State authority | Only this service writes order status; other services publish events |

## 10. Business workflows and state transitions

### 10.1 Parent order state model

```mermaid
stateDiagram-v2
    [*] --> PENDING: checkout accepted
    PENDING --> INVENTORY_RESERVED: all lines reserved
    PENDING --> CANCELLED: reservation failed / compensated
    INVENTORY_RESERVED --> PAYMENT_PENDING: payment created
    INVENTORY_RESERVED --> CANCELLED: payment creation failed
    PAYMENT_PENDING --> CONFIRMED: verified payment
    PAYMENT_PENDING --> CANCELLED: payment failed or expired
    CONFIRMED --> PARTIALLY_FULFILLED: some seller orders shipped
    PARTIALLY_FULFILLED --> COMPLETED: all seller orders delivered
    CONFIRMED --> COMPLETED: single seller order delivered
    CONFIRMED --> REFUND_PENDING: cancellation after payment
    PARTIALLY_FULFILLED --> REFUND_PENDING: cancellation of a pending seller order
    REFUND_PENDING --> REFUNDED: refunds completed
    REFUND_PENDING --> COMPLETED: remaining items delivered after partial refund
    CONFIRMED --> CANCELLED: cancelled before any shipment
    COMPLETED --> REFUND_PENDING: return approved
```

### 10.2 Seller order state model

```mermaid
stateDiagram-v2
    [*] --> CREATED: checkout wrote the seller order
    CREATED --> CONFIRMED: verified payment
    CREATED --> CANCELLED: payment failed / checkout compensated
    CONFIRMED --> PROCESSING: seller starts processing
    CONFIRMED --> CANCELLED: cancellation before packing
    PROCESSING --> PACKED: seller packs
    PROCESSING --> CANCELLED: cancellation before packing
    PACKED --> SHIPPED: shipment dispatched
    SHIPPED --> OUT_FOR_DELIVERY: carrier update
    OUT_FOR_DELIVERY --> DELIVERED: carrier confirms
    DELIVERED --> RETURN_REQUESTED: customer requests return
    RETURN_REQUESTED --> RETURNED: item received
    RETURN_REQUESTED --> DELIVERED: request rejected
    RETURNED --> REFUND_PENDING: refund initiated
    CANCELLED --> REFUND_PENDING: refund initiated
    REFUND_PENDING --> REFUNDED: refund confirmed
```

### 10.3 Checkout saga

```mermaid
sequenceDiagram
    autonumber
    participant C as Customer
    participant O as Order
    participant Ca as Catalog
    participant Se as Seller
    participant U as User
    participant I as Inventory
    participant P as Payment
    participant K as Kafka

    C->>O: POST /checkout + Idempotency-Key
    O->>O: replay check (idempotency_keys)
    O->>Ca: checkout-validation(lines)
    Ca-->>O: prices, status, seller, tax
    O->>Se: bulk eligibility(sellers)
    Se-->>O: eligible flags
    O->>U: address(addressId)
    U-->>O: address snapshot
    O->>O: write order + seller orders + items + snapshots + saga(ORDER_WRITTEN)
    O->>I: reserve(lines)
    alt reservation failed
        I-->>O: 409 INSUFFICIENT_STOCK
        O->>O: saga COMPENSATED, no order visible
        O-->>C: 409 INSUFFICIENT_STOCK
    else reserved
        I-->>O: reservationIds + expiresAt
        O->>O: status INVENTORY_RESERVED -> PAYMENT_PENDING
        O->>P: create payment(amount)
        P-->>O: paymentId + gatewayOrderId
        O->>O: saga AWAITING_PAYMENT, store response in idempotency_keys
        O-->>C: 201 order + payment handle
        O->>K: ORDER_CREATED
    end
    P->>K: PAYMENT_SUCCESSFUL (after verified webhook)
    K->>O: consume
    O->>I: commit reservations
    O->>O: CONFIRMED, seller orders CONFIRMED, saga COMPLETED
    O->>K: ORDER_CONFIRMED + SELLER_ORDER_CONFIRMED per seller
```

### 10.4 Parent status derivation

| Condition | Parent status |
|---|---|
| Order written, not yet reserved | `PENDING` |
| All lines reserved, no payment yet | `INVENTORY_RESERVED` |
| Payment created, awaiting result | `PAYMENT_PENDING` |
| Verified payment, nothing shipped | `CONFIRMED` |
| At least one seller order `SHIPPED`/`OUT_FOR_DELIVERY`/`DELIVERED`, at least one not shipped | `PARTIALLY_FULFILLED` |
| Every seller order `DELIVERED` (or `RETURNED` after delivery) | `COMPLETED` |
| Every seller order `CANCELLED` before shipment | `CANCELLED` |
| Any refund in flight | `REFUND_PENDING` |
| All refunds complete and no active fulfilment | `REFUNDED` |

Derivation runs after every seller-order transition inside the same transaction that recorded it, so the parent is never stale by more than one event.

### 10.5 Late or duplicate payment

| Situation | Handling |
|---|---|
| Duplicate `PAYMENT_SUCCESSFUL` | `processed_events` and transition guard make it a no-op |
| Payment captured after reservation expiry | Commit is refused (`409 RESERVATION_NOT_ACTIVE`); Order attempts a fresh reservation; success → confirm; failure → automatic refund via Payment and `ORDER_CANCELLED` |
| Payment captured for a cancelled order | Order records a reconciliation case and initiates refund immediately |
| Payment amount differs from the order total | No confirmation; reconciliation alert; refund initiated |
| Webhook arrives before the order transaction committed | Payment stores the event; its retry publishes later; Order consumes idempotently |

### 10.6 Cancellation and refund compensation

```mermaid
flowchart TD
    A["Cancel seller order"] --> B{"Reservation committed?"}
    B -- No --> C["Release reservation"]
    B -- Yes --> D["Stock return movement per policy"]
    C --> E["Compute refund from snapshots"]
    D --> E
    E --> F["Publish ORDER_REFUND_PENDING"]
    F --> G["Payment initiates gateway refund"]
    G --> H{"Gateway confirms?"}
    H -- Yes --> I["REFUND_COMPLETED -> seller order REFUNDED"]
    H -- No --> J["REFUND_FAILED -> retry with bounded attempts"]
    I --> K["Commission reverses ledger entry"]
```

## 11. Testing strategy

| Level | Cases |
|---|---|
| Unit | Snapshot creation; money arithmetic; seller grouping; state transition table; parent derivation matrix; request hashing |
| Service | Successful checkout; failure at each saga step with compensation; duplicate checkout replay; different body on same key; late payment; partial cancellation; return flow |
| Controller | All 19 endpoints; ownership `404`; seller transition restrictions; admin permissions; pagination bounds |
| Repository | Total invariants; one open return per item; idempotency uniqueness; history ordering |
| Integration | Flyway from empty; outbox written with state change; saga row survives a simulated crash and resumes |
| Concurrency | Two checkouts for the last unit; duplicate `PAYMENT_SUCCESSFUL` delivered twice; simultaneous seller and admin cancellation |
| Messaging | Refund and shipment events idempotent; DLT on malformed payload; replay produces no duplicate history |
| Security | Customer B cannot read/cancel customer A's order; seller B cannot see seller A's seller orders; client-supplied prices ignored |
| E2E | Multi-seller checkout through payment, shipment, delivery, refund (with QA environment) |
