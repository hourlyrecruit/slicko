# Service Communication

**Purpose:** define exactly which service calls which, synchronously or asynchronously, why, and what happens when a call fails.

**Related:** [system-architecture.md](system-architecture.md) · [microservices-overview.md](microservices-overview.md) · [../04-INTEGRATION/api-contracts.md](../04-INTEGRATION/api-contracts.md) · [../04-INTEGRATION/kafka-events.md](../04-INTEGRATION/kafka-events.md)

## Table of contents

1. [Principles](#1-principles)
2. [Communication matrix](#2-communication-matrix)
3. [Synchronous call catalogue](#3-synchronous-call-catalogue)
4. [Asynchronous event flows](#4-asynchronous-event-flows)
5. [Failure handling](#5-failure-handling)
6. [Timeouts, retries and circuit breaking](#6-timeouts-retries-and-circuit-breaking)
7. [Data ownership at the boundary](#7-data-ownership-at-the-boundary)
8. [Forbidden communication](#8-forbidden-communication)

---

## 1. Principles

| Principle | Consequence |
|---|---|
| Synchronous communication only when the caller needs the answer to continue | Checkout validation, price lookup, reservation, payment order creation |
| Asynchronous communication for state propagation | Confirmation, fulfilment, commission, notifications, visibility changes |
| The caller owns the timeout and the fallback | No service waits indefinitely on another |
| Consumers must be idempotent | Every consumer stores processed `eventId`s |
| No service reads another's database | Reads go through `/internal/v1/**` or events |
| Fail closed on money, stock and eligibility | If eligibility or stock cannot be confirmed, the operation fails; it does not guess |
| Degrade read paths, never write paths | A cached catalogue may serve a stale listing; checkout never proceeds on stale price or stock |

## 2. Communication matrix

Legend: **S** = synchronous REST call, **E** = asynchronous event consumption, — = no direct interaction.

| From ↓ / To → | Auth | User | Seller | Catalog | Inventory | Cart | Order | Payment | Commission | Shipping | Notification |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Auth** | — | E | S + E | — | — | — | — | — | — | — | E |
| **User** | E | — | — | — | — | — | — | — | — | — | E |
| **Seller** | S + E | E | — | E | E | — | E | — | — | — | E |
| **Catalog** | — | — | S + E | — | E | — | — | — | — | — | E |
| **Inventory** | — | — | E | E | — | — | E | E | — | — | E |
| **Cart** | — | — | — | S + E | S | — | — | — | — | — | — |
| **Order** | S | S | S | S | S + E | — | — | S + E | E | E | E |
| **Payment** | — | — | — | — | — | — | S + E | — | E | — | E |
| **Commission** | — | — | — | — | — | — | E | E | — | — | E |
| **Shipping** | — | — | — | — | — | — | S + E | — | — | — | E |
| **Notification** | — | — | — | — | — | — | — | — | — | — | — |

Rows are callers, columns are callees. `S + E` means the caller both calls synchronously in some flow and consumes events from that service.

## 3. Synchronous call catalogue

Internal endpoints are prefixed `/internal/v1` and are never exposed through the gateway.

| ID | Caller | Callee | Endpoint | Why | Failure behaviour |
|---|---|---|---|---|---|
| SC-01 | Auth | Seller | `GET /internal/v1/sellers/by-user/{authUserId}/eligibility` | Include current seller status in the token and reject login for a hard-blocked seller | Fail open for login but omit `SELLER` role; re-checked by every seller-facing service |
| SC-02 | Seller | Auth | `POST /internal/v1/auth/users/{authUserId}/roles/revoke` | Remove `SELLER` role on suspension/deactivation | Retried; the `SELLER_SUSPENDED` event is the reliable path |
| SC-03 | Catalog | Seller | `GET /internal/v1/sellers/{sellerId}/eligibility` | Confirm a seller may create or activate products | Reject the write with `422 SELLER_NOT_ELIGIBLE` |
| SC-04 | Cart | Catalog | `GET /internal/v1/products/variants?skus=...` | Refresh price, status and seller for cart lines | Serve cached line as stale, block checkout |
| SC-05 | Cart | Inventory | `GET /internal/v1/inventory/availability?skus=...` | Availability hint per SKU | Show `availability unknown`; checkout still validates |
| SC-06 | Order | Catalog | `POST /internal/v1/products/checkout-validation` | Authoritative price, tax metadata, product and seller snapshot data | Abort checkout with `503`/`422`; nothing is written |
| SC-07 | Order | Seller | `POST /internal/v1/sellers/eligibility/bulk` | Bulk eligibility for the distinct sellers in the cart | Abort checkout |
| SC-08 | Order | User | `GET /internal/v1/users/{authUserId}/addresses/{addressId}` | Validate and snapshot the delivery address | Abort checkout |
| SC-09 | Order | Inventory | `POST /internal/v1/inventory/reservations` | Reserve all order lines | Compensate: release any successful reservation, cancel checkout |
| SC-10 | Order | Inventory | `POST /internal/v1/inventory/reservations/{id}/release` | Compensation when the saga fails | Retried; expiry sweep is the safety net |
| SC-11 | Order | Payment | `POST /internal/v1/payments` | Create the gateway payment for the parent total | Keep the order in `PAYMENT_PENDING`, retry, then cancel and release |
| SC-12 | Order | Auth | `GET /internal/v1/auth/users/{authUserId}` | Resolve customer identity for the order and receipts | Abort checkout |
| SC-13 | Payment | Order | `GET /internal/v1/orders/{orderId}/payment-context` | Confirm amount and currency before creating a gateway order | Reject; never create a payment for an unverified amount |
| SC-14 | Shipping | Order | `GET /internal/v1/orders/seller-orders/{sellerOrderId}` | Confirm the seller order is confirmed and fetch snapshot data for the shipment | Reject shipment creation |
| SC-15 | Order | Shipping | `GET /internal/v1/shipments/by-seller-order/{sellerOrderId}` | Compose customer tracking view | Return order data with tracking marked unavailable |
| SC-16 | Inventory | Catalog | `GET /internal/v1/products/variants/{sku}` | Validate SKU existence when a stock record is created | Reject stock creation |
| SC-17 | Commission | Order | `GET /internal/v1/orders/seller-orders/{sellerOrderId}` | Fetch authoritative amounts if an event payload is insufficient | Event-driven path preferred; call is a repair tool |

### 3.1 Internal request headers

| Header | Meaning | Required |
|---|---|---|
| `Authorization` | Forwarded end-user JWT, or a service token for scheduled jobs | Yes |
| `X-Correlation-Id` | Propagated correlation identifier | Yes |
| `X-Caller-Service` | Calling service name, validated against an allowlist | Yes |
| `X-User-Id` | Authenticated user's public UUID, set only after local token validation | When acting for a user |
| `X-User-Roles` | Comma-separated roles, informational only | No |
| `Idempotency-Key` | Required on state-creating internal POSTs | Where stated |

Services re-validate the JWT and apply their own authorisation. `X-User-*` headers never authorise by themselves.

## 4. Asynchronous event flows

| Producer | Event | Consumed by | Why |
|---|---|---|---|
| Auth | `USER_REGISTERED` | User, Notification | Create profile; welcome/verification email |
| Auth | `USER_EMAIL_VERIFIED` | User, Notification | Mark profile contact verified |
| Auth | `USER_ROLE_CHANGED` | Notification, Order (audit) | Security notification; audit trace |
| Seller | `SELLER_APPLICATION_SUBMITTED` | Notification, Auth | Notify admins/applicant; pending state awareness |
| Seller | `SELLER_APPROVED` | Auth, Catalog, Inventory, Order, Notification | Grant `SELLER` role; enable product activation; notify |
| Seller | `SELLER_REJECTED` | Notification | Inform applicant with reason category |
| Seller | `SELLER_SUSPENDED` | Auth, Catalog, Inventory, Order, Notification | Revoke selling ability; deactivate products; block checkout |
| Seller | `SELLER_REINSTATED` | Auth, Catalog, Notification | Restore selling ability subject to re-moderation |
| Catalog | `PRODUCT_CREATED` / `PRODUCT_UPDATED` | Cart, Inventory | Mark cart lines stale; register SKU |
| Catalog | `PRODUCT_APPROVED` / `PRODUCT_REJECTED` | Notification, Cart | Notify seller; refresh cart validation |
| Catalog | `PRODUCT_ACTIVATED` / `PRODUCT_DEACTIVATED` | Cart, Inventory | Cart stale marking; stop new reservations |
| Inventory | `INVENTORY_RESERVED` / `INVENTORY_REJECTED` | Order | Advance or compensate the checkout saga |
| Inventory | `INVENTORY_COMMITTED` / `INVENTORY_RELEASED` | Order (audit) | Keep order history consistent |
| Inventory | `LOW_STOCK_THRESHOLD_REACHED` | Notification | Alert seller |
| Order | `ORDER_CREATED` | Payment, Notification, Inventory (audit) | Payment context; notifications |
| Order | `SELLER_ORDER_CONFIRMED` | Commission, Shipping, Notification | Commission accrual; shipment creation; emails |
| Order | `ORDER_CONFIRMED` | Shipping, Notification, Payment (audit) | Start fulfilment; confirm to customer |
| Order | `SELLER_ORDER_STATUS_CHANGED` | Notification, Commission (delivery eligibility) | Customer updates; hold-period tracking |
| Order | `ORDER_CANCELLED` | Inventory, Payment, Commission, Notification | Release stock; refund; reverse ledger |
| Order | `ORDER_REFUND_PENDING` / `ORDER_REFUNDED` | Payment, Commission, Notification | Refund execution; ledger adjustment |
| Payment | `PAYMENT_SUCCESSFUL` | Order, Commission, Notification | Confirm orders; record payment context |
| Payment | `PAYMENT_FAILED` / `PAYMENT_EXPIRED` | Order, Notification | Cancel or retry checkout |
| Payment | `REFUND_COMPLETED` / `REFUND_FAILED` | Order, Commission, Notification | Close or retry refund |
| Commission | `COMMISSION_CALCULATED` / `COMMISSION_ADJUSTED` | Notification (seller), Order (audit) | Seller earnings visibility |
| Commission | `SETTLEMENT_CREATED` / `SETTLEMENT_PAID` | Notification | Inform seller |
| Shipping | `SHIPMENT_CREATED` / `ORDER_SHIPPED` / `ORDER_DELIVERED` | Order, Notification | Reflect fulfilment progress |
| Shipping | `SHIPMENT_DELIVERY_FAILED` | Order, Notification, Commission | Attempt tracking; hold-period decisions |
| Notification | `NOTIFICATION_PERMANENTLY_FAILED` | Operations alerting | Surface undeliverable messages |

Full payloads, topics and versions: [../04-INTEGRATION/kafka-events.md](../04-INTEGRATION/kafka-events.md).

## 5. Failure handling

| Failure | Detection | Handling | Guarantee |
|---|---|---|---|
| Callee unavailable during checkout validation | Timeout or `503` | Abort checkout before any write; return `503` with a retry hint | No orphan orders |
| Reservation partially succeeds | `INVENTORY_REJECTED` for one line | Release the successful reservations; cancel the checkout; emit `ORDER_CANCELLED`? (no order persisted, so the saga row is marked failed) | No stock held indefinitely |
| Payment creation fails after reservation | Error response or timeout | Retry with the same idempotency key; on exhaustion release stock and fail the checkout | No charge without stock |
| Payment succeeds after order cancellation | Late webhook | Payment stays `CAPTURED`; Order records a reconciliation case and initiates an automatic refund | Money always accounted for |
| Order Service down when payment webhook arrives | Webhook persisted, publish fails | Webhook stored; outbox retries; Order catches up on replay | No lost payment event |
| Duplicate event delivery | `processed_events` hit | Skip, no side effect | Exactly-once effect |
| Poison message | Retry count exhausted | Routed to DLT with headers and failure reason | No infinite loop |
| Downstream read for cart display fails | Timeout | Serve cached line marked stale | Browsing degrades, checkout does not |
| Notification provider down | Send failure | Bounded retry with backoff; final failure recorded; business flow unaffected | Email is never a blocker |

## 6. Timeouts, retries and circuit breaking

| Call class | Connect timeout | Read timeout | Retries | Notes |
|---|---|---|---|---|
| Gateway → service | 1 s | 10 s | None at the gateway | Client may retry idempotent GETs |
| Order → Catalog / Seller / User validation | 1 s | 3 s | 2 (100 ms, 300 ms backoff) | Read-only retries are safe |
| Order → Inventory reservation | 1 s | 5 s | No blind retry; retried with the same `Idempotency-Key` | Reservation is idempotent by key |
| Order → Payment creation | 1 s | 8 s | Retry with the same idempotency key | Payment creation is idempotent |
| Cart → Catalog / Inventory | 500 ms | 2 s | 1 | Degrade to cached hint |
| Any service → internal read | 1 s | 3 s | 2 | Circuit opens after 20 consecutive failures for 30 s `Proposed` |

Circuit breakers are `Proposed` implementation detail (Resilience4j or equivalent) and must not change the documented behaviour: money, stock and eligibility paths fail closed.

## 7. Data ownership at the boundary

| Data | Owner | How others get it | What others may store |
|---|---|---|---|
| User identity, roles | Auth | Token claims; internal user endpoint | `auth_user_id`, role names |
| Customer profile, address | User | Internal address endpoint at checkout | A full immutable address snapshot on the order |
| Seller identity, status | Seller | Internal eligibility endpoints; events | `seller_id`, seller display name snapshot, status flag |
| Product name, SKU, price, tax metadata | Catalog | Checkout validation endpoint; product events | Immutable snapshots on order items |
| Stock, reservations | Inventory | Reservation endpoints; availability endpoint | `reservation_id` only |
| Cart contents | Cart | Not shared | Order does not read the cart; it receives the requested lines |
| Order state | Order | Internal order endpoints; events | Reference IDs elsewhere |
| Payment state | Payment | Webhook-verified events; payment status endpoint | `payment_id`, gateway order id |
| Commission, earnings | Commission | Seller views; events | `commission_id` references |
| Shipment, tracking | Shipping | Tracking endpoints; events | `shipment_id`, tracking number |
| Notification history | Notification | Own API | Recipient references only |

Snapshot rule: any data from another service that must remain historically true is **copied at the moment of the transaction** and never re-read later.

## 8. Forbidden communication

| Forbidden | Why | Correct alternative |
|---|---|---|
| Service A querying service B's database | Breaks ownership and schema independence | Internal REST endpoint or event |
| Cross-database foreign keys | Prevent independent migration and scaling | Store the external UUID without an FK |
| Shared "common" database schema | Reintroduces a monolith data model | Each service owns its schema |
| Synchronous chains longer than two hops | Latency and cascading failure | Orchestrate from Order, or use events |
| Cyclic synchronous dependencies | Deadlock risk under load | Break with an event |
| Gateway calling two services to compose a response | Business logic in the edge | Compose in the owning service or client |
| Service publishing another service's state | Breaks authority | The owner publishes; others reflect |
| Client-supplied `sellerId` or `customerId` trusted for authorisation | Privilege escalation | Derive from token and Seller Service |
