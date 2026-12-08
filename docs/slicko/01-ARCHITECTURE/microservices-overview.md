# Microservices Overview

**Purpose:** a single comparison of the eleven business microservices — responsibility, ownership, data, APIs, events, dependencies — so a reader can see the whole system on one page before opening a service document.

**Related:** [system-architecture.md](system-architecture.md) · [service-communication.md](service-communication.md) · [../03-DATABASE-DESIGN/database-ownership.md](../03-DATABASE-DESIGN/database-ownership.md)

## Table of contents

1. [The service list](#1-the-service-list)
2. [Master comparison table](#2-master-comparison-table)
3. [Ownership boundaries](#3-ownership-boundaries)
4. [Service profiles](#4-service-profiles)
5. [Cross-cutting concerns per service](#5-cross-cutting-concerns-per-service)
6. [What is not a service](#6-what-is-not-a-service)

---

## 1. The service list

| # | Service | Database | Spring application name | Doc |
|---|---|---|---|---|
| 1 | Authentication & Identity | `auth_db` | `auth-service` | [auth-service.md](../02-SERVICE-DOCUMENTATION/auth-service.md) |
| 2 | User Management | `user_db` | `user-service` | [user-service.md](../02-SERVICE-DOCUMENTATION/user-service.md) |
| 3 | Seller Management | `seller_db` | `seller-service` | [seller-service.md](../02-SERVICE-DOCUMENTATION/seller-service.md) |
| 4 | Product Catalog | `catalog_db` | `catalog-service` | [catalog-service.md](../02-SERVICE-DOCUMENTATION/catalog-service.md) |
| 5 | Inventory Management | `inventory_db` | `inventory-service` | [inventory-service.md](../02-SERVICE-DOCUMENTATION/inventory-service.md) |
| 6 | Cart & Wishlist | `cart_db` | `cart-service` | [cart-service.md](../02-SERVICE-DOCUMENTATION/cart-service.md) |
| 7 | Order Management | `order_db` | `order-service` | [order-service.md](../02-SERVICE-DOCUMENTATION/order-service.md) |
| 8 | Payment Management | `payment_db` | `payment-service` | [payment-service.md](../02-SERVICE-DOCUMENTATION/payment-service.md) |
| 9 | Commission Management | `commission_db` | `commission-service` | [commission-service.md](../02-SERVICE-DOCUMENTATION/commission-service.md) |
| 10 | Shipping & Delivery | `shipping_db` | `shipping-service` | [shipping-service.md](../02-SERVICE-DOCUMENTATION/shipping-service.md) |
| 11 | Notification Management | `notification_db` | `notification-service` | [notification-service.md](../02-SERVICE-DOCUMENTATION/notification-service.md) |

The API Gateway sits outside this list. See [api-gateway.md](api-gateway.md).

## 2. Master comparison table

| Service | Core responsibility | Owns (authoritative data) | Public API roots | Tables | Publishes | Consumes |
|---|---|---|---|---|---|---|
| Auth | Identity, credentials, tokens, roles | Users, roles, permissions, refresh/reset/verification tokens | `/api/v1/auth/**`, `/api/v1/admin/roles/**` | 8 | 5 | 2 |
| User | Customer profile and addresses | Customer profiles, addresses | `/api/v1/users/**` | 2 | 1 | 1 |
| Seller | Seller onboarding and status | Seller accounts, applications, documents, status history | `/api/v1/sellers/**`, `/api/v1/admin/sellers/**` | 4 | 6 | 1 |
| Catalog | Products, variants, SKUs, prices, moderation | Categories, brands, products, variants, images, attributes, moderation history | `/api/v1/products/**`, `/api/v1/categories/**`, `/api/v1/brands/**`, `/api/v1/admin/products/**` | 8 | 6 | 2 |
| Inventory | Stock truth and reservations | Stock levels, reservations, movements | `/api/v1/inventory/**` | 3 | 6 | 5 |
| Cart | Cart and wishlist | Carts, cart items, wishlists, wishlist items | `/api/v1/cart/**`, `/api/v1/wishlist/**` | 4 | 0 | 2 |
| Order | Checkout orchestration and order lifecycle | Orders, seller orders, items, snapshots, history, cancellation/return requests, saga state | `/api/v1/checkout`, `/api/v1/orders/**`, `/api/v1/seller-orders/**` | 9 | 9 | 8 |
| Payment | Platform money state and Razorpay | Payments, transactions, refunds, webhook events | `/api/v1/payments/**`, `/api/v1/webhooks/razorpay` | 4 | 7 | 2 |
| Commission | Rules, seller ledger, settlements | Commission rules, engine output, earnings, settlements, adjustments | `/api/v1/commissions/**`, `/api/v1/settlements/**` | 6 | 4 | 4 |
| Shipping | Fulfilment and tracking | Shipments, tracking events, delivery history, serviceable pincodes | `/api/v1/shipments/**`, `/api/v1/orders/{orderId}/tracking` | 4 | 4 | 2 |
| Notification | Event-driven communications | Templates, notifications, delivery attempts, preferences | `/api/v1/notifications/**` | 4 | 1 | all |

Table and endpoint counts are the documented targets; per-service endpoint counts are listed in each service document and summarised in [../00-MASTER-PROJECT-DOCUMENT.md](../00-MASTER-PROJECT-DOCUMENT.md).

## 3. Ownership boundaries

```mermaid
flowchart LR
    subgraph Identity["Identity domain"]
        A["Auth"]
        U["User"]
        S["Seller"]
    end
    subgraph Supply["Supply domain"]
        C["Catalog"]
        I["Inventory"]
    end
    subgraph Demand["Demand domain"]
        CT["Cart"]
        O["Order"]
    end
    subgraph Money["Money domain"]
        P["Payment"]
        CM["Commission"]
    end
    subgraph Fulfilment["Fulfilment domain"]
        SH["Shipping"]
        N["Notification"]
    end
    A --> U
    A --> S
    S --> C
    C --> I
    CT --> C
    CT --> I
    O --> C
    O --> S
    O --> I
    O --> P
    P --> CM
    O --> SH
    O --> N
```

| Boundary question | Answer |
|---|---|
| Who decides a user's role? | Auth. Seller Service only reports eligibility; Auth performs the grant. |
| Who decides a seller may sell? | Seller Service (status). Catalog, Inventory, Order and Shipping honour it. |
| Who decides a product is purchasable? | Catalog (status `ACTIVE` and moderation `APPROVED`) plus Inventory (available quantity). Two separate answers, never merged into one field. |
| Who decides the price charged? | Catalog is authoritative; Order snapshots the price at checkout and never recomputes it later. |
| Who decides stock exists? | Inventory only. Cart shows a hint; Order reserves. |
| Who decides an order is paid? | Payment, from a verified gateway signal. Order never marks an order paid on a browser callback alone. |
| Who decides the parent order status? | Order, derived from seller order states. |
| Who decides an order is delivered? | Shipping records the delivery; Order reflects it. |
| Who decides what a seller earns? | Commission, from confirmed seller orders and refund events. Payment does not track seller balances. |
| Who sends the email? | Notification. No other service sends email. |

## 4. Service profiles

### 4.1 Auth & Identity Service

Identity provider for the platform. Owns credentials, login identity, role and permission catalogue, and token lifecycle. Issues short-lived access tokens and rotating opaque refresh tokens with reuse detection. Public registration creates `CUSTOMER` only; the `SELLER` role is activated only after Seller Service approval. Exposes internal endpoints for role and status lookups used by other services.

### 4.2 User Management Service

Owns the customer profile (display name, contact details, preferences) and multiple delivery addresses with a single default. Creates a profile when `USER_REGISTERED` arrives. Supplies address data to Order Service, which snapshots it into the order so later address edits never mutate history.

### 4.3 Seller Management Service

Owns the seller lifecycle: application, documents, review, approval, rejection, suspension, reinstatement, deactivation, and the history of every status change. Publishes lifecycle events consumed by Auth (role grant/revoke), Catalog (product visibility), Inventory (stock action gating), Order (checkout eligibility) and Notification. Exposes an internal eligibility endpoint used at checkout and at token issuance.

### 4.4 Product Catalog Service

Owns taxonomy (categories, brands), products, variants and SKUs, images, attributes and moderation. Enforces that a seller can only change their own products, that SKUs are unique, that price never exceeds MRP, and that only `ACTIVE` + `APPROVED` products appear publicly. Publishes product lifecycle events consumed by Cart (stale-line marking) and Inventory (SKU registration).

### 4.5 Inventory Management Service

Owns on-hand and reserved quantities, reservations and an append-only movement ledger. Reservation uses a conditional atomic update so the last unit cannot be oversold under concurrency. Reservations expire; the sweep releases them. Publishes reservation outcomes consumed by Order's saga. Never stores price or product description.

### 4.6 Cart & Wishlist Service

Owns the customer's cart and wishlist. Validates quantities, recomputes display totals from Catalog prices, flags stale lines after product changes, and blocks checkout when a line cannot be validated. Deliberately holds no authoritative price or stock of its own; it caches a hint with a short TTL and always confirms at checkout time.

### 4.7 Order Management Service

The checkout orchestrator and the only writer of order state. Validates the request, resolves authoritative prices and seller eligibility, groups lines by seller, writes the parent order, seller orders, items and immutable snapshots, reserves inventory, initiates one platform payment, and drives the order state machine. Records cancellation and return requests, holds saga state, and publishes lifecycle events.

### 4.8 Payment Management Service

Owns platform money state: gateway orders, payment attempts and transactions, Razorpay webhook records, and refunds. Verifies checkout signatures server-side, verifies webhook signatures over the raw body, persists events before acknowledging, deduplicates gateway event IDs, and publishes payment and refund outcomes. Never marks anything paid from a browser success screen alone.

### 4.9 Commission Management Service

Owns commission rules (global, category, seller) with effective dates, computes per-seller-order commission with a stored rule snapshot, maintains the seller earnings ledger, applies refund and cancellation adjustments, and manages settlement batches that admins create, review and mark paid. Automated payouts are out of scope.

### 4.10 Shipping & Delivery Service

Owns fulfilment method per seller order, shipment records, tracking events and delivery status history, plus the serviceable-pincode reference. Seller-fulfilled shipments accept carrier and tracking entry from the owning seller; platform-arranged shipments are created by operations. Publishes shipment lifecycle events reflected back into the order.

### 4.11 Notification Management Service

Consumes business events, resolves recipients from event payloads, selects a template and channel (email in the MVP), sends, records every attempt and provider response, retries transient failures, and honours preferences for non-essential messages while always sending transactional ones. Holds no business state of its own.

## 5. Cross-cutting concerns per service

| Concern | Standard implementation | Notes |
|---|---|---|
| Authentication | JWT bearer validated locally (signature, expiry, issuer, audience) | Gateway also validates; services never trust gateway headers alone |
| Authorisation | Method-level role checks plus service-layer ownership checks | Ownership always from token context |
| Validation | Bean Validation on DTOs plus domain invariants in the service layer | Field errors returned in the standard body |
| Error handling | `@RestControllerAdvice` producing the standard error body | No stack traces, no SQL text |
| Persistence | Spring Data JPA for CRUD, `JdbcTemplate`/native SQL for conditional stock updates | Optimistic locking via `@Version` where contention exists |
| Migrations | Flyway, `V1__init.sql` baseline per service | Immutable after merge |
| Messaging | Outbox table + scheduled or transactional relay; consumer dedup table | See [kafka-events.md](../04-INTEGRATION/kafka-events.md) |
| Correlation | `X-Correlation-Id` read or generated, stored in MDC, propagated | Included in errors and events |
| Audit | `*_status_history` tables and audit columns; sensitive admin actions recorded | Never log tokens or personal data |
| Health | `/actuator/health`, `/actuator/info` on the management port | Not routed publicly |
| API docs | OpenAPI 3 generated per service, aggregated optionally at the gateway | Published with each release |

## 6. What is not a service

| Candidate | Decision | Reason |
|---|---|---|
| API Gateway | Infrastructure component | No business data; documented separately |
| Promotion / coupon engine | `Not in MVP Scope` | Excluded by SRC-A §2.2; future consideration |
| Reviews and ratings | `Not in MVP Scope` | Excluded by SRC-A §2.2 |
| Reporting / analytics / BI | `Not in MVP Scope` | Excluded; admin dashboards read service APIs |
| Search service | `Not in MVP Scope` | PostgreSQL search inside Catalog (PD-36) |
| Support ticketing | `Not in MVP Scope` | `SUPPORT` role exists without a ticket store (A-12) |
| AI assistant / recommendations | `Not in MVP Scope` | Excluded by SRC-A §2.2 |
| Payout service | `Not in MVP Scope` | Settlement is admin-managed; no payout integration |
| Media service | `Not in MVP Scope` | Object storage used directly by Catalog and Seller |
| Config server / service registry | `Confirmed` | Netflix Eureka (`slicko-eureka`); Gateway uses `lb://SERVICE-ID` |
