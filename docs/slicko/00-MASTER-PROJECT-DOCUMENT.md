# Slicko — Master Project Document

**Multi-vendor B2C e-commerce marketplace** · Version 1.0 · 08 December 2026

**This is the entry point.** It summarises the project and links to the detailed documents. Where this document and a service document disagree, the service document wins for that service's detail, and the conflict must be fixed in both.

**Related:** [README.md](README.md) · [source-traceability.md](07-APPENDICES/source-traceability.md) · [pending-decisions.md](07-APPENDICES/pending-decisions.md)

## Table of contents

1. [Project overview](#1-project-overview)
2. [Business model](#2-business-model)
3. [Scope and exclusions](#3-scope-and-exclusions)
4. [Confirmed business decisions](#4-confirmed-business-decisions)
5. [Technology stack](#5-technology-stack)
6. [Overall system architecture](#6-overall-system-architecture)
7. [The eleven business microservices](#7-the-eleven-business-microservices)
8. [API Gateway and infrastructure components](#8-api-gateway-and-infrastructure-components)
9. [Service responsibilities](#9-service-responsibilities)
10. [Database ownership](#10-database-ownership)
11. [Master ER diagram reference](#11-master-er-diagram-reference)
12. [API standards](#12-api-standards)
13. [Kafka architecture and event catalogue](#13-kafka-architecture-and-event-catalogue)
14. [Authentication and authorisation](#14-authentication-and-authorisation)
15. [Major business workflows](#15-major-business-workflows)
16. [Customer, seller and admin portals](#16-customer-seller-and-admin-portals)
17. [Testing strategy](#17-testing-strategy)
18. [Development phases](#18-development-phases)
19. [Dependencies and integration points](#19-dependencies-and-integration-points)
20. [Pending decisions and assumptions](#20-pending-decisions-and-assumptions)
21. [Document index](#21-document-index)

---

## 1. Project overview

Slicko is a marketplace where customers buy from many independent sellers in one order, pay the platform once, and receive separate shipments. Sellers apply, are reviewed by an admin, and only then may sell. The platform collects payment, calculates commission, records what each seller is owed, and manages settlements outside the system.

This documentation package is the implementation reference for that MVP. It contains no application code; it defines what will be built, by whom, with which contracts, and under which business rules.

| Question | Answer |
|---|---|
| What is being built? | An Angular storefront, seller portal and admin portal over eleven Spring Boot microservices |
| Who pays whom? | The customer pays the platform; the platform pays sellers after commission, by manual settlement |
| How does an order split? | One parent order, one seller order per seller, immutable snapshots |
| How is consistency kept? | Saga orchestration for checkout; transactional outbox and idempotent consumers for everything else |
| What is explicitly absent? | Cash on Delivery, automated payouts, promotions, reviews, AI, native apps |

## 2. Business model

| Aspect | Decision | Label |
|---|---|---|
| Model | Multi-vendor B2C marketplace | `Confirmed` |
| Seller onboarding | Application plus mandatory admin approval before any selling | `Confirmed` |
| Payment collection | Platform collects the entire customer payment | `Confirmed` |
| Fulfilment | Hybrid per seller order: `SELLER_FULFILLED` or `PLATFORM_ARRANGED` | `Confirmed` |
| Commission | Platform commission per seller order, rule-driven with a stored snapshot | `Confirmed` |
| Settlement | Admin-managed batches; money moves outside the platform | `Confirmed` |
| Cash on Delivery | Disabled — not offered, not modelled | `Confirmed` |
| Currency | INR only, stored as integer paise | `Confirmed` |
| Geography | India, serviceable pincodes as reference data | `Proposed` |

Revenue is the commission retained from each seller order, recorded in the seller ledger and reflected in each settlement. Rates and their calculation base are `Pending Decision` PD-08 and must remain configuration.

## 3. Scope and exclusions

### 3.1 In scope

Customer registration, authentication, profile and addresses · seller application, review, approval, rejection, suspension · seller catalogue with variants, SKUs, images and moderation · inventory with reservations, release, commit and movements · product discovery, search, filtering, sorting, pagination · cart and wishlist · single checkout across multiple sellers · parent order with seller child orders · platform payment with verification, webhooks and refunds · commission, seller earnings ledger and admin settlement records · hybrid fulfilment, shipments and tracking · email notifications, audit trail and role enforcement.

### 3.2 Out of scope

| Item | Status |
|---|---|
| Cash on Delivery | `Not in MVP Scope` |
| Automated seller payouts and split settlement automation | `Not in MVP Scope` |
| Coupons, promotions, discounts engine | `Not in MVP Scope` |
| Product reviews and ratings | `Not in MVP Scope` |
| AI assistant, recommendations, dedicated search infrastructure | `Not in MVP Scope` |
| Native mobile applications | `Not in MVP Scope` |
| International currencies and cross-border tax | `Not in MVP Scope` |
| Automated integration with every courier | `Not in MVP Scope` |
| BI warehouse, multi-region deployment | `Not in MVP Scope` |
| Support ticketing | `Not in MVP Scope` (A-12) |
| Deployment and cloud infrastructure | Outside this phase |

Excluded items are not modelled as services, tables or endpoints. Future candidates are listed in §20.3, never in the MVP architecture.

## 4. Confirmed business decisions

1. **Seller approval gates selling.** No product, stock, order or shipment action is possible for an unapproved seller.
2. **The platform owns the money.** One payment per parent order, collected online, verified server-side.
3. **COD does not exist.** There is no payment method, order state, table column or UI option for it.
4. **One checkout, many sellers.** One parent order and one seller order per seller, each with its own fulfilment and commission.
5. **Snapshots are immutable.** Product, price, tax, seller, shipping and address data are frozen at checkout.
6. **No distributed transactions.** Checkout is a saga with explicit compensation.
7. **Ownership comes from the token.** A `sellerId` or `customerId` in a request body is never trusted.
8. **Settlement is manual.** The system records and reviews; a human transfers money and records the reference.
9. **One writer per database.** Cross-service data is obtained by API or event only.
10. **Undecided policy stays configuration.** No rate, window or threshold is hardcoded.

## 5. Technology stack

| Layer | Technology | Label |
|---|---|---|
| Frontend | Angular, TypeScript strict | `Confirmed` |
| Backend | Java, Spring Boot | `Confirmed` |
| Architecture | Microservices, database per service | `Confirmed` |
| Gateway | Spring Cloud Gateway | `Confirmed` |
| Messaging | Apache Kafka | `Confirmed` |
| Database | PostgreSQL | `Confirmed` |
| Migrations | Flyway | `Confirmed` |
| Cache | Redis for cache and rate limiting only | `Confirmed` scope |
| Payments | Razorpay | `Confirmed` provider, suitability PD-15 |
| Local environment | Docker Compose | `Confirmed` |
| Versions | Java 25, Boot 4.0.9, Cloud 2025.1.4 | `Open – Proposed` (PD-44) |
| Portal packaging | One Angular workspace, three applications | `Open – Proposed` (PD-31) |
| Email provider | Abstracted behind a port | `Pending Decision` (PD-27) |
| Object storage | Provider-neutral, S3-compatible | `Pending Decision` (PD-35) |

Full detail: [technology-stack.md](01-ARCHITECTURE/technology-stack.md).

## 6. Overall system architecture

```mermaid
flowchart TB
    subgraph Clients
        CU["Customer portal"]
        SE["Seller portal"]
        AD["Admin portal"]
    end
    GW["API Gateway<br/>routing · JWT · CORS · rate limit · correlation"]
    subgraph Services["11 business microservices"]
        AUTH["Auth"]
        USER["User"]
        SELLER["Seller"]
        CAT["Catalog"]
        INV["Inventory"]
        CART["Cart"]
        ORD["Order"]
        PAY["Payment"]
        COM["Commission"]
        SHIP["Shipping"]
        NOTIF["Notification"]
    end
    subgraph Data["One PostgreSQL database per service"]
        DB[("auth_db · user_db · seller_db · catalog_db<br/>inventory_db · cart_db · order_db<br/>payment_db · commission_db · shipping_db · notification_db")]
    end
    K[["Kafka + outbox"]]
    RZP["Razorpay"]
    MAIL["Email provider"]

    CU --> GW
    SE --> GW
    AD --> GW
    GW --> Services
    Services --> Data
    Services <--> K
    PAY <--> RZP
    NOTIF --> MAIL
```

| Layer | Rule |
|---|---|
| Client | Angular portals; no business rules; no direct service access |
| Edge | Single gateway; coarse authorisation; no business data |
| Service | Owns its data, validates the token independently, enforces ownership |
| Data | One database per service; no cross-database foreign keys |
| Messaging | At-least-once with idempotent consumers; outbox for state changes |
| External | Razorpay for money; email provider for messages; carriers manual in the MVP |

Full detail: [system-architecture.md](01-ARCHITECTURE/system-architecture.md) · [api-gateway.md](01-ARCHITECTURE/api-gateway.md) · [service-communication.md](01-ARCHITECTURE/service-communication.md).

## 7. The eleven business microservices

| # | Service | Database | Tables | Endpoints | Events produced | Doc |
|---|---|---|---|---|---|---|
| 1 | Authentication & Identity | `auth_db` | 8 | 16 | 5 | [auth-service.md](02-SERVICE-DOCUMENTATION/auth-service.md) |
| 2 | User Management | `user_db` | 2 | 13 | 1 | [user-service.md](02-SERVICE-DOCUMENTATION/user-service.md) |
| 3 | Seller Management | `seller_db` | 4 | 21 | 6 | [seller-service.md](02-SERVICE-DOCUMENTATION/seller-service.md) |
| 4 | Product Catalog | `catalog_db` | 8 | 31 | 7 | [catalog-service.md](02-SERVICE-DOCUMENTATION/catalog-service.md) |
| 5 | Inventory Management | `inventory_db` | 3 | 9 | 6 | [inventory-service.md](02-SERVICE-DOCUMENTATION/inventory-service.md) |
| 6 | Cart & Wishlist | `cart_db` | 4 | 11 | 0 | [cart-service.md](02-SERVICE-DOCUMENTATION/cart-service.md) |
| 7 | Order Management | `order_db` | 9 | 19 | 9 | [order-service.md](02-SERVICE-DOCUMENTATION/order-service.md) |
| 8 | Payment Management | `payment_db` | 4 | 10 | 7 | [payment-service.md](02-SERVICE-DOCUMENTATION/payment-service.md) |
| 9 | Commission Management | `commission_db` | 6 | 18 | 4 | [commission-service.md](02-SERVICE-DOCUMENTATION/commission-service.md) |
| 10 | Shipping & Delivery | `shipping_db` | 4 | 14 | 4 | [shipping-service.md](02-SERVICE-DOCUMENTATION/shipping-service.md) |
| 11 | Notification Management | `notification_db` | 4 | 8 | 1 | [notification-service.md](02-SERVICE-DOCUMENTATION/notification-service.md) |
| — | **Total** | 11 databases | **56** | **170** | **50** | |

Counting notes:

- Table counts are **domain tables only**, each specified with full column detail in its service document. Two shared technical tables, `outbox_events` and `processed_events`, are defined once in [database-overview.md](03-DATABASE-DESIGN/database-overview.md#11-standard-technical-tables) and exist in every publishing or consuming database; they are not repeated or counted per service.
- Endpoint counts include internal `/internal/v1` endpoints, which are not publicly routed.
- Cart publishes no events; its database therefore has no outbox.

## 8. API Gateway and infrastructure components

The gateway is **not** a business microservice. It has no database and no business logic.

| Responsibility | Detail |
|---|---|
| Routing | `/api/v1/**` to the owning service by path |
| Edge authentication | JWT signature, expiry, issuer, audience, token type |
| Coarse authorisation | Path/role matrix; fine checks stay in services |
| CORS | Configured portal origins only |
| Rate limiting | Anonymous, authenticated, auth endpoints and checkout classes |
| Correlation | Accept or generate `X-Correlation-Id`, propagate everywhere |
| Error normalisation | Gateway failures use the standard error body |
| Blocked paths | `/internal/**`, `/actuator/**`, unversioned `/api/**` |

Supporting infrastructure: Kafka, Redis, object storage, the email provider and Razorpay. Detail: [api-gateway.md](01-ARCHITECTURE/api-gateway.md).

## 9. Service responsibilities

| Service | Owns | Never owns |
|---|---|---|
| Auth | Credentials, login identity, roles, permissions, refresh/reset/verification tokens | Profiles, addresses, seller status |
| User | Customer profile and addresses | Credentials, orders |
| Seller | Seller accounts, applications, documents, status history | Products, stock, orders |
| Catalog | Categories, brands, products, variants, SKUs, images, attributes, moderation | Stock quantity |
| Inventory | Stock, reservations, movements | Price, product content |
| Cart | Carts, cart lines, wishlists | Authoritative price or stock |
| Order | Parent/seller orders, snapshots, saga, status, cancellation and return requests | Payments, shipments, commission |
| Payment | Gateway orders, transactions, webhooks, refunds | Seller balances |
| Commission | Rules, commission rows, earnings ledger, settlements | Customer payments |
| Shipping | Shipments, tracking, delivery history, serviceability | Order master status |
| Notification | Templates, notifications, attempts, preferences | Any business state |

Comparison and boundaries: [microservices-overview.md](01-ARCHITECTURE/microservices-overview.md).

## 10. Database ownership

| Database | Owner | Domain tables |
|---|---|---|
| `auth_db` | auth-service | users, roles, permissions, user_roles, role_permissions, refresh_tokens, password_reset_tokens, verification_tokens |
| `user_db` | user-service | customer_profiles, customer_addresses |
| `seller_db` | seller-service | sellers, seller_applications, seller_documents, seller_status_history |
| `catalog_db` | catalog-service | categories, brands, products, product_variants, product_images, product_attributes, product_attribute_values, product_moderation_history |
| `inventory_db` | inventory-service | inventory, inventory_reservations, stock_movements |
| `cart_db` | cart-service | carts, cart_items, wishlists, wishlist_items |
| `order_db` | order-service | orders, seller_orders, order_items, order_status_history, seller_order_status_history, cancellation_requests, return_requests, saga_state, idempotency_keys, outbox_events, processed_events |
| `payment_db` | payment-service | payments, payment_transactions, refunds, payment_webhook_events, outbox_events, processed_events |
| `commission_db` | commission-service | commission_rules, seller_commissions, seller_earnings, settlements, settlement_items, commission_adjustments |
| `shipping_db` | shipping-service | shipments, shipment_tracking, delivery_status_history, serviceable_pincodes |
| `notification_db` | notification-service | notification_templates, notifications, delivery_attempts, notification_preferences |

Rules: no cross-service reads, no cross-database foreign keys, external IDs stored as plain columns, one Flyway history per database. Full register, aliases and justifications: [database-ownership.md](03-DATABASE-DESIGN/database-ownership.md).

## 11. Master ER diagram reference

The consolidated diagram is split by domain so each stays readable: identity, seller, supply, demand, money and fulfilment, plus a logical cross-service reference map.

Every line inside a diagram is a real foreign key. Lines between domains are **logical only** and must never be implemented as constraints.

See [master-er-diagram.md](03-DATABASE-DESIGN/master-er-diagram.md). Individual service ERDs are in each service document.

## 12. API standards

| Topic | Standard |
|---|---|
| Base path | `/api/v1`, plural resources, JSON UTF-8 |
| Versioning | New version for breaking changes; additive changes within v1 |
| Success | `{ "data": …, "meta": { "correlationId": … } }` |
| Errors | `timestamp, status, code, message, path, correlationId, fieldErrors[]` |
| Pagination | Zero-based `page`, `size` default 20, maximum 100 |
| Sorting | Explicit allowlist per endpoint; unknown field → `400` |
| Money | Integer paise plus currency code |
| Time | ISO-8601 UTC |
| Headers | `Authorization`, `X-Correlation-Id`, `Idempotency-Key` where required |
| Idempotency | Checkout, payment creation, refunds, reservation |
| Internal | `/internal/v1/**`, caller allowlist, never publicly routed |

Full detail with examples: [api-contracts.md](04-INTEGRATION/api-contracts.md).

## 13. Kafka architecture and event catalogue

| Element | Rule |
|---|---|
| Topic | `slicko.<domain>.<aggregate>.v1` |
| Key | Aggregate public ID, or `sellerId:sku` for inventory |
| Envelope | `eventId, eventType, aggregateId, occurredAt, version, correlationId, payload` |
| Publishing | Transactional outbox, relayed after commit |
| Delivery | At-least-once; consumers deduplicate |
| Retry | `<topic>.retry` with bounded backoff |
| Dead letter | `<topic>.dlt`, preserved headers, alerting |
| Replay | Documented procedure, safe because effects are idempotent |

### 13.1 Event catalogue by producer

| Producer | Topic | Events |
|---|---|---|
| Auth | `slicko.auth.user.v1` | `USER_REGISTERED`, `USER_EMAIL_VERIFIED`, `PASSWORD_RESET_COMPLETED`, `ACCOUNT_LOCKED`, `USER_ROLE_CHANGED` |
| User | `slicko.user.profile.v1` | `CUSTOMER_PROFILE_CREATED` |
| Seller | `slicko.seller.seller.v1` | `SELLER_APPLICATION_SUBMITTED`, `SELLER_APPROVED`, `SELLER_REJECTED`, `SELLER_SUSPENDED`, `SELLER_REINSTATED`, `SELLER_DEACTIVATED` |
| Catalog | `slicko.catalog.product.v1` | `PRODUCT_CREATED`, `PRODUCT_UPDATED`, `PRODUCT_SUBMITTED_FOR_REVIEW`, `PRODUCT_APPROVED`, `PRODUCT_REJECTED`, `PRODUCT_ACTIVATED`, `PRODUCT_DEACTIVATED` |
| Inventory | `slicko.inventory.inventory.v1` | `INVENTORY_RESERVED`, `INVENTORY_REJECTED`, `INVENTORY_COMMITTED`, `INVENTORY_RELEASED`, `STOCK_ADJUSTED`, `LOW_STOCK_THRESHOLD_REACHED` |
| Order | `slicko.order.order.v1` | `ORDER_CREATED`, `ORDER_CONFIRMED`, `SELLER_ORDER_CONFIRMED`, `SELLER_ORDER_STATUS_CHANGED`, `ORDER_PARTIALLY_FULFILLED`, `ORDER_COMPLETED`, `ORDER_CANCELLED`, `ORDER_REFUND_PENDING`, `ORDER_REFUNDED` |
| Payment | `slicko.payment.payment.v1` | `PAYMENT_INITIATED`, `PAYMENT_SUCCESSFUL`, `PAYMENT_FAILED`, `PAYMENT_EXPIRED`, `REFUND_INITIATED`, `REFUND_COMPLETED`, `REFUND_FAILED` |
| Commission | `slicko.commission.commission.v1` | `COMMISSION_CALCULATED`, `COMMISSION_ADJUSTED`, `SETTLEMENT_CREATED`, `SETTLEMENT_PAID` |
| Shipping | `slicko.shipping.shipment.v1` | `SHIPMENT_CREATED`, `ORDER_SHIPPED`, `ORDER_DELIVERED`, `SHIPMENT_DELIVERY_FAILED` |
| Notification | `slicko.notification.notification.v1` | `NOTIFICATION_PERMANENTLY_FAILED` |

**Total: 50 event types across 10 topics.** Cart publishes none.

Full payloads, consumers and idempotency anchors: [kafka-events.md](04-INTEGRATION/kafka-events.md).

## 14. Authentication and authorisation

| Aspect | Rule |
|---|---|
| Token | JWT access token, RS256, 15 minutes `Proposed` |
| Refresh | Opaque token, hashed at rest, rotated on use, reuse revokes the family |
| Claims | `sub` = user public UUID, `roles`, optional `perms` |
| Validation | Gateway and every service validate signature, expiry, issuer, audience, type |
| Roles | `SUPER_ADMIN`, `ADMIN`, `SUPPORT`, `CUSTOMER`, `SELLER` |
| Registration | Public registration creates `CUSTOMER` only |
| Seller role | Granted only by the seller approval path; revoked on suspension or deactivation |
| Admin roles | Assigned only by `SUPER_ADMIN`; never self-selectable |
| Ownership | `customerId` from `sub`; `sellerId` resolved through Seller Service; never from the body |
| Foreign resources | Return `404`, not `403`, to avoid existence leaks |
| Internal calls | `/internal/v1` with `X-Caller-Service` allowlist and JWT validation |
| Webhooks | Signature verified over the raw body; event persisted before acknowledgement |
| Secrets | Configuration only; never in code, logs, events or the database |

Permission catalogue and role mapping: [auth-service.md](02-SERVICE-DOCUMENTATION/auth-service.md#43-permissions).

## 15. Major business workflows

| # | Workflow | Owner | Key guarantee |
|---|---|---|---|
| W1 | Registration and login | Auth | Identity exists before any profile; generic failures |
| W2 | Seller application and approval | Seller | No selling before approval |
| W3 | Product creation and moderation | Catalog | Only approved active products are public |
| W4 | Browsing and availability | Catalog, Inventory | Availability is a hint, never a promise |
| W5 | Cart and wishlist | Cart | Problems visible before checkout |
| W6 | Multi-vendor checkout | Order | One parent, N seller orders, immutable snapshots |
| W7 | Inventory reservation | Inventory | No oversell under concurrency |
| W8 | Payment collection | Payment | Verified capture only; no COD |
| W9 | Order confirmation | Order | Confirmed only with valid stock and verified payment |
| W10 | Commission calculation | Commission | Once per seller order, rule snapshot |
| W11 | Hybrid shipping | Shipping | Mode enforced per seller order |
| W12 | Tracking and delivery | Shipping | Monotonic status, deduplicated events |
| W13 | Cancellation and refund | Order, Payment | Never over-refund; commission reversed |
| W14 | Seller settlement | Commission | Each ledger entry settled once |

```mermaid
flowchart LR
    A["Apply"] --> B["Approve"]
    B --> C["Product"]
    C --> D["Moderate"]
    D --> E["Browse"]
    E --> F["Cart"]
    F --> G["Checkout"]
    G --> H["Reserve"]
    H --> I["Pay"]
    I --> J["Confirm"]
    J --> K["Ship"]
    K --> L["Deliver"]
    L --> M["Commission eligible"]
    M --> N["Settle"]
    J --> O["Cancel / return"]
    O --> P["Refund + reverse"]
```

Step-by-step detail with failure handling: [integration-workflows.md](04-INTEGRATION/integration-workflows.md).

## 16. Customer, seller and admin portals

| Portal | Users | Scope | Design status |
|---|---|---|---|
| Customer | `CUSTOMER` | Browse, product, cart, wishlist, checkout, payment, orders, tracking, profile, addresses | Screens known from the guide; layout `UI Design Pending` |
| Seller | `SELLER`, applicants | Application and status, dashboard, products, inventory, orders, fulfilment, earnings, settings | All screens `Proposed Screen – UI Design Pending` |
| Admin | `ADMIN`, `SUPER_ADMIN`, `SUPPORT` | Dashboard, seller approval, product moderation, catalogue, customers, orders, refunds, payments, commission, settlements, operations, roles | Dashboard exists in the reference; layout `UI Design Pending` |

All three are Angular applications in one workspace `Proposed`. Role-based route guards exist in the UI, but every rule is enforced again by the API.

> **Design limitation, stated plainly:** the SLICKO UI/UX design file was not available while this package was written. No screen is described as reproducing it. See [customer-portal.md](05-FRONTEND/customer-portal.md), [seller-portal.md](05-FRONTEND/seller-portal.md) and [admin-portal.md](05-FRONTEND/admin-portal.md).

## 17. Testing strategy

| Level | Coverage |
|---|---|
| Unit | Money, stock, state transitions, rule precedence, validation |
| Service | Transactions, outbox coupling, idempotency, authorisation |
| Controller | Every endpoint's success, validation, auth, conflict and failure paths |
| Repository | Constraints, generated columns, migrations from empty, query plans |
| Integration | Real PostgreSQL and Kafka, gateway stubbed |
| Contract | OpenAPI and event schema compatibility |
| Security | Isolation, escalation, token rotation, webhook signatures |
| Concurrency | Last unit, duplicate checkout, duplicate webhook, parallel refunds |
| E2E | Approval → product → cart → checkout → payment → shipment → delivery → refund → settlement |

Quality gate: build passes, migrations run from empty, unit and integration tests pass, API documentation updated, no cross-service database access.

Detail and negative-scenario list: [testing-strategy.md](06-IMPLEMENTATION/testing-strategy.md).

## 18. Development phases

| Stage | Theme | Exit gate |
|---|---|---|
| 0 | Contract alignment | Ownership, roles, errors, envelopes frozen |
| 1 | Foundation | All services build, start and migrate |
| 2 | Identity and seller | Customer and approved-seller flows pass |
| 3 | Catalogue and stock | Product publishable; stock concurrency passes |
| 4 | Shopping | Multi-seller cart validates |
| 5 | Checkout and payment | Success, failure, duplicate and late payment pass |
| 6 | Commission and shipping | Correct commission and fulfilment per seller order |
| 7 | Notifications and hardening | MVP acceptance passes |

Detail: [development-phases.md](06-IMPLEMENTATION/development-phases.md).

## 19. Dependencies and integration points

### 19.1 Service dependencies

| Consumer | Depends on | Mode | Failure behaviour |
|---|---|---|---|
| Order | Catalog, Seller, User, Auth, Inventory, Payment | Sync | Fail closed; checkout aborts or compensates |
| Cart | Catalog, Inventory | Sync | Degrade to cached hint |
| Catalog | Seller | Sync | Reject write |
| Auth | Seller | Sync | Login succeeds without seller role |
| Payment | Order | Sync | Reject payment creation |
| Shipping | Order, Seller | Sync | Reject shipment action |
| Commission | Order | Sync (repair only) | Prefer event payload |
| All consumers | Kafka | Async | Retry, then DLT |

### 19.2 External integration points

| Integration | Owner | MVP behaviour | Status |
|---|---|---|---|
| Razorpay orders, verification, refunds, webhooks | Payment | Full online flow, signature verified | `Confirmed` |
| Email provider | Notification | Transactional email with retries | Provider `Pending Decision` |
| Object storage | Catalog, Seller | Media by key, signed access | Provider `Pending Decision` |
| Courier | Shipping | Manual carrier and tracking entry | Carrier API `Not in MVP Scope` |

## 20. Pending decisions and assumptions

### 20.1 Business policies awaiting a decision

Tax and invoice rules (PD-04) · commission rate and base (PD-08) · shipping charge and payer (PD-06) · serviceability enforcement (PD-07) · cancellation window (PD-11) · return policy (PD-12) · refund timing (PD-13) · settlement cadence and evidence (PD-09) · seller KYC set (PD-19) · fulfilment mode ownership (PD-15) · seller SLA (PD-16) · carrier choice (PD-17).

### 20.2 Technical decisions awaiting confirmation

Java/Spring versions (PD-44) · portal packaging (PD-31) · email provider (PD-27) · object storage (PD-35) · search approach (PD-36) · rate limits (PD-38) · observability stack (PD-39) · data retention (PD-40) · reservation TTL (PD-01).

### 20.3 Assumptions made by this documentation

| Assumption | Status | If wrong |
|---|---|---|
| Reservation TTL of 15 minutes in examples | `Open – Proposed` | Change configuration; no schema impact |
| One payment per parent order | `Proposed` | Schema allows several payments; orchestration changes |
| Commission triggers on seller-order confirmation | `Proposed` | Trigger moves; ledger uniqueness still protects |
| Cart lines keyed by SKU | `Proposed` | Variant-level lines need a migration |
| Shipments 1:N per seller order, one open at a time | `Proposed` | Drop one partial index for split shipment |
| Single Angular workspace | `Open – Proposed` | Split repositories; contracts unchanged |
| No guest checkout | `Proposed` | Add anonymous cart and identity step |
| Email-only notifications | `Confirmed` (email), SMS `Not in MVP Scope` | New provider and channel enum |

### 20.4 Future considerations (not MVP)

Promotions and coupons · reviews and ratings · dedicated search engine · support ticketing · automated seller payouts · carrier API integration · returns pickup logistics · recommendation engine · BI warehouse · multi-currency · mobile apps · SMS and push.

Nothing in this list is modelled in the MVP schema or contracts.

## 21. Document index

| Document | Purpose |
|---|---|
| [README.md](README.md) | Navigation, labels, conventions |
| [00-MASTER-PROJECT-DOCUMENT.md](00-MASTER-PROJECT-DOCUMENT.md) | This document |
| [01-ARCHITECTURE/system-architecture.md](01-ARCHITECTURE/system-architecture.md) | Architecture and boundaries |
| [01-ARCHITECTURE/microservices-overview.md](01-ARCHITECTURE/microservices-overview.md) | Service comparison |
| [01-ARCHITECTURE/service-communication.md](01-ARCHITECTURE/service-communication.md) | Communication matrix |
| [01-ARCHITECTURE/technology-stack.md](01-ARCHITECTURE/technology-stack.md) | Stack and open tech decisions |
| [01-ARCHITECTURE/api-gateway.md](01-ARCHITECTURE/api-gateway.md) | Gateway specification |
| [02-SERVICE-DOCUMENTATION/](02-SERVICE-DOCUMENTATION/auth-service.md) | Eleven service documents |
| [03-DATABASE-DESIGN/database-overview.md](03-DATABASE-DESIGN/database-overview.md) | Database standards |
| [03-DATABASE-DESIGN/database-ownership.md](03-DATABASE-DESIGN/database-ownership.md) | Ownership register |
| [03-DATABASE-DESIGN/master-er-diagram.md](03-DATABASE-DESIGN/master-er-diagram.md) | Consolidated ER diagrams |
| [04-INTEGRATION/api-contracts.md](04-INTEGRATION/api-contracts.md) | API standards |
| [04-INTEGRATION/kafka-events.md](04-INTEGRATION/kafka-events.md) | Event catalogue and rules |
| [04-INTEGRATION/integration-workflows.md](04-INTEGRATION/integration-workflows.md) | Fourteen workflows |
| [05-FRONTEND/customer-portal.md](05-FRONTEND/customer-portal.md) | Storefront |
| [05-FRONTEND/seller-portal.md](05-FRONTEND/seller-portal.md) | Seller portal |
| [05-FRONTEND/admin-portal.md](05-FRONTEND/admin-portal.md) | Admin portal |
| [06-IMPLEMENTATION/development-phases.md](06-IMPLEMENTATION/development-phases.md) | Phases and gates |
| [06-IMPLEMENTATION/team-responsibilities.md](06-IMPLEMENTATION/team-responsibilities.md) | Role ownership |
| [06-IMPLEMENTATION/testing-strategy.md](06-IMPLEMENTATION/testing-strategy.md) | Test approach |
| [07-APPENDICES/source-traceability.md](07-APPENDICES/source-traceability.md) | Requirements traceability |
| [07-APPENDICES/pending-decisions.md](07-APPENDICES/pending-decisions.md) | Decision register |

---

**Package status:** documentation complete for the MVP scope. The source code for all eleven business services, the gateway and Eureka is in this repository, with Docker Compose for the local stack. The UI design reference was unavailable; frontend layout is `UI Design Pending`. Business policies remain configuration until decided.

