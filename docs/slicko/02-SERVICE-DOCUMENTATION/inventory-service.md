# Inventory Management Service

**Service:** `inventory-service` · **Database:** `inventory_db` · **Port (local):** 8085

**Purpose:** own stock truth. It answers "how many can we sell right now?" and holds reservations for checkouts so the platform cannot oversell.

**Related:** [catalog-service](catalog-service.md) · [cart-service](cart-service.md) · [order-service](order-service.md) · [seller portal](../05-FRONTEND/seller-portal.md)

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

Maintain an accurate count of sellable units per SKU and per seller, hold stock for in-progress checkouts, release it when checkouts fail, and deduct it when payment is confirmed. Stock is the one resource where a race condition directly costs money, so this service is built around atomic conditional updates.

### 1.2 Responsibilities

| Responsibility | Detail |
|---|---|
| Stock records | One row per `(seller_id, sku)` with on-hand and reserved quantities |
| Adjustments | Seller and admin stock changes with a mandatory reason |
| Movement ledger | Append-only history of every quantity change |
| Reservations | Reserve, commit and release stock for checkout, idempotent by reservation key |
| Expiry | Release reservations that were never paid for |
| Low stock | Publish a threshold event so the seller can restock |
| Availability | Serve availability hints and authoritative availability checks |

### 1.3 Scope

Included: stock records, adjustments, reservations, commit/release, movement history, low-stock events, expiry sweep.

Excluded: product data and prices (Catalog), order totals (Order), warehouse or multi-location stock (`Not in MVP Scope`), returns handling beyond an explicit stock movement (`Proposed`), supplier purchase orders (`Not in MVP Scope`).

### 1.4 Dependencies

| Direction | Service | Why |
|---|---|---|
| Depends on | Catalog | Validate SKU existence |
| Depends on | Seller | Eligibility for stock actions |
| Depended on by | Cart | Availability hint |
| Depended on by | Order | Reservation, commit, release |
| Depended on by | Notification | Low-stock alerts |

## 2. Functional requirements

### F-INV-01 — Create stock record

| Aspect | Detail |
|---|---|
| Description | A seller registers stock for one of their SKUs |
| Actors | `SELLER` (approved), `ADMIN` |
| Preconditions | SKU exists in Catalog and belongs to the seller |
| Main workflow | Verify SKU ownership → insert inventory row with initial quantity → write `STOCK_IN` movement → commit |
| Validation | Quantity 0–1,000,000 `Proposed`; unique `(seller_id, sku)` |
| Outcome | `201` with the stock record |
| Failures | Duplicate → `409 STOCK_RECORD_EXISTS`; SKU not owned → `404 SKU_NOT_FOUND`; seller ineligible → `422 SELLER_NOT_ELIGIBLE` |
| Business rules | Stock never exists without a SKU. Initial quantity may be zero |

### F-INV-02 — Adjust stock

| Aspect | Detail |
|---|---|
| Description | Increase or decrease on-hand stock with a reason |
| Actors | `SELLER` (own), `ADMIN` (`stock.adjust.any`) |
| Preconditions | Stock record exists; seller eligible (seller path) |
| Main workflow | Validate reason → conditional update with a check that the result is non-negative → write movement with before/after → commit |
| Validation | Delta non-zero and within ±1,000,000; reason code from `RESTOCK`, `CORRECTION`, `DAMAGE`, `LOSS`, `RETURN`, `OTHER`; free text required for `OTHER` |
| Outcome | `200` with the new quantities |
| Failures | Would go below reserved → `422 INSUFFICIENT_ON_HAND`; concurrent change → retried once then `409`; reason missing → `400` |
| Business rules | On-hand can never fall below reserved. Adjustments never touch reservations. Every adjustment is audited with actor, reason and resulting quantities |

### F-INV-03 — Reservation for checkout

| Aspect | Detail |
|---|---|
| Description | Reserve one or more SKU quantities for one order attempt |
| Actors | Order Service (internal) |
| Preconditions | Idempotency key supplied; SKUs exist; quantities positive |
| Main workflow | For each line, `UPDATE inventory SET reserved_quantity = reserved_quantity + :qty WHERE seller_id = :s AND sku = :sku AND (on_hand_quantity - reserved_quantity) >= :qty`; if any line updates zero rows → roll back the whole transaction → `409 INSUFFICIENT_STOCK` with the failing SKUs; otherwise insert reservation rows `RESERVED` with `expires_at` → commit → outbox `INVENTORY_RESERVED` |
| Validation | `Idempotency-Key` header required; quantity 1–10 per line `Proposed`; total lines ≤ 50 |
| Outcome | `201` with reservation IDs and expiry |
| Failures | Insufficient stock → `409 INSUFFICIENT_STOCK`; duplicate key with same body → `200` replaying the original response; duplicate key with different body → `409 IDEMPOTENCY_KEY_REUSED` |
| Business rules | All-or-nothing per checkout: either every line is reserved or none is. The reservation key is `orderId:sku` so retries cannot double-reserve |

### F-INV-04 — Commit reservation

| Aspect | Detail |
|---|---|
| Description | Convert a reservation into a permanent deduction after payment is verified |
| Actors | Order Service |
| Preconditions | Reservation `RESERVED` and not expired |
| Main workflow | `UPDATE inventory SET on_hand = on_hand - qty, reserved = reserved - qty WHERE ...`; set reservation `COMMITTED`; write `RESERVATION_COMMIT` movements → outbox `INVENTORY_COMMITTED` |
| Outcome | `200` |
| Failures | Already committed → `200` (idempotent); expired or released → `409 RESERVATION_NOT_ACTIVE` |
| Business rules | Commit never fails for lack of stock because the stock was already reserved. A late commit against an expired reservation is refused so Order can reconcile |

### F-INV-05 — Release reservation

| Aspect | Detail |
|---|---|
| Description | Return reserved quantity to availability when a checkout fails, is cancelled before commit, or expires |
| Actors | Order Service, expiry sweep |
| Preconditions | Reservation `RESERVED` or `REQUESTED` |
| Main workflow | `UPDATE inventory SET reserved = reserved - qty`; set `RELEASED` with reason; write movement |
| Outcome | `200` |
| Failures | Already released or committed → `200` (no-op) |
| Business rules | Release is idempotent and safe to retry. Release never increases on-hand, because on-hand was never reduced |

### F-INV-06 — Reservation expiry

| Aspect | Detail |
|---|---|
| Description | A scheduled sweep releases reservations past `expires_at` |
| Actors | System |
| Main workflow | Select expired `RESERVED` rows in batches → release each in its own transaction → publish `INVENTORY_RELEASED` with reason `EXPIRED` |
| Validation | TTL from configuration (default 15 minutes `Open – Proposed`, PD-01) |
| Outcome | Availability restored |
| Failures | Sweep crash resumes safely because each reservation is released in its own transaction and release is idempotent |

### F-INV-07 — Availability query

| Aspect | Detail |
|---|---|
| Description | Return available quantity per SKU; used for cart hints and by Order before reserving |
| Actors | Cart, Order (internal) |
| Main workflow | Bulk query by SKU list, scoped by seller where supplied |
| Outcome | `200` with `{ sku, sellerId, availableQuantity, status }` per request |
| Business rules | Availability is a snapshot, not a promise. Only reservation guarantees stock |

### F-INV-08 — Stock read for sellers

| Aspect | Detail |
|---|---|
| Description | Seller views stock, filtered by low stock or SKU |
| Actors | `SELLER` (own), `ADMIN` |
| Outcome | `200` paginated list |
| Business rules | A seller only ever sees their own rows; admin sees all |

### F-INV-09 — Movement history

| Aspect | Detail |
|---|---|
| Description | Read the ledger for one SKU |
| Actors | `SELLER` (own), `ADMIN` |
| Outcome | `200` paginated, newest first |
| Business rules | The ledger is append-only and never edited |

### F-INV-10 — Low stock notification

| Aspect | Detail |
|---|---|
| Description | Publish an event when available quantity falls to or below a threshold |
| Actors | System |
| Trigger | Availability crosses the threshold downward after a commit or adjustment |
| Payload | `sellerId, sku, availableQuantity, threshold` |
| Business rules | The threshold is per SKU with a platform default; values are `Pending Decision` PD-03. The event fires on crossing, not on every read |

## 3. Internal module structure

```text
src/main/java/com/slicko/inventory/
├── InventoryServiceApplication.java
├── config/        (SecurityConfig, KafkaConfig, SchedulingConfig, OpenApiConfig)
├── controller/
│   ├── InventoryController.java
│   ├── StockAdjustmentController.java
│   ├── StockMovementController.java
│   └── internal/InternalInventoryController.java
├── dto/
│   ├── request/  (CreateStockRequest, AdjustStockRequest, ReserveRequest, ReleaseRequest)
│   └── response/ (StockResponse, ReservationResponse, AvailabilityResponse, MovementResponse)
├── entity/       (Inventory, InventoryReservation, StockMovement)
├── enums/        (ReservationStatus, MovementType, AdjustmentReasonCode)
├── exception/    (GlobalExceptionHandler, InsufficientStockException, ErrorCode)
├── mapper/       (InventoryMapper, ReservationMapper)
├── repository/
│   ├── InventoryRepository.java
│   ├── InventoryReservationRepository.java
│   └── StockMovementRepository.java
├── service/
│   ├── StockService.java
│   ├── ReservationService.java
│   ├── ReservationExpirySweeper.java
│   ├── MovementLedger.java
│   ├── AvailabilityService.java
│   └── LowStockNotifier.java
├── messaging/
│   ├── outbox/   (OutboxEvent, OutboxRepository, OutboxRelay)
│   ├── producer/InventoryEventPublisher.java
│   └── consumer/ (ProductEventListener.java, SellerLifecycleListener.java)
└── util/         (QuantityValidator, ReservationKeyFactory)
```

## 4. Database design

Database: `inventory_db`. Three domain tables plus standard technical tables.

### 4.1 `inventory`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| seller_id | UUID | — | — | No | — | indexed, no FK | External seller reference |
| product_id | UUID | — | — | No | — | indexed, no FK | External product reference |
| sku | VARCHAR(64) | — | — | No | — | `UNIQUE (seller_id, sku)` | Stock-keeping unit |
| on_hand_quantity | INT | — | — | No | `0` | `CHECK (on_hand_quantity >= 0)` | Physical sellable units |
| reserved_quantity | INT | — | — | No | `0` | `CHECK (reserved_quantity >= 0 AND reserved_quantity <= on_hand_quantity)` | Held for checkouts |
| available_quantity | INT | — | — | No | generated | `GENERATED ALWAYS AS (on_hand_quantity - reserved_quantity) STORED` | Sellable now |
| low_stock_threshold | INT | — | — | No | `5` | `CHECK (low_stock_threshold >= 0)` | Alert threshold |
| version | BIGINT | — | — | No | `0` | Optimistic lock | Concurrency |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Indexes: `uq_inventory_seller_sku UNIQUE (seller_id, sku)`, `uq_inventory_public_id`, `ix_inventory_sku (sku)`, `ix_inventory_low_stock (seller_id) WHERE available_quantity <= low_stock_threshold`.

Sample record:

| seller_id | sku | on_hand | reserved | available |
|---|---|---|---|---|
| `7b3e9c44-...` | `PRIYA-SAREE-INDIGO-01` | 25 | 3 | 22 |

The reservation update that makes oversell impossible:

```sql
UPDATE inventory
   SET reserved_quantity = reserved_quantity + :qty,
       updated_at = now()
 WHERE seller_id = :sellerId
   AND sku = :sku
   AND (on_hand_quantity - reserved_quantity) >= :qty;
-- 0 rows updated ⇒ insufficient stock; roll back the whole reservation
```

### 4.2 `inventory_reservations`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Reservation ID returned to Order |
| reservation_key | VARCHAR(140) | — | — | No | — | `UNIQUE` | Idempotency key, `{orderId}:{sku}` |
| order_id | UUID | — | — | No | — | indexed, no FK | Checkout attempt |
| seller_order_id | UUID | — | — | Yes | NULL | — | Filled when the seller order exists |
| seller_id | UUID | — | — | No | — | — | Seller |
| sku | VARCHAR(64) | — | — | No | — | — | Reserved SKU |
| quantity | INT | — | — | No | — | `CHECK (quantity > 0)` | Reserved units |
| status | VARCHAR(12) | — | — | No | `'REQUESTED'` | `CHECK (status IN ('REQUESTED','RESERVED','COMMITTED','RELEASED','EXPIRED','REJECTED'))` | Lifecycle |
| rejection_reason | VARCHAR(80) | — | — | Yes | NULL | — | e.g. `INSUFFICIENT_STOCK` |
| expires_at | TIMESTAMPTZ | — | — | No | — | — | TTL boundary |
| committed_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Commit time |
| released_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Release time |
| release_reason | VARCHAR(40) | — | — | Yes | NULL | — | `CANCELLED`, `PAYMENT_FAILED`, `EXPIRED`, `COMPENSATION` |
| version | BIGINT | — | — | No | `0` | Optimistic lock | Concurrency |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Indexes: `uq_inventory_reservations_key (reservation_key)`, `ix_reservations_order (order_id)`, `ix_reservations_active (status, expires_at) WHERE status = 'RESERVED'`, `ix_reservations_seller (seller_id, created_at DESC)`.

### 4.3 `stock_movements`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID and ordering |
| inventory_id | BIGINT | — | `inventory.id` | No | — | `ON DELETE RESTRICT` | Stock row |
| seller_id | UUID | — | — | No | — | — | Denormalised for queries |
| sku | VARCHAR(64) | — | — | No | — | — | Denormalised for queries |
| movement_type | VARCHAR(24) | — | — | No | — | `CHECK (movement_type IN ('STOCK_IN','STOCK_ADJUSTMENT','RESERVATION','RESERVATION_RELEASE','RESERVATION_COMMIT','RETURN'))` | Kind |
| quantity_delta | INT | — | — | No | — | `CHECK (quantity_delta <> 0)` | Signed change to on-hand (0 for pure reservation holds) |
| on_hand_after | INT | — | — | No | — | `CHECK (on_hand_after >= 0)` | Snapshot |
| reserved_after | INT | — | — | No | — | `CHECK (reserved_after >= 0)` | Snapshot |
| reason_code | VARCHAR(32) | — | — | Yes | NULL | — | Adjustment reason |
| reason | VARCHAR(255) | — | — | Yes | NULL | — | Free text |
| actor_auth_user_id | UUID | — | — | Yes | NULL | — | Human actor, if any |
| actor_role | VARCHAR(20) | — | — | Yes | NULL | — | Role at the time |
| reference_type | VARCHAR(24) | — | — | Yes | NULL | — | `ORDER`, `RESERVATION`, `MANUAL` |
| reference_id | UUID | — | — | Yes | NULL | — | Related entity |
| occurred_at | TIMESTAMPTZ | — | — | No | `now()` | — | Event time |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Row creation |

Indexes: `ix_stock_movements_inventory (inventory_id, occurred_at DESC)`, `ix_stock_movements_reference (reference_type, reference_id)`.

Reservation movements record `quantity_delta = 0` because reservation changes `reserved`, not `on_hand`; the snapshots make the hold visible in the ledger.

### 4.4 Business validations

1. `(seller_id, sku)` is unique.
2. `reserved_quantity <= on_hand_quantity` always, enforced by a check constraint and by the conditional update.
3. A reservation key is unique, making reservation retries harmless.
4. Commit reduces both on-hand and reserved by the same quantity.
5. Release reduces reserved only.
6. Movements are append-only.
7. An expired reservation can never be committed.

## 5. Entity relationship diagram

```mermaid
erDiagram
    INVENTORY ||--o{ INVENTORY_RESERVATIONS : "held by"
    INVENTORY ||--o{ STOCK_MOVEMENTS : "ledger"

    INVENTORY {
        bigint id PK
        uuid public_id UK
        uuid seller_id
        varchar sku
        int on_hand_quantity
        int reserved_quantity
        int available_quantity
    }
    INVENTORY_RESERVATIONS {
        bigint id PK
        uuid public_id UK
        varchar reservation_key UK
        uuid order_id
        varchar sku
        int quantity
        varchar status
        timestamptz expires_at
    }
    STOCK_MOVEMENTS {
        bigint id PK
        bigint inventory_id FK
        varchar movement_type
        int quantity_delta
        int on_hand_after
        int reserved_after
    }
```

## 6. API documentation

Base path `/api/v1`. Endpoint count: **9** (5 seller/admin, 4 internal).

### 6.1 Endpoint summary

| # | Method | Endpoint | Description | Auth | Authorization |
|---|---|---|---|---|---|
| 1 | GET | `/inventory` | List own stock | Yes | `SELLER`, `ADMIN` |
| 2 | GET | `/inventory/{sku}` | Stock for one SKU | Yes | Owner seller, `ADMIN` |
| 3 | POST | `/inventory` | Create stock record | Yes | `SELLER` owner |
| 4 | POST | `/inventory/{sku}/adjust` | Adjust on-hand | Yes | `SELLER` owner, `ADMIN` |
| 5 | GET | `/inventory/{sku}/movements` | Movement ledger | Yes | Owner, `ADMIN` |
| 6 | GET | `/internal/v1/inventory/availability?skus=` | Availability snapshot | Yes | Cart, Order |
| 7 | POST | `/internal/v1/inventory/reservations` | Reserve for checkout | Yes | Order Service |
| 8 | POST | `/internal/v1/inventory/reservations/{reservationId}/commit` | Commit after payment | Yes | Order Service |
| 9 | POST | `/internal/v1/inventory/reservations/{reservationId}/release` | Release | Yes | Order Service |

### 6.2 Create stock

`POST /api/v1/inventory`

```json
{ "sku": "PRIYA-SAREE-INDIGO-01", "initialQuantity": 25, "lowStockThreshold": 5 }
```

`201 Created`

```json
{
  "data": {
    "inventoryId": "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b",
    "sku": "PRIYA-SAREE-INDIGO-01",
    "onHandQuantity": 25,
    "reservedQuantity": 0,
    "availableQuantity": 25,
    "lowStockThreshold": 5
  },
  "meta": { "correlationId": "..." }
}
```

### 6.3 Adjust

`POST /api/v1/inventory/PRIYA-SAREE-INDIGO-01/adjust`

```json
{ "delta": -2, "reasonCode": "DAMAGE", "reason": "Two units damaged in storage" }
```

`200 OK`

```json
{
  "data": {
    "sku": "PRIYA-SAREE-INDIGO-01",
    "onHandQuantity": 23,
    "reservedQuantity": 3,
    "availableQuantity": 20,
    "movementId": 118
  }
}
```

Errors: `422 INSUFFICIENT_ON_HAND`, `400 VALIDATION_ERROR`, `404 SKU_NOT_FOUND`.

### 6.4 Reserve

`POST /internal/v1/inventory/reservations`
Headers: `Idempotency-Key: 4d2f1c0e-...`, `X-Caller-Service: order-service`

```json
{
  "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
  "ttlMinutes": 15,
  "lines": [
    { "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55", "sku": "PRIYA-SAREE-INDIGO-01", "quantity": 1 },
    { "sellerId": "c14a2b3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d", "sku": "KRAFT-MUG-350", "quantity": 2 }
  ]
}
```

`201 Created`

```json
{
  "data": {
    "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "status": "RESERVED",
    "expiresAt": "2026-12-08T10:15:00Z",
    "reservations": [
      { "reservationId": "aa11...", "sku": "PRIYA-SAREE-INDIGO-01", "quantity": 1, "status": "RESERVED" },
      { "reservationId": "bb22...", "sku": "KRAFT-MUG-350", "quantity": 2, "status": "RESERVED" }
    ]
  }
}
```

Insufficient stock:

`409 Conflict`

```json
{
  "timestamp": "2026-12-08T10:00:05Z",
  "status": 409,
  "code": "INSUFFICIENT_STOCK",
  "message": "One or more lines cannot be reserved",
  "path": "/internal/v1/inventory/reservations",
  "correlationId": "...",
  "fieldErrors": [
    { "field": "lines[1].sku", "code": "INSUFFICIENT_STOCK", "message": "Requested 2, available 0" }
  ]
}
```

No reservation row survives a failure; the transaction rolls back entirely.

### 6.5 Commit and release

`POST /internal/v1/inventory/reservations/{reservationId}/commit` → `200` with `status: COMMITTED`, `onHandQuantity` and `reservedQuantity`.

`POST /internal/v1/inventory/reservations/{reservationId}/release`

```json
{ "reason": "PAYMENT_FAILED" }
```

`200` with `status: RELEASED`. Repeating either call returns `200` with the current state.

### 6.6 Availability

`GET /internal/v1/inventory/availability?sellerId=...&skus=A,B,C`

```json
{
  "data": [
    { "sku": "PRIYA-SAREE-INDIGO-01", "sellerId": "7b3e...", "availableQuantity": 22, "status": "IN_STOCK" },
    { "sku": "KRAFT-MUG-350", "sellerId": "c14a...", "availableQuantity": 0, "status": "OUT_OF_STOCK" },
    { "sku": "UNKNOWN-SKU", "sellerId": "7b3e...", "availableQuantity": 0, "status": "UNKNOWN" }
  ]
}
```

Status values: `IN_STOCK`, `LOW_STOCK`, `OUT_OF_STOCK`, `UNKNOWN`.

### 6.7 Pagination

`GET /api/v1/inventory?lowStock=true&page=0&size=20&sort=availableQuantity,asc`. Allowed sort: `availableQuantity`, `updatedAt`, `sku`. Maximum size 100.

## 7. Kafka events

### 7.1 Produced

Topic `slicko.inventory.inventory.v1`, key = `sku` (with seller in payload) `Proposed`; alternatively key = `sellerId:sku` to preserve per-SKU ordering. The documented key is `sellerId:sku`.

| Event | Trigger | Payload |
|---|---|---|
| `INVENTORY_RESERVED` | Reservation committed | `orderId, reservations[], expiresAt` |
| `INVENTORY_REJECTED` | Reservation failed | `orderId, rejectedLines[{sku, requested, available}]` |
| `INVENTORY_COMMITTED` | Commit succeeded | `orderId, reservations[]` |
| `INVENTORY_RELEASED` | Release or expiry | `orderId, reservationIds[], reason` |
| `STOCK_ADJUSTED` | Manual adjustment | `sellerId, sku, delta, onHandAfter, reasonCode, actorAuthUserId` |
| `LOW_STOCK_THRESHOLD_REACHED` | Availability crosses threshold | `sellerId, sku, availableQuantity, threshold` |

### 7.2 Consumed

| Topic | Event | Effect |
|---|---|---|
| `slicko.order.order.v1` | `ORDER_CANCELLED` | Safety net: release any still-reserved lines for that order |
| `slicko.payment.payment.v1` | `PAYMENT_FAILED`, `PAYMENT_EXPIRED` | Safety net: release reservations for that order |
| `slicko.catalog.product.v1` | `PRODUCT_DEACTIVATED` | No stock change; prevents new reservations via eligibility checks at Order |
| `slicko.seller.seller.v1` | `SELLER_SUSPENDED` | Block seller stock adjustments until reinstated |

The primary release path is the synchronous Order call; the event consumers are a safety net for missed calls and are idempotent because release is a no-op on an already released reservation.

## 8. Service communication

| Direction | Counterpart | Mechanism | Purpose | Failure |
|---|---|---|---|---|
| Outbound | Catalog | `GET /internal/v1/products/variants/{sku}` | Validate SKU ownership on stock creation | Reject creation |
| Outbound | Seller | Eligibility | Gate seller stock actions | Reject action |
| Outbound | Order | Events | Reservation outcomes | Order's saga also has synchronous responses |
| Inbound | Order | Reserve / commit / release | Checkout lifecycle | Order compensates or retries |
| Inbound | Cart | Availability | Display hints | Cart shows unknown |

## 9. Security

| Concern | Rule |
|---|---|
| Seller isolation | Stock rows are filtered by the resolved `sellerId`; another seller's SKU returns `404` |
| Internal-only writes | Reserve, commit and release exist only under `/internal/v1` |
| Caller allowlist | Only Order Service may reserve; `X-Caller-Service` enforced |
| Admin scope | `stock.adjust.any` required for cross-seller adjustment |
| Audit | Every adjustment records actor, reason and resulting quantities |
| Integrity | Conditional SQL, check constraints and unique reservation keys prevent oversell and double-commit |
| No Redis truth | Redis is never used for stock decisions |

## 10. Business workflows and state transitions

### 10.1 Reservation status model

```mermaid
stateDiagram-v2
    [*] --> REQUESTED: reservation received
    REQUESTED --> RESERVED: stock updated
    REQUESTED --> REJECTED: insufficient stock
    RESERVED --> COMMITTED: payment verified
    RESERVED --> RELEASED: checkout failed or cancelled
    RESERVED --> EXPIRED: TTL elapsed
    COMMITTED --> [*]
    RELEASED --> [*]
    EXPIRED --> [*]
    REJECTED --> [*]
```

`EXPIRED` is a terminal outcome that also releases the stock; it is distinct from `RELEASED` so reporting can tell voluntary from automatic release.

### 10.2 Reservation under concurrency

```mermaid
sequenceDiagram
    autonumber
    participant O1 as Checkout A
    participant O2 as Checkout B
    participant I as Inventory
    participant D as inventory_db
    O1->>I: reserve 1 of SKU (available 1)
    O2->>I: reserve 1 of SKU (available 1)
    I->>D: UPDATE ... WHERE available >= 1 (A)
    D-->>I: 1 row
    I->>D: UPDATE ... WHERE available >= 1 (B)
    D-->>I: 0 rows
    I-->>O1: 201 RESERVED
    I-->>O2: 409 INSUFFICIENT_STOCK
    Note over D: row-level lock serialises the two updates; no oversell
```

### 10.3 Commit, release and expiry

```mermaid
flowchart TD
    A["RESERVED"] --> B{"Payment verified?"}
    B -- Yes --> C["COMMIT: on_hand -= qty, reserved -= qty"]
    B -- "No / failed" --> D["RELEASE: reserved -= qty"]
    A --> E{"expires_at passed?"}
    E -- Yes --> F["Sweep: EXPIRED + release"]
    C --> G["INVENTORY_COMMITTED"]
    D --> H["INVENTORY_RELEASED"]
    F --> H
```

### 10.4 Late payment after expiry

If payment is captured after the reservation expired, the commit is refused with `409 RESERVATION_NOT_ACTIVE`. Order then either re-reserves successfully or initiates a refund. Inventory never silently re-creates a reservation for an expired order; a re-reservation must come as a new, explicit request.

## 11. Testing strategy

| Level | Cases |
|---|---|
| Unit | Quantity validation; movement type rules; threshold crossing detection; reservation key construction |
| Service | Reserve → commit; reserve → release; expiry sweep; adjustment below reserved rejected; low-stock event on crossing only |
| Concurrency | Two parallel reservations for the last unit: exactly one succeeds; parallel adjust and reserve do not corrupt totals |
| Controller | All 9 endpoints; seller isolation; internal caller allowlist; idempotent replay returns the original response |
| Repository | Generated `available_quantity` correctness; partial index on active reservations; unique reservation key |
| Integration | Flyway from empty; movement ledger reconciliation: `on_hand = sum(deltas)` for non-reservation movements |
| Kafka | `ORDER_CANCELLED` releases; duplicate delivery releases once; DLT on malformed payload |
| Negative | Commit an expired reservation; release twice; adjust by zero; reserve a SKU with no stock row; reserve 11 units |

## 12. Operational notes

| Concern | Note |
|---|---|
| Expiry sweep | Runs every minute `Proposed`, batch size 200, one transaction per reservation |
| Reconciliation | A scheduled report compares `on_hand` with the movement ledger sum and raises an alert on mismatch `Proposed` |
| Clock | All TTLs use database time, not application time, to avoid drift between instances |
