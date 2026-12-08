# Slicko — Technical Documentation Package

**Multi-vendor B2C e-commerce marketplace**
Version 1.0 · 08 December 2026 · Prepared for the Slicko engineering team

---

## 1. What this package is

This folder is the implementation reference for the Slicko MVP. It describes the agreed architecture, the eleven business microservices, every service-owned database table, the REST and Kafka contracts between services, the three frontend portals and the implementation plan.

It is **documentation only**. It contains no application source code, no infrastructure configuration and no deployment assets. Deployment and cloud infrastructure are outside the current scope by an explicit project decision.

## 2. Source documents and a known gap

| Source | Status | How it is used here |
|---|---|---|
| Slicko MVP Architecture & Team Implementation Guide, v1.0, 08 Dec 2026 | **Available — primary source of truth** | Scope, confirmed decisions, service boundaries, database ownership, status models, API/Kafka conventions, workflows, phases |
| SLICKO UI/UX Design (PDF) | **Not available during authoring** | Screens referenced by the guide are documented from their described journeys only. Screen-level layout, components, copy and visual states are labelled `UI Design Pending` |

Because the design file was unavailable, **no document in this package claims to describe a visual layout taken from it**. Where a screen or interaction is required by the business scope but is not evidenced by the design, it is labelled `Proposed Screen – UI Design Pending`. See [pending-decisions.md](07-APPENDICES/pending-decisions.md) and [source-traceability.md](07-APPENDICES/source-traceability.md).

## 3. Decision labels

Every non-obvious statement in this package carries one of these labels, or is plainly a description of an agreed requirement.

| Label | Meaning |
|---|---|
| `Confirmed` | Explicitly established in the primary project guide or an approved business decision. |
| `Proposed` | A technical recommendation from this documentation. It is not an approved business requirement. |
| `Pending Decision` | Requires business or technical confirmation before implementation. Tracked in [pending-decisions.md](07-APPENDICES/pending-decisions.md). |
| `Not in MVP Scope` | Explicitly excluded or not approved for the MVP. |
| `UI Design Pending` | The screen or interaction is required but is not represented in the available design reference. |

A technical recommendation is never presented as an approved business rule. Where a policy value is unknown, the documentation states that it must remain configurable and marks dependent behaviour as blocked.

## 4. The system in one table

| Component | Role | Database |
|---|---|---|
| Angular customer / seller / admin portals | Three role-scoped frontends | — |
| API Gateway (Spring Cloud Gateway) | Single public entry point: routing, edge JWT validation, CORS, rate limiting, correlation IDs | none |
| 1. Authentication & Identity Service | Credentials, login identity, roles, permissions, refresh tokens | `auth_db` |
| 2. User Management Service | Customer profile and delivery addresses | `user_db` |
| 3. Seller Management Service | Seller application, approval lifecycle, seller status | `seller_db` |
| 4. Product Catalog Service | Categories, brands, products, variants, SKUs, images, pricing | `catalog_db` |
| 5. Inventory Management Service | On-hand/reserved stock, reservations, stock movements | `inventory_db` |
| 6. Cart & Wishlist Service | Customer cart, cart lines, wishlist | `cart_db` |
| 7. Order Management Service | Parent/seller orders, snapshots, checkout Saga, order lifecycle | `order_db` |
| 8. Payment Management Service | Razorpay orders, payment attempts, webhooks, refunds | `payment_db` |
| 9. Commission Management Service | Commission rules, seller earnings ledger, settlements | `commission_db` |
| 10. Shipping & Delivery Service | Fulfilment method, shipments, tracking, delivery history | `shipping_db` |
| 11. Notification Management Service | Templates, notifications, delivery attempts, preferences | `notification_db` |

The API Gateway is **infrastructure**, not a business microservice. There are exactly **eleven** business microservices, and no additional service (promotion, reviews, reporting, AI, support) exists in the MVP.

## 5. Document map

```text
docs/slicko/
├── README.md                             ← you are here
├── 00-MASTER-PROJECT-DOCUMENT.md         ← main entry point for new joiners
├── 01-ARCHITECTURE/
├── 02-SERVICE-DOCUMENTATION/
├── 03-DATABASE-DESIGN/
├── 04-INTEGRATION/
├── 05-FRONTEND/
├── 06-IMPLEMENTATION/
└── 07-APPENDICES/
```

### 5.1 Orientation and architecture

| Document | Contents |
|---|---|
| [00-MASTER-PROJECT-DOCUMENT.md](00-MASTER-PROJECT-DOCUMENT.md) | Project overview, scope, all services, ownership, standards, workflows, phases, pending decisions, links |
| [01-ARCHITECTURE/system-architecture.md](01-ARCHITECTURE/system-architecture.md) | End-to-end architecture diagram, security boundaries, data flows |
| [01-ARCHITECTURE/microservices-overview.md](01-ARCHITECTURE/microservices-overview.md) | Side-by-side comparison of all eleven services |
| [01-ARCHITECTURE/service-communication.md](01-ARCHITECTURE/service-communication.md) | Communication matrix: who calls whom, synchronously or asynchronously, and why |
| [01-ARCHITECTURE/technology-stack.md](01-ARCHITECTURE/technology-stack.md) | Confirmed stack and unresolved technology decisions |
| [01-ARCHITECTURE/api-gateway.md](01-ARCHITECTURE/api-gateway.md) | Gateway routes, filters, rate limits, error normalisation |

### 5.2 Business microservices

| # | Service document | Database | Tables |
|---|---|---|---|
| 1 | [auth-service.md](02-SERVICE-DOCUMENTATION/auth-service.md) | `auth_db` | 8 |
| 2 | [user-service.md](02-SERVICE-DOCUMENTATION/user-service.md) | `user_db` | 2 |
| 3 | [seller-service.md](02-SERVICE-DOCUMENTATION/seller-service.md) | `seller_db` | 4 |
| 4 | [catalog-service.md](02-SERVICE-DOCUMENTATION/catalog-service.md) | `catalog_db` | 8 |
| 5 | [inventory-service.md](02-SERVICE-DOCUMENTATION/inventory-service.md) | `inventory_db` | 3 |
| 6 | [cart-service.md](02-SERVICE-DOCUMENTATION/cart-service.md) | `cart_db` | 4 |
| 7 | [order-service.md](02-SERVICE-DOCUMENTATION/order-service.md) | `order_db` | 9 |
| 8 | [payment-service.md](02-SERVICE-DOCUMENTATION/payment-service.md) | `payment_db` | 4 |
| 9 | [commission-service.md](02-SERVICE-DOCUMENTATION/commission-service.md) | `commission_db` | 6 |
| 10 | [shipping-service.md](02-SERVICE-DOCUMENTATION/shipping-service.md) | `shipping_db` | 4 |
| 11 | [notification-service.md](02-SERVICE-DOCUMENTATION/notification-service.md) | `notification_db` | 4 |

### 5.3 Data

| Document | Contents |
|---|---|
| [03-DATABASE-DESIGN/database-overview.md](03-DATABASE-DESIGN/database-overview.md) | Database-per-service rules, naming, types, indexing, migrations, standard technical tables |
| [03-DATABASE-DESIGN/database-ownership.md](03-DATABASE-DESIGN/database-ownership.md) | Ownership register, table-name reconciliation, justification for added tables |
| [03-DATABASE-DESIGN/master-er-diagram.md](03-DATABASE-DESIGN/master-er-diagram.md) | Consolidated logical ER diagrams split by domain; no cross-database foreign keys |

### 5.4 Integration

| Document | Contents |
|---|---|
| [04-INTEGRATION/api-contracts.md](04-INTEGRATION/api-contracts.md) | Gateway contract, versioning, envelopes, errors, pagination, idempotency, inter-service REST |
| [04-INTEGRATION/kafka-events.md](04-INTEGRATION/kafka-events.md) | Topic catalogue, full event catalogue, envelope, outbox, deduplication, retries, DLT, replay |
| [04-INTEGRATION/integration-workflows.md](04-INTEGRATION/integration-workflows.md) | Fourteen end-to-end workflows with service responsibilities and compensation paths |

### 5.5 Frontend

| Document | Contents |
|---|---|
| [05-FRONTEND/customer-portal.md](05-FRONTEND/customer-portal.md) | Storefront screens, routes, states, API mapping |
| [05-FRONTEND/seller-portal.md](05-FRONTEND/seller-portal.md) | Seller screens (all `Proposed Screen – UI Design Pending`) |
| [05-FRONTEND/admin-portal.md](05-FRONTEND/admin-portal.md) | Admin screens: approval, moderation, refunds, commission, settlements |

### 5.6 Implementation and appendices

| Document | Contents |
|---|---|
| [06-IMPLEMENTATION/development-phases.md](06-IMPLEMENTATION/development-phases.md) | Stages 0–7, dependencies, deliverables, exit criteria |
| [06-IMPLEMENTATION/team-responsibilities.md](06-IMPLEMENTATION/team-responsibilities.md) | Role-based ownership and handoff rules |
| [06-IMPLEMENTATION/testing-strategy.md](06-IMPLEMENTATION/testing-strategy.md) | Test levels, tools, gates, environment and data strategy |
| [07-APPENDICES/source-traceability.md](07-APPENDICES/source-traceability.md) | Requirement → source mapping, ambiguities, conflict resolutions |
| [07-APPENDICES/pending-decisions.md](07-APPENDICES/pending-decisions.md) | The single register of open decisions |

## 6. Suggested reading order

| Reader | Order |
|---|---|
| New joiner, any role | `00-MASTER-PROJECT-DOCUMENT.md` → `system-architecture.md` → `microservices-overview.md` |
| Backend service owner | Master → your service document → `database-overview.md` → `api-contracts.md` → `kafka-events.md` |
| Frontend developer | Master → `api-contracts.md` → your portal document → relevant service API sections |
| QA engineer | Master → `integration-workflows.md` → `testing-strategy.md` → service test sections |
| Tech lead / architect | Everything, starting with `source-traceability.md` and `pending-decisions.md` |

## 7. Conventions at a glance

Full definitions live in [database-overview.md](03-DATABASE-DESIGN/database-overview.md) and [api-contracts.md](04-INTEGRATION/api-contracts.md). The summary:

| Topic | Convention |
|---|---|
| Internal primary keys | `BIGINT GENERATED BY DEFAULT AS IDENTITY` |
| Public identifiers | `public_id UUID` (or a business number such as `order_number`) exposed in APIs; internal IDs never exposed |
| Cross-service references | External UUID stored as a plain column, validated by API or event; **never** a foreign key |
| Money | `BIGINT` integer paise plus a `CHAR(3)` ISO currency code; never `FLOAT`/`DOUBLE`/`NUMERIC` for money |
| Timestamps | `TIMESTAMPTZ`, stored and returned in UTC, ISO-8601 |
| Migrations | Flyway, `src/main/resources/db/migration`, immutable once merged |
| API base path | `/api/v1`, plural resource names, JSON UTF-8 |
| Pagination | Zero-based `?page=0&size=20`, maximum `size=100` |
| Success response | `{ "data": ..., "meta": { "correlationId": "..." } }` |
| Errors | `timestamp, status, code, message, path, correlationId, fieldErrors[]` |
| Correlation | `X-Correlation-Id` accepted at the edge, generated if absent, propagated to services, Kafka headers and logs |
| Idempotency | `Idempotency-Key` header on checkout and other state-creating POSTs |
| Events | Envelope `eventId, eventType, aggregateId, occurredAt, version, correlationId, payload` |
| Event transport | Transactional outbox → Kafka, keyed by `aggregateId`, versioned topics, consumer deduplication |

## 8. Fixed business constraints

These are not open for reinterpretation by implementation teams; changing any of them requires an explicit decision recorded in [pending-decisions.md](07-APPENDICES/pending-decisions.md).

1. The platform collects the full customer payment. **Cash on Delivery does not exist** anywhere in the system — no COD payment method, no COD order state, no COD UI option.
2. A seller may sell only after explicit admin approval. Ownership and seller identity are derived from the authenticated token and Seller Service state, never from request payloads.
3. One checkout may contain items from many sellers, producing **one parent order and one seller order per seller**, with immutable snapshots of product, price, tax, discount, shipping and address data.
4. Fulfilment is chosen **per seller order**: `SELLER_FULFILLED` or `PLATFORM_ARRANGED`.
5. Checkout is reservation-first and saga-driven. There are no distributed transactions and no cross-service database writes.
6. Settlement is recorded and reviewed by admins; automated seller payouts are **not in the MVP**.
7. Each service is the only writer of its own database. Cross-service reads happen through APIs or events only.

## 9. Maintaining this package

- The owning service team updates its service document, ERD entry and event rows in the same change that alters the contract.
- A schema change updates three places: the service document's table section, [database-ownership.md](03-DATABASE-DESIGN/database-ownership.md) if tables are added, and [master-er-diagram.md](03-DATABASE-DESIGN/master-er-diagram.md) if relationships change.
- An event change updates the producing service document, the consuming service documents and [kafka-events.md](04-INTEGRATION/kafka-events.md).
- An endpoint change updates the service document, [api-contracts.md](04-INTEGRATION/api-contracts.md) if a standard changes, and the frontend document that consumes it.
- Open questions are added to [pending-decisions.md](07-APPENDICES/pending-decisions.md) with the next free `PD-nn` identifier; they are never resolved silently inside a document.
