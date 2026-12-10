# Kafka Events

**Purpose:** the complete event catalogue, the envelope all events share, and the delivery, idempotency and recovery rules every producer and consumer follows.

**Related:** [api-contracts.md](api-contracts.md) · [integration-workflows.md](integration-workflows.md) · [service-communication.md](../01-ARCHITECTURE/service-communication.md)

## Table of contents

1. [Event architecture](#1-event-architecture)
2. [Topic naming and partitioning](#2-topic-naming-and-partitioning)
3. [Event envelope](#3-event-envelope)
4. [Event catalogue](#4-event-catalogue)
5. [Payload reference](#5-payload-reference)
6. [Consumers and responsibilities](#6-consumers-and-responsibilities)
7. [Transactional outbox](#7-transactional-outbox)
8. [Consumer idempotency](#8-consumer-idempotency)
9. [Retries and dead-letter topics](#9-retries-and-dead-letter-topics)
10. [Ordering and late events](#10-ordering-and-late-events)
11. [Schema evolution](#11-schema-evolution)
12. [Replay procedure](#12-replay-procedure)
13. [Security and privacy](#13-security-and-privacy)
14. [Observability](#14-observability)

---

## 1. Event architecture

```mermaid
flowchart LR
    subgraph Producers
        A["auth"]
        US["user"]
        SE["seller"]
        CA["catalog"]
        IN["inventory"]
        OR["order"]
        PA["payment"]
        CO["commission"]
        SH["shipping"]
    end
    subgraph Bus["Kafka"]
        T1[("slicko.auth.user.v1")]
        T2[("slicko.user.profile.v1")]
        T3[("slicko.seller.seller.v1")]
        T4[("slicko.catalog.product.v1")]
        T5[("slicko.inventory.inventory.v1")]
        T6[("slicko.order.order.v1")]
        T7[("slicko.payment.payment.v1")]
        T8[("slicko.commission.commission.v1")]
        T9[("slicko.shipping.shipment.v1")]
        T10[("slicko.notification.notification.v1")]
    end
    subgraph Consumers
        C1["auth"]
        C2["user"]
        C3["cart"]
        C4["catalog"]
        C5["inventory"]
        C6["order"]
        C7["payment"]
        C8["commission"]
        C9["shipping"]
        C10["notification"]
    end
    A --> T1
    US --> T2
    SE --> T3
    CA --> T4
    IN --> T5
    OR --> T6
    PA --> T7
    CO --> T8
    SH --> T9
    C10 --> T10
    T1 --> C2 & C3 & C10
    T3 --> C1 & C4 & C5 & C6 & C10
    T4 --> C3 & C5 & C10
    T5 --> C6 & C10
    T6 --> C7 & C8 & C9 & C10
    T7 --> C6 & C8 & C10
    T8 --> C10
    T9 --> C6 & C8 & C10
```

Rules that follow from the architecture:

- One topic family per producing aggregate; a producer never writes to another service's topic.
- Cart publishes nothing; it is a private view.
- Notification publishes only its own failure event.
- Every consumer is independent; adding one never requires a producer change.

## 2. Topic naming and partitioning

| Element | Convention | Example |
|---|---|---|
| Topic | `slicko.<domain>.<aggregate>.v<version>` | `slicko.order.order.v1` |
| Retry topic | `<topic>.retry` | `slicko.order.order.v1.retry` |
| Dead-letter topic | `<topic>.dlt` | `slicko.order.order.v1.dlt` |
| Consumer group | `<service-name>` | `commission-service` |
| Message key | The aggregate's public ID, or a composite where a sub-aggregate is the unit | `orderId`, `sellerId:sku` |

| Topic | Key | Ordering guarantee |
|---|---|---|
| `slicko.auth.user.v1` | user `public_id` | Per user |
| `slicko.user.profile.v1` | customer `public_id` | Per customer |
| `slicko.seller.seller.v1` | seller `public_id` | Per seller |
| `slicko.catalog.product.v1` | product `public_id` | Per product |
| `slicko.inventory.inventory.v1` | `sellerId:sku` | Per SKU |
| `slicko.order.order.v1` | order `public_id` | Per order |
| `slicko.payment.payment.v1` | order `public_id` | Per order |
| `slicko.commission.commission.v1` | seller `public_id` | Per seller |
| `slicko.shipping.shipment.v1` | seller-order `public_id` | Per seller order |
| `slicko.notification.notification.v1` | notification `public_id` | Per notification |

Partition count is an operational choice `Proposed` (start with 6 per topic, scale by throughput). Because ordering is only guaranteed within a partition, the key choice above is what makes per-order and per-SKU ordering correct.

## 3. Event envelope

Every event, without exception:

```json
{
  "eventId": "0c9d8e71-2a4b-4f6e-8d13-7b5c4a3e2f10",
  "eventType": "SELLER_ORDER_CONFIRMED",
  "aggregateId": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
  "occurredAt": "2026-12-08T10:01:12Z",
  "version": 1,
  "correlationId": "3f1c9a52-8d1e-4a44-9a4e-8f0b0c7d2a11",
  "payload": {}
}
```

| Field | Type | Rules |
|---|---|---|
| `eventId` | UUID string | Generated once at outbox insert; the deduplication key |
| `eventType` | string | Upper snake case, unique across the platform, stable forever |
| `aggregateId` | string | Public ID of the aggregate; matches the message key where a single aggregate is addressed |
| `occurredAt` | ISO-8601 UTC | When the business fact happened, not when it was published |
| `version` | integer | Payload schema version, starting at 1 |
| `correlationId` | string | The request or job that caused it |
| `payload` | object | Event-specific; no envelope fields repeated inside |

Kafka headers carried alongside:

| Header | Value |
|---|---|
| `eventId` | Same as the body, for filtering without deserialisation |
| `eventType` | Same as the body |
| `correlationId` | Same as the body |
| `producer` | Service name |
| `attempt` | Present on retry and DLT messages |

Rules:

1. The envelope never changes shape without a platform-wide decision.
2. `payload` never contains secrets, tokens, full card data, or personal data beyond what the consumer needs.
3. Money is integer paise with a `currency` sibling field.
4. Timestamps are UTC; no local times.
5. An event is immutable once published.

## 4. Event catalogue

**50 event types across 10 topics.** Every row states producer, consumers, trigger and the idempotency anchor.

### 4.1 Auth — `slicko.auth.user.v1`

| Event | Consumers | Trigger | Idempotency anchor |
|---|---|---|---|
| `USER_REGISTERED` | User, Notification | Registration committed | `eventId`; unique `auth_user_id` downstream |
| `USER_EMAIL_VERIFIED` | User, Notification | Verification token consumed | `eventId`; boolean set |
| `PASSWORD_RESET_COMPLETED` | Notification | Reset committed | `eventId` |
| `ACCOUNT_LOCKED` | Notification | Lockout threshold reached | `eventId` |
| `USER_ROLE_CHANGED` | Notification, Order (audit) | Admin role change or seller projection change | `eventId`; role state is idempotent |

### 4.2 User — `slicko.user.profile.v1`

| Event | Consumers | Trigger | Idempotency anchor |
|---|---|---|---|
| `CUSTOMER_PROFILE_CREATED` | Notification | Profile created from registration | `eventId`; unique `auth_user_id` |

### 4.3 Seller — `slicko.seller.seller.v1`

| Event | Consumers | Trigger | Idempotency anchor |
|---|---|---|---|
| `SELLER_APPLICATION_SUBMITTED` | Notification | Application committed | `eventId` |
| `SELLER_APPROVED` | Auth, Catalog, Inventory, Order, Notification | Approval committed | `eventId`; role grant idempotent |
| `SELLER_REJECTED` | Notification, Auth (revoke if any) | Rejection committed | `eventId` |
| `SELLER_SUSPENDED` | Auth, Catalog, Inventory, Order, Shipping, Notification | Suspension committed | `eventId`; status updates idempotent |
| `SELLER_REINSTATED` | Auth, Catalog, Notification | Reinstatement committed | `eventId` |
| `SELLER_DEACTIVATED` | Auth, Catalog, Inventory, Order, Shipping, Notification | Deactivation committed | `eventId` |

### 4.4 Catalog — `slicko.catalog.product.v1`

| Event | Consumers | Trigger | Idempotency anchor |
|---|---|---|---|
| `PRODUCT_CREATED` | Cart, Inventory, Notification | Draft created | `eventId` |
| `PRODUCT_UPDATED` | Cart, Notification | Active product edited | `eventId`; stale marking is idempotent |
| `PRODUCT_SUBMITTED_FOR_REVIEW` | Notification | Submission | `eventId` |
| `PRODUCT_APPROVED` | Cart, Notification | Moderation approved | `eventId` |
| `PRODUCT_REJECTED` | Cart, Notification | Moderation rejected | `eventId` |
| `PRODUCT_ACTIVATED` | Cart, Inventory | Reactivated | `eventId` |
| `PRODUCT_DEACTIVATED` | Cart, Inventory | Seller or admin deactivated | `eventId` |

### 4.5 Inventory — `slicko.inventory.inventory.v1`

| Event | Consumers | Trigger | Idempotency anchor |
|---|---|---|---|
| `INVENTORY_RESERVED` | Order | Reservation committed | `eventId`; reservation key |
| `INVENTORY_REJECTED` | Order | Reservation refused | `eventId` |
| `INVENTORY_COMMITTED` | Order (audit) | Commit after payment | `eventId`; reservation state |
| `INVENTORY_RELEASED` | Order (audit) | Release or expiry | `eventId`; reservation state |
| `STOCK_ADJUSTED` | Notification (optional) | Manual adjustment | `eventId` |
| `LOW_STOCK_THRESHOLD_REACHED` | Notification | Availability crosses threshold | `eventId`; fires on crossing only |

### 4.6 Order — `slicko.order.order.v1`

| Event | Consumers | Trigger | Idempotency anchor |
|---|---|---|---|
| `ORDER_CREATED` | Payment, Notification, Inventory (audit) | Order written before payment | `eventId`; order ID |
| `ORDER_CONFIRMED` | Shipping, Payment (audit), Notification | Verified payment | `eventId`; transition guard |
| `SELLER_ORDER_CONFIRMED` | Commission, Shipping, Notification | Per seller order confirmation | `eventId`; unique `seller_order_id` in Commission |
| `SELLER_ORDER_STATUS_CHANGED` | Notification, Commission | Any seller-order transition | `eventId`; transition guard |
| `ORDER_PARTIALLY_FULFILLED` | Notification | First seller order shipped | `eventId` |
| `ORDER_COMPLETED` | Commission, Notification | All seller orders delivered | `eventId` |
| `ORDER_CANCELLED` | Inventory, Payment, Commission, Notification | Cancellation committed | `eventId`; status transitions idempotent |
| `ORDER_REFUND_PENDING` | Payment, Notification | Refund requested | `eventId`; refund idempotency key |
| `ORDER_REFUNDED` | Commission, Notification | Refund confirmed | `eventId`; ledger uniqueness |

### 4.7 Payment — `slicko.payment.payment.v1`

| Event | Consumers | Trigger | Idempotency anchor |
|---|---|---|---|
| `PAYMENT_INITIATED` | Order (audit), Notification | Gateway order created | `eventId` |
| `PAYMENT_SUCCESSFUL` | Order, Commission, Notification | Verified capture | `eventId`; order transition guard |
| `PAYMENT_FAILED` | Order, Notification | Gateway failure | `eventId` |
| `PAYMENT_EXPIRED` | Order | Expiry or order cancellation | `eventId` |
| `REFUND_INITIATED` | Order, Notification | Refund row created | `eventId`; refund key |
| `REFUND_COMPLETED` | Order, Commission, Notification | Gateway confirms refund | `eventId`; refund state |
| `REFUND_FAILED` | Order, Notification | Refund attempt failed | `eventId` |

### 4.8 Commission — `slicko.commission.commission.v1`

| Event | Consumers | Trigger | Idempotency anchor |
|---|---|---|---|
| `COMMISSION_CALCULATED` | Notification, Order (audit) | Commission posted | `eventId`; unique `seller_order_id` |
| `COMMISSION_ADJUSTED` | Notification | Reversal or manual adjustment | `eventId`; ledger uniqueness |
| `SETTLEMENT_CREATED` | Notification | Batch created | `eventId` |
| `SETTLEMENT_PAID` | Notification | Batch marked paid | `eventId`; settlement state |

### 4.9 Shipping — `slicko.shipping.shipment.v1`

| Event | Consumers | Trigger | Idempotency anchor |
|---|---|---|---|
| `SHIPMENT_CREATED` | Order, Notification | Shipment written | `eventId` |
| `ORDER_SHIPPED` | Order, Commission, Notification | First dispatch | `eventId`; seller-order transition |
| `ORDER_DELIVERED` | Order, Commission, Notification | Delivery recorded | `eventId`; terminal state |
| `SHIPMENT_DELIVERY_FAILED` | Order, Notification | Failed attempt | `eventId` |

### 4.10 Notification — `slicko.notification.notification.v1`

| Event | Consumers | Trigger | Idempotency anchor |
|---|---|---|---|
| `NOTIFICATION_PERMANENTLY_FAILED` | Operations alerting | Retries exhausted | `eventId` |

## 5. Payload reference

Selected payloads; every event's fields are also listed in its producing service document.

### 5.1 `SELLER_APPROVED`

```json
{
  "eventId": "0c9d8e71-2a4b-4f6e-8d13-7b5c4a3e2f10",
  "eventType": "SELLER_APPROVED",
  "aggregateId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
  "occurredAt": "2026-12-08T11:00:00Z",
  "version": 1,
  "correlationId": "3f1c9a52-8d1e-4a44-9a4e-8f0b0c7d2a11",
  "payload": {
    "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
    "authUserId": "4f7c2b1e-9a3d-4c21-8b55-2e6f7a9c0d11",
    "businessName": "Priya Handlooms",
    "fulfilmentType": "SELLER_FULFILLED",
    "approvedAt": "2026-12-08T11:00:00Z",
    "approvedBy": "0d5f..."
  }
}
```

### 5.2 `SELLER_ORDER_CONFIRMED`

```json
{
  "eventId": "5b4c3d2e-1f0a-4b9c-8d7e-6f5a4b3c2d1e",
  "eventType": "SELLER_ORDER_CONFIRMED",
  "aggregateId": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
  "occurredAt": "2026-12-08T10:01:12Z",
  "version": 1,
  "correlationId": "3f1c9a52-8d1e-4a44-9a4e-8f0b0c7d2a11",
  "payload": {
    "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "sellerOrderId": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
    "sellerOrderNumber": "SO-2026-000123-A",
    "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
    "fulfilmentType": "SELLER_FULFILLED",
    "currency": "INR",
    "subtotalPaise": 249900,
    "discountPaise": 0,
    "taxPaise": 0,
    "shippingPaise": 0,
    "totalPaise": 249900,
    "items": [
      {
        "sku": "PRIYA-SAREE-INDIGO-01",
        "productName": "Handwoven Cotton Saree",
        "quantity": 1,
        "unitPricePaise": 249900,
        "taxRateBps": 500,
        "lineTotalPaise": 249900
      }
    ]
  }
}
```

### 5.3 `PAYMENT_SUCCESSFUL`

```json
{
  "eventId": "7f6e5d4c-3b2a-4c1d-9e8f-0a1b2c3d4e5f",
  "eventType": "PAYMENT_SUCCESSFUL",
  "aggregateId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
  "occurredAt": "2026-12-08T10:01:12Z",
  "version": 1,
  "correlationId": "3f1c9a52-8d1e-4a44-9a4e-8f0b0c7d2a11",
  "payload": {
    "paymentId": "e2d1c0b9-8a7f-4e6d-8c5b-4a3f2e1d0c9b",
    "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "amountPaise": 764700,
    "currency": "INR",
    "gateway": "RAZORPAY",
    "gatewayPaymentId": "pay_Nq1xYzDEF456",
    "method": "upi",
    "capturedAt": "2026-12-08T10:01:10Z"
  }
}
```

### 5.4 `ORDER_DELIVERED`

```json
{
  "eventId": "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d",
  "eventType": "ORDER_DELIVERED",
  "aggregateId": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
  "occurredAt": "2026-12-11T11:05:00Z",
  "version": 1,
  "correlationId": "b7a6c5d4-3e2f-4a1b-9c8d-7e6f5a4b3c2d",
  "payload": {
    "shipmentId": "f1e2d3c4-b5a6-4978-8a1b-2c3d4e5f6a7b",
    "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "sellerOrderId": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
    "deliveredAt": "2026-12-11T11:05:00Z"
  }
}
```

### 5.5 `REFUND_COMPLETED`

```json
{
  "eventId": "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d",
  "eventType": "REFUND_COMPLETED",
  "aggregateId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
  "occurredAt": "2026-12-08T12:30:05Z",
  "version": 1,
  "correlationId": "c1d2e3f4-5a6b-4c7d-8e9f-0a1b2c3d4e5f",
  "payload": {
    "refundId": "11aa22bb-33cc-4dd4-9ee5-ff6677889900",
    "paymentId": "e2d1c0b9-8a7f-4e6d-8c5b-4a3f2e1d0c9b",
    "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "sellerOrderId": "b2c3d4e5-f6a7-4b8c-9d0e-1f2a3b4c5d6e",
    "amountPaise": 514800,
    "currency": "INR",
    "processedAt": "2026-12-08T12:30:05Z"
  }
}
```

## 6. Consumers and responsibilities

| Consumer group | Consumes | Responsibility |
|---|---|---|
| `auth-service` | Seller lifecycle | Keep the `SELLER` role projection aligned with seller status |
| `user-service` | Auth | Create and verify the customer profile |
| `seller-service` | Auth | Record registration for applicant validation |
| `catalog-service` | Seller lifecycle | Deactivate products when a seller is suspended or deactivated |
| `inventory-service` | Order, Payment, Catalog, Seller | Safety-net release; block suspended sellers' stock actions |
| `cart-service` | Catalog, Seller | Mark cart lines stale or ineligible |
| `order-service` | Payment, Shipping, Inventory | Confirm, cancel, fulfil and refund; saga safety net |
| `payment-service` | Order | Expire payments for cancelled orders; refund safety net |
| `commission-service` | Order, Payment, Seller | Accrual, eligibility, reversal; block settlements for suspended sellers |
| `shipping-service` | Order | Pre-create platform-arranged shipments; cancel undispatched shipments |
| `notification-service` | All business topics | Render and send communications |

Each consumer has one group ID, its own offset, and no shared processing state with any other consumer.

## 7. Transactional outbox

```mermaid
sequenceDiagram
    autonumber
    participant S as Service
    participant D as Its database
    participant R as Outbox relay
    participant K as Kafka
    S->>D: BEGIN
    S->>D: write business state
    S->>D: insert outbox_events (PENDING)
    S->>D: COMMIT
    R->>D: select PENDING where next_attempt_at <= now()
    R->>K: publish (key = aggregateId)
    K-->>R: ack
    R->>D: status PUBLISHED, published_at
```

| Rule | Detail |
|---|---|
| Atomicity | The outbox row is written in the same transaction as the state change |
| No dual write | A service never publishes to Kafka inside the business transaction directly |
| Ordering | The relay publishes in `id` order per aggregate, preserving key order |
| Failure | Publish failure increments `attempts`, sets `next_attempt_at` with exponential backoff, and leaves `PENDING` |
| Poison rows | After a threshold, status becomes `FAILED` and an alert fires; the row is kept for diagnosis |
| Retention | Published rows are retained for a period (PD-40) for audit and replay reference |
| Multiple instances | The relay uses a database advisory lock or a single-writer leader so rows are not published twice `Proposed` |

Duplicate publication is possible (publish succeeded, acknowledgement lost). That is why consumers must be idempotent; the contract is at-least-once delivery with exactly-once effects.

## 8. Consumer idempotency

| Mechanism | Use |
|---|---|
| `processed_events (consumer_group, event_id)` unique | Default for every consumer |
| Natural unique constraint | `seller_commissions.seller_order_id`, `seller_earnings` uniqueness, `inventory_reservations.reservation_key` |
| Transition guard | A status change that is already in the target state is a no-op |
| Dedupe key | `notifications.dedupe_key`, `shipment_tracking.dedupe_key` |

Pattern:

```text
BEGIN
  INSERT INTO processed_events (consumer_group, event_id, event_type, processed_at)
    VALUES (:group, :eventId, :eventType, now());   -- duplicate ⇒ abort and ack
  <apply effect>
COMMIT
```

If the effect fails, the transaction rolls back and the offset is not committed, so the event is redelivered. If the effect succeeds but the offset commit fails, the redelivery is absorbed by the dedup row.

## 9. Retries and dead-letter topics

| Stage | Behaviour |
|---|---|
| In-consumer retry | 3 immediate attempts for transient failures such as a deadlock `Proposed` |
| Retry topic | `<topic>.retry` with delays of 1 s, 10 s, 1 min, 5 min, 30 min (5 attempts) |
| Dead letter | `<topic>.dlt` after the final attempt, preserving the original headers plus `attempt`, `errorClass`, `errorMessage`, `failedAt` |
| Manual retry | Operations replays the DLT after fixing the cause; the message keeps its original `eventId`, so consumers stay idempotent |
| Alerting | Any message reaching DLT raises an alert with the event type and aggregate ID |

Non-retryable conditions (go straight to DLT): malformed payload that cannot be deserialised, unknown `eventType`, schema version the consumer does not support.

## 10. Ordering and late events

| Situation | Handling |
|---|---|
| Events for one order arrive out of order | Consumers use state guards rather than assuming sequence; `PAYMENT_SUCCESSFUL` before the order commit is redelivered and applied later |
| A product event arrives before the SKU exists downstream | Consumer retries; if still unknown after the retry budget, it records the fact and alerts rather than inventing data |
| A delivery event arrives before shipment creation | Shipping rejects the transition; the producer corrects with a real event |
| Duplicate cancellation | Commission posts one reversal thanks to ledger uniqueness |
| A refund arrives after the seller was suspended | Ledger still adjusts; only new settlements are blocked |

No consumer relies on global ordering across topics. Cross-aggregate coordination is done by the orchestrating service (Order), not by assuming Kafka order.

## 11. Schema evolution

| Change | Allowed within a version |
|---|---|
| Add an optional payload field | Yes |
| Add a new event type | Yes |
| Add an enum value | Yes, if consumers ignore unknown values |
| Rename a field | No — add the new field, keep the old, deprecate |
| Remove a field | No — deprecate first, remove in a new version |
| Change a field's type or meaning | No — new event type or new version |
| Change the envelope | No — platform-wide decision |

Compatibility rules:

1. Consumers ignore unknown fields.
2. Producers never reuse a field name for a different meaning.
3. A breaking payload change publishes to `slicko.<domain>.<aggregate>.v2` and both versions run during migration.
4. Event contracts live in `contracts/events/` and are reviewed like APIs.
5. The `version` field in the envelope matches the topic version unless an additive evolution occurs within it.

## 12. Replay procedure

| Step | Action |
|---|---|
| 1 | Identify the topic, time window and consumer group affected |
| 2 | Confirm the consumer is idempotent for the window, or reset to a fresh consumer group that writes to a repaired projection |
| 3 | Pause the consumer, verify the fix (code or data) is deployed |
| 4 | Replay from the offset or time boundary with the same group ID |
| 5 | Watch `processed_events` growth and business invariants (stock, ledger, order state) |
| 6 | Confirm no duplicate side effects in payments, commissions or notifications |
| 7 | Record the replay in the incident log with topic, window and outcome |

Replay safety notes:

- Payments are never re-executed by replay; the consumer only updates local state from gateway-verified events.
- Notifications are safe to replay because of `dedupe_key`.
- Commission is safe because of unique `seller_order_id` and ledger uniqueness.
- Inventory release is safe because release is a no-op when already released.

## 13. Security and privacy

| Rule | Detail |
|---|---|
| No secrets in events | No tokens, passwords, card data or gateway secrets |
| Minimal personal data | Email and name only where a consumer needs them (notification, order receipt) |
| No address in general events | The full address stays in `order_db`; events carry IDs, not addresses |
| Internal only | Topics are not exposed outside the service network |
| Authorisation | Producer identity is fixed by topic ownership; a service cannot write another's topic |
| Audit | `eventId`, `correlationId` and `occurredAt` make every state change traceable |
| Retention | Topic retention is an operational choice; `order_db` and `payment_db` remain the systems of record |

## 14. Observability

| Signal | Detail |
|---|---|
| Producer | Outbox backlog (`PENDING` count and age), publish failures, publish latency |
| Consumer | Lag per group, processing duration, duplicate skips, DLT count |
| Correlation | `correlationId` in every log line and in the envelope |
| Business counters | Orders created, payments captured, refunds completed, commissions posted `Proposed` |
| Alerts | DLT non-empty, outbox age above threshold, consumer lag above threshold, payment captured with no confirmation |

Log line example:

```json
{
  "timestamp": "2026-12-08T10:01:12.412Z",
  "level": "INFO",
  "service": "order-service",
  "eventType": "PAYMENT_SUCCESSFUL",
  "eventId": "7f6e5d4c-...",
  "aggregateId": "3c9a8b7d-...",
  "correlationId": "3f1c9a52-...",
  "message": "Order confirmed from verified payment"
}
```
