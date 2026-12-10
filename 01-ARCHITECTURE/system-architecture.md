# System Architecture

**Scope:** the end-to-end shape of the Slicko MVP — frontends, edge, eleven business microservices, data stores, messaging, and external integrations.

**Related:** [microservices-overview.md](microservices-overview.md) · [service-communication.md](service-communication.md) · [api-gateway.md](api-gateway.md) · [technology-stack.md](technology-stack.md) · [../03-DATABASE-DESIGN/database-overview.md](../03-DATABASE-DESIGN/database-overview.md)

## Table of contents

1. [Architecture at a glance](#1-architecture-at-a-glance)
2. [Architecture diagram](#2-architecture-diagram)
3. [Layers and responsibilities](#3-layers-and-responsibilities)
4. [Trust boundaries](#4-trust-boundaries)
5. [Data flow patterns](#5-data-flow-patterns)
6. [The eleven services in the topology](#6-the-eleven-services-in-the-topology)
7. [Data stores](#7-data-stores)
8. [External integrations](#8-external-integrations)
9. [Architecture rules](#9-architecture-rules)
10. [Deliberate omissions](#10-deliberate-omissions)

---

## 1. Architecture at a glance

| Aspect | Decision | Label |
|---|---|---|
| Style | Microservices with one database per service, synchronous REST for queries and commands, Kafka for state propagation | `Confirmed` |
| Client entry | Single API Gateway (Spring Cloud Gateway) fronting all three Angular portals | `Confirmed` |
| Frontends | Angular customer portal, seller portal, admin portal | `Confirmed` |
| Business services | Exactly eleven | `Confirmed` |
| Persistence | PostgreSQL per service with Flyway migrations | `Confirmed` |
| Messaging | Apache Kafka with transactional outbox and idempotent consumers | `Confirmed` |
| Checkout consistency | Saga orchestration owned by Order Service; no distributed transactions | `Confirmed` |
| Payments | Razorpay, platform-collected, webhook-verified | `Confirmed` (provider suitability `Pending Decision` PD-08/PD-15 note) |
| Media | Object storage, referenced by key only | `Confirmed` (provider `Pending Decision` PD-35) |
| Cache | Redis for selected caches and gateway rate limiting | `Confirmed` scope, keys `Open – Proposed` |
| Deployment topology | Out of scope for this phase | `Not in MVP Scope` |

## 2. Architecture diagram

```mermaid
flowchart TB
    subgraph Clients["Client layer"]
        CUST["Angular Customer Portal"]
        SELL["Angular Seller Portal"]
        ADM["Angular Admin Portal"]
    end

    subgraph Edge["Edge layer"]
        GW["API Gateway :8080<br/>routing · JWT validation · CORS<br/>rate limit · correlation ID"]
    end

    subgraph Biz["Business microservices"]
        AUTH["Auth & Identity<br/>:8081"]
        USER["User Management<br/>:8082"]
        SELLER["Seller Management<br/>:8083"]
        CAT["Product Catalog<br/>:8084"]
        INV["Inventory<br/>:8085"]
        CART["Cart & Wishlist<br/>:8086"]
        ORD["Order Management<br/>:8087"]
        PAY["Payment<br/>:8088"]
        COM["Commission<br/>:8089"]
        SHIP["Shipping & Delivery<br/>:8090"]
        NOTIF["Notification<br/>:8091"]
    end

    subgraph Data["Data layer - one PostgreSQL database per service"]
        D1[("auth_db")]
        D2[("user_db")]
        D3[("seller_db")]
        D4[("catalog_db")]
        D5[("inventory_db")]
        D6[("cart_db")]
        D7[("order_db")]
        D8[("payment_db")]
        D9[("commission_db")]
        D10[("shipping_db")]
        D11[("notification_db")]
        REDIS[("Redis<br/>cache + rate limit")]
        OBJ[("Object storage<br/>product & seller media")]
    end

    KAFKA[["Apache Kafka<br/>versioned topics + DLT"]]

    subgraph Ext["External"]
        RZP["Razorpay<br/>orders · capture · refunds · webhooks"]
        MAIL["Email provider"]
        CARRIER["Carrier / courier<br/>manual in MVP"]
    end

    CUST --> GW
    SELL --> GW
    ADM --> GW

    GW --> AUTH & USER & SELLER & CAT & INV & CART & ORD & PAY & COM & SHIP & NOTIF

    AUTH --- D1
    USER --- D2
    SELLER --- D3
    CAT --- D4
    INV --- D5
    CART --- D6
    ORD --- D7
    PAY --- D8
    COM --- D9
    SHIP --- D10
    NOTIF --- D11

    GW --- REDIS
    CAT --- OBJ
    SELLER --- OBJ

    AUTH -. events .-> KAFKA
    USER -. events .-> KAFKA
    SELLER -. events .-> KAFKA
    CAT -. events .-> KAFKA
    INV -. events .-> KAFKA
    ORD -. events .-> KAFKA
    PAY -. events .-> KAFKA
    COM -. events .-> KAFKA
    SHIP -. events .-> KAFKA
    NOTIF -. events .-> KAFKA

    PAY --> RZP
    RZP -. webhook .-> PAY
    NOTIF --> MAIL
    SHIP --> CARRIER
```

The diagram shows Kafka as a shared bus and databases as strictly service-local. Each dotted arrow is an outbox-published event stream; no service reads another service's database.

## 3. Layers and responsibilities

### 3.1 Client layer

| Portal | Users | Talks to | Notes |
|---|---|---|---|
| Customer portal | `CUSTOMER` (and any authenticated user browsing) | Public catalogue routes, own profile/address, cart, wishlist, checkout, own orders, payments, tracking | Mobile-web friendly `Proposed` |
| Seller portal | `SELLER` | Seller profile/status, own products, own inventory, own seller orders, fulfilment, earnings | Desktop-first `Proposed` |
| Admin portal | `ADMIN`, `SUPER_ADMIN`, `SUPPORT` (read-only scope) | Seller approvals, product moderation, order oversight, refunds, commission rules, settlements | Desktop-only `Proposed` |

All three are Angular applications. Whether they live in one workspace or three is `Pending Decision` PD-31; the backend contracts are identical either way.

### 3.2 Edge layer

The API Gateway is the only internet-facing application component. It performs routing, token validation, coarse route authorisation, CORS, request-size limits, rate limiting and correlation-ID handling. It holds no business logic and no database. Full specification: [api-gateway.md](api-gateway.md).

### 3.3 Business layer

Eleven services, each owning a bounded context, a database schema and a Flyway history. Each service:

- exposes a public REST API consumed through the gateway,
- exposes internal REST endpoints under `/internal/v1/**` for service-to-service calls (not routed publicly),
- validates JWTs independently of the gateway (defence in depth),
- enforces ownership rules in its service layer,
- publishes state changes through a transactional outbox,
- consumes events idempotently with a processed-event record,
- owns every write to its own state.

### 3.4 Data layer

Eleven PostgreSQL databases, one Redis instance used for cache and rate limiting only, and one object-storage bucket namespace for product images and seller documents. No service connects to another service's database, and no shared schema exists.

### 3.5 Messaging layer

Kafka with one topic family per producing aggregate, versioned in the topic name, keyed by aggregate identifier to preserve per-aggregate ordering. A retry topic and a dead-letter topic accompany every business topic. Details: [../04-INTEGRATION/kafka-events.md](../04-INTEGRATION/kafka-events.md).

## 4. Trust boundaries

```mermaid
flowchart LR
    subgraph TB1["Untrusted: public internet"]
        B["Browser"]
    end
    subgraph TB2["Semi-trusted: edge"]
        G["API Gateway<br/>validates signature, expiry, issuer, audience"]
    end
    subgraph TB3["Trusted: service network"]
        S["Business services<br/>re-validate JWT, enforce ownership"]
        K["Kafka"]
    end
    subgraph TB4["Restricted: data"]
        DB[("Service-owned databases")]
        OS[("Object storage")]
    end
    subgraph TB5["External third party"]
        R["Razorpay"]
    end

    B -->|HTTPS + Bearer token| G
    G -->|HTTPS + token + X-Correlation-Id| S
    S --> DB
    S --> K
    S --> OS
    R -->|signed webhook| G
```

| Boundary | Rule |
|---|---|
| Browser → Gateway | Only `/api/v1/**` public routes; TLS; bearer JWT except explicitly public endpoints |
| Gateway → Service | Token forwarded unchanged; `X-Correlation-Id` mandatory; internal paths blocked |
| Service → Service | `/internal/v1/**` with service identity header plus network restriction; requester identity propagated in `X-User-Id` / `X-User-Roles` only after local token validation |
| Service → Database | Only the owning service's credentials; no cross-database grants |
| Razorpay → Payment | Webhook signature verified over the raw body before any processing |
| Service → Kafka | Events published through the outbox; payloads contain no secrets or unnecessary personal data |

## 5. Data flow patterns

### 5.1 Synchronous request (read or command)

```mermaid
sequenceDiagram
    autonumber
    participant U as Customer portal
    participant G as API Gateway
    participant S as Owning service
    participant D as Service DB
    U->>G: GET /api/v1/orders/{id} + Bearer JWT
    G->>G: validate JWT, rate limit, attach correlationId
    G->>S: forward request + X-Correlation-Id
    S->>S: re-validate JWT, authorise, check ownership
    S->>D: query own database
    D-->>S: rows
    S-->>G: 200 {data, meta}
    G-->>U: 200 {data, meta}
```

### 5.2 Asynchronous state propagation

```mermaid
sequenceDiagram
    autonumber
    participant A as Producing service
    participant DA as Its DB
    participant K as Kafka
    participant B as Consuming service
    participant DB2 as Its DB
    A->>DA: BEGIN; write state + outbox row; COMMIT
    DA-->>A: committed
    A->>K: outbox relay publishes event
    K->>B: deliver event
    B->>DB2: BEGIN; insert processed_event; apply change; COMMIT
    Note over B,DB2: duplicate eventId → skip, no second effect
```

### 5.3 Checkout across services (saga)

Checkout is the only workflow that spans many services synchronously. Order Service orchestrates it, calling Catalog, Seller, User and Inventory over REST for validation and reservation, then Payment to create the gateway order. Everything after payment is event-driven. The full sequence, including compensation, is in [../04-INTEGRATION/integration-workflows.md](../04-INTEGRATION/integration-workflows.md#w6-multi-vendor-checkout) and [../02-SERVICE-DOCUMENTATION/order-service.md](../02-SERVICE-DOCUMENTATION/order-service.md).

## 6. The eleven services in the topology

| # | Service | Port (local `Proposed`) | Inbound from gateway | Outbound sync calls | Publishes events | Consumes events |
|---|---|---|---|---|---|---|
| 1 | Auth & Identity | 8081 | `/api/v1/auth/**` | Seller (status check on login) | Yes | Seller approval/suspension |
| 2 | User Management | 8082 | `/api/v1/users/**` | None | Yes | `USER_REGISTERED` |
| 3 | Seller Management | 8083 | `/api/v1/sellers/**`, `/api/v1/admin/sellers/**` | Auth (role revocation) | Yes | Auth registration |
| 4 | Product Catalog | 8084 | `/api/v1/products/**`, `/api/v1/categories/**`, `/api/v1/brands/**`, `/api/v1/admin/products/**` | Seller (eligibility) | Yes | Seller approval/suspension |
| 5 | Inventory | 8085 | `/api/v1/inventory/**` | None | Yes | Order, payment, catalog |
| 6 | Cart & Wishlist | 8086 | `/api/v1/cart/**`, `/api/v1/wishlist/**` | Catalog, Inventory | No | Catalog changes |
| 7 | Order Management | 8087 | `/api/v1/checkout`, `/api/v1/orders/**`, seller order routes | Catalog, Seller, User, Inventory, Payment | Yes | Inventory, payment, shipping, refund |
| 8 | Payment | 8088 | `/api/v1/payments/**`, `/api/v1/webhooks/razorpay` | Order (total confirmation) | Yes | Order created/cancelled |
| 9 | Commission | 8089 | `/api/v1/commissions/**`, `/api/v1/settlements/**` | None | Yes | Order, payment, refund |
| 10 | Shipping | 8090 | `/api/v1/shipments/**`, `/api/v1/orders/{id}/tracking` | Order (seller order state) | Yes | Order confirmed |
| 11 | Notification | 8091 | `/api/v1/notifications/**` | None (recipient resolution from event payload) | Yes (failure events) | All business events |

Ports are a local-development convenience, `Proposed`; nothing in the contracts depends on them.

## 7. Data stores

| Store | Contents | Owner | Access rule |
|---|---|---|---|
| `auth_db` | Users, roles, permissions, role mappings, refresh/reset/verification tokens | Auth | Auth only |
| `user_db` | Customer profiles, addresses | User | User only |
| `seller_db` | Seller accounts, applications, documents, status history | Seller | Seller only |
| `catalog_db` | Categories, brands, products, variants, images, attributes, moderation history | Catalog | Catalog only |
| `inventory_db` | Stock, reservations, movements | Inventory | Inventory only |
| `cart_db` | Carts, cart items, wishlists, wishlist items | Cart | Cart only |
| `order_db` | Orders, seller orders, items, status history, requests, saga state, outbox, processed events, idempotency keys | Order | Order only |
| `payment_db` | Payments, transactions, refunds, webhook events, outbox, processed events | Payment | Payment only |
| `commission_db` | Rules, commissions, earnings, settlements, settlement items, adjustments | Commission | Commission only |
| `shipping_db` | Shipments, tracking, delivery history, serviceable pincodes | Shipping | Shipping only |
| `notification_db` | Templates, notifications, delivery attempts, preferences | Notification | Notification only |
| Redis | Read-through caches, gateway rate-limit counters | Gateway, Catalog | Never authoritative for stock, price, orders or payments |
| Object storage | Product images, seller KYC documents | Catalog, Seller | Metadata in DB, bytes in storage; access via signed URLs `Proposed` |

## 8. External integrations

| Integration | Owner service | Direction | MVP behaviour | Status |
|---|---|---|---|---|
| Razorpay order creation | Payment | Outbound | Creates a gateway order for the parent order total | `Confirmed` |
| Razorpay checkout verification | Payment | Inbound (browser) | Server-side signature verification before status change | `Confirmed` |
| Razorpay webhooks | Payment | Inbound | Signature verified over raw body; persisted before acknowledgement; deduplicated | `Confirmed` |
| Razorpay refunds | Payment | Outbound | Full or partial refunds tied to a payment | `Confirmed` |
| Email delivery | Notification | Outbound | Transactional email; retried on transient failure | `Confirmed` (provider `Pending Decision` PD-27) |
| Courier / carrier | Shipping | Outbound | Manual carrier name and tracking number entry; no carrier API | `Not in MVP Scope` (API later; PD-17) |
| Object storage | Catalog, Seller | Outbound | Media storage by key | `Confirmed` (provider PD-35) |

## 9. Architecture rules

1. **One writer per database.** Only the owning service writes its schema. Other services hold identifier references (`auth_user_id`, `seller_id`, `product_id`, `sku`, `order_id`) as plain columns with no foreign key.
2. **No distributed transactions.** Cross-service consistency is achieved by saga plus compensation and idempotent events.
3. **Immediate consistency via REST, eventual consistency via Kafka.** A caller that needs a current answer calls; a caller that can tolerate delay subscribes.
4. **The gateway is not a business layer.** No business validation, no data access, no orchestration there.
5. **Internal endpoints are not public.** `/internal/v1/**` is unreachable from the internet and is excluded from the gateway route table.
6. **Money never floats.** Integer paise plus currency code, everywhere, including event payloads.
7. **Time is UTC.** `TIMESTAMPTZ` in the database, ISO-8601 with offset in JSON and events.
8. **Everything that changes state is auditable.** Status transitions are timestamped and recorded, with actor identity where a human acted.
9. **Ownership comes from the token, never the payload.** `customerId` derives from `sub`; `sellerId` is resolved from the authenticated user through Seller Service.
10. **Contracts are versioned and owned.** `/api/v1` for REST, `v1` topic suffix and event `version` for Kafka; a breaking change creates a new version rather than mutating one.

## 10. Deliberate omissions

| Omission | Reason | Where revisited |
|---|---|---|
| Kubernetes, cloud topology, IaC | Deployment planning is out of scope for this phase | A later phase, outside this package |
| Service mesh, mTLS | Not required to define contracts; internal security described at design level only | Security hardening after MVP |
| Distributed tracing backend | Instrumentation (correlation IDs) is specified; the tracing product is not | PD-39 |
| API Gateway response caching | Adds staleness risk for price and stock | Not planned |
| Shared domain library | SRC-A recommends against it; small shared conventions only | technology-stack |
| Reporting/BI warehouse | Excluded from MVP | Future Considerations |
| Search cluster | PostgreSQL search suffices for MVP | PD-36 |
