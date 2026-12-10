# Development Phases

**Purpose:** the implementation sequence from contract alignment to MVP acceptance, with dependencies, deliverables and exit criteria.

**Related:** [team-responsibilities.md](team-responsibilities.md) · [testing-strategy.md](testing-strategy.md) · [../00-MASTER-PROJECT-DOCUMENT.md](../00-MASTER-PROJECT-DOCUMENT.md)

## Table of contents

1. [Principles](#1-principles)
2. [Phase overview](#2-phase-overview)
3. [Stage 0 — Contract alignment](#3-stage-0--contract-alignment)
4. [Stage 1 — Foundation](#4-stage-1--foundation)
5. [Stage 2 — Identity and seller](#5-stage-2--identity-and-seller)
6. [Stage 3 — Catalogue and stock](#6-stage-3--catalogue-and-stock)
7. [Stage 4 — Shopping](#7-stage-4--shopping)
8. [Stage 5 — Checkout and payment](#8-stage-5--checkout-and-payment)
9. [Stage 6 — Commission and shipping](#9-stage-6--commission-and-shipping)
10. [Stage 7 — Notifications and hardening](#10-stage-7--notifications-and-hardening)
11. [Cross-stage dependencies](#11-cross-stage-dependencies)
12. [Definition of Done](#12-definition-of-done)
13. [Acceptance checklist](#13-acceptance-checklist)

---

## 1. Principles

1. **Contracts before code.** No service starts implementation on an unagreed API or event contract.
2. **Vertical slices.** Each stage delivers a working flow end to end, not a layer across services.
3. **Money and stock last to be rushed.** Checkout, payment and reservation get the most test time.
4. **Nothing hardcoded that is pending.** Rates, TTLs and policies stay configuration until decided.
5. **No service may block another's delivery.** Consumers degrade; they never wait indefinitely.

## 2. Phase overview

| Stage | Theme | Exit gate |
|---|---|---|
| 0 | Contract alignment | Architecture review approved; contracts frozen for v1 |
| 1 | Foundation | All services build, start and migrate locally |
| 2 | Identity and seller | Customer and approved-seller access flows pass |
| 3 | Catalogue and stock | Approved product is publishable; stock concurrency tests pass |
| 4 | Shopping | Multi-seller cart validates against live product data |
| 5 | Checkout and payment | Successful, failed, duplicate and late-payment paths pass |
| 6 | Commission and shipping | Every seller order has correct commission and fulfilment tracking |
| 7 | Notifications and hardening | MVP acceptance scenarios pass |

## 3. Stage 0 — Contract alignment

**Goal:** remove ambiguity before anyone writes a service.

| Item | Deliverable |
|---|---|
| Service ownership | Ownership register confirmed against [database-ownership.md](../03-DATABASE-DESIGN/database-ownership.md) |
| Identifiers | Public ID strategy, business number formats, external reference rules |
| Roles and permissions | The permission catalogue in [auth-service.md](../02-SERVICE-DOCUMENTATION/auth-service.md) approved |
| Error model | Standard error body and code list frozen |
| Event envelope | Envelope and topic naming frozen |
| API conventions | Versioning, pagination, idempotency, headers frozen |
| Pending decisions | Each PD-xx assigned an owner and a target decision date |
| Architecture decisions | ADR-001 to ADR-009 recorded, including versions (PD-12/34) |
| Seed data | Categories, attributes, commission rules and shipping charge values approved (PD-43) |

**Prerequisites:** this documentation package reviewed by all service owners.

**Exit criteria:**

- No ambiguity remains about which service owns which table or endpoint.
- Every team can list the contracts it consumes and who owns them.
- Open decisions have owners; nothing is assumed in code.

## 4. Stage 1 — Foundation

**Goal:** a skeleton system that builds, starts and migrates.

| Workstream | Deliverable |
|---|---|
| Repository | Monorepo layout, Maven per service, Angular workspace, `contracts/` folders |
| Service skeletons | Spring Boot app per service with health endpoint, standard error handler, correlation filter |
| Gateway | Routing table, JWT filter, rate limiter, CORS, error normalisation |
| Local environment | Docker Compose: PostgreSQL per service, Kafka, Redis, object storage, mail sink |
| Migrations | `V1__init.sql` per service running from empty |
| Outbox infrastructure | Table, relay skeleton, retry configuration |
| Consumer infrastructure | `processed_events`, listener configuration, DLT wiring |
| OpenAPI | Publication per service, even if incomplete |
| CI | Build and test pipeline per service; migration check |

**Prerequisites:** Stage 0 complete; version ADR recorded.

**Exit criteria:**

- Every service starts locally and answers `/actuator/health`.
- Every migration runs from an empty database in CI.
- The gateway routes a request to each service and returns its error body unchanged.
- A synthetic outbox event round-trips through Kafka to a consumer with deduplication proven.

## 5. Stage 2 — Identity and seller

**Goal:** a customer can register, log in and apply; an admin can approve.

| Workstream | Deliverable |
|---|---|
| Auth | Registration, login, refresh with rotation, logout, password reset, email verification, lockout |
| Auth roles | Role and permission catalogue, admin assignment, seller projection consumer |
| User | Profile creation from event, profile read/update, address CRUD, default address rules |
| Seller | Application, documents metadata, review, approve/reject, suspend/reinstate/deactivate, eligibility endpoints |
| Notification (minimal) | Verification, reset, application and decision emails |
| Gateway | Auth routes, public path rules, rate limits on auth endpoints |
| Frontend | Login, register, password reset, verification, seller application and status screens |

**Exit criteria:**

- Customer registration → verification → login works end to end.
- An unapproved user cannot reach any selling endpoint (`403`/`404` proven).
- Admin approval grants `SELLER`; suspension revokes it.
- Seller isolation tests pass: seller B cannot read seller A.
- No endpoint trusts a client-supplied `customerId` or `sellerId`.

## 6. Stage 3 — Catalogue and stock

**Goal:** an approved seller can publish an approved product with stock.

| Workstream | Deliverable |
|---|---|
| Catalog | Categories, brands, products, variants, images, attributes, moderation |
| Catalog public | Browse, detail, search, filters, sort, pagination |
| Inventory | Stock records, adjustments with ledger, availability endpoint |
| Inventory reservations | Reserve, commit, release, expiry sweep, concurrency safety |
| Suspension cascade | Seller suspension deactivates products and blocks stock actions |
| Frontend | Product list and editor, inventory screens, admin moderation and catalogue screens |

**Exit criteria:**

- A seller creates a product, submits it, an admin approves it, and it appears publicly.
- SKU uniqueness and price/MRP validation hold.
- Last-unit concurrency test passes: exactly one reservation succeeds.
- Expired reservations release stock.
- A suspended seller's products disappear from public listing.

## 7. Stage 4 — Shopping

**Goal:** a customer can build a multi-seller cart and see problems before checkout.

| Workstream | Deliverable |
|---|---|
| Cart | Add, merge, update, remove, clear, validate, checkout lines |
| Wishlist | Add, remove, move to cart |
| Stale marking | Product and seller event consumers mark lines |
| Frontend | Listing wiring, product detail, cart, wishlist |

**Exit criteria:**

- A cart with two sellers validates and reports `checkoutAllowed` correctly.
- Inactive product, ineligible seller, stale price and out-of-stock lines each block as documented.
- Catalog or Inventory outage degrades the cart instead of breaking it.
- Cart ownership tests pass.

## 8. Stage 5 — Checkout and payment

**Goal:** the hardest flow works, including its failures.

| Workstream | Deliverable |
|---|---|
| Order | Checkout, snapshots, parent/seller orders, saga state, idempotency keys |
| Order lifecycle | Confirmation, partial fulfilment derivation, cancellation, returns |
| Payment | Gateway order, verification, webhook ingestion with signature and dedupe, refunds |
| Integration | Order ↔ Inventory ↔ Payment orchestration with compensation |
| Frontend | Checkout, payment, order success, order history, order detail, tracking placeholder |

**Exit criteria:**

- Multi-seller checkout creates one parent and the correct seller orders with snapshots.
- Duplicate checkout with the same key returns the same order.
- Reservation failure leaves no order and no held stock.
- Payment success confirms; payment failure cancels and releases.
- Late payment after reservation expiry re-reserves or refunds; never confirms without stock.
- Duplicate webhooks and tampered signatures are handled as documented.
- Over-refund is impossible.

## 9. Stage 6 — Commission and shipping

**Goal:** sellers are paid correctly and customers can track.

| Workstream | Deliverable |
|---|---|
| Commission | Rules, calculation with snapshot, ledger, delivery eligibility, refund reversal |
| Settlements | Batch creation, review, approval, mark paid with reference |
| Shipping | Shipment creation for both modes, carrier data, tracking events, delivery |
| Integration | Refund → commission reversal; delivery → eligibility; shipment → order status |
| Frontend | Seller orders and fulfilment, seller earnings, admin settlement, admin operations, customer tracking |

**Exit criteria:**

- Commission is posted once per seller order with the correct rule snapshot.
- A refund reverses the commission proportionally, and a full reversal nets to zero.
- A ledger entry is settled at most once.
- Both fulfilment modes work; a seller cannot operate a platform-arranged shipment.
- Delivering all seller orders completes the parent.

## 10. Stage 7 — Notifications and hardening

**Goal:** the system is complete, observable and defensible.

| Workstream | Deliverable |
|---|---|
| Notification | All event templates, retries, preferences, failure events |
| Security | Full authorisation matrix tests, token rotation, webhook signature, isolation |
| Audit | Status histories complete, admin actions recorded |
| Performance | Index review, query plans for list endpoints, reservation throughput check |
| Documentation | OpenAPI published, service docs updated, runbooks for replay and reconciliation |
| E2E | Full journey: approval → product → cart → checkout → payment → shipment → delivery → refund → settlement |

**Exit criteria:**

- Every acceptance item in §13 passes in the QA environment.
- No DLT backlog; no stuck sagas; no unconfirmed captured payments.
- Replay and reconciliation procedures are documented and rehearsed.

## 11. Cross-stage dependencies

```mermaid
flowchart LR
    S0["0 Contracts"] --> S1["1 Foundation"]
    S1 --> S2["2 Identity + Seller"]
    S2 --> S3["3 Catalogue + Stock"]
    S3 --> S4["4 Shopping"]
    S4 --> S5["5 Checkout + Payment"]
    S5 --> S6["6 Commission + Shipping"]
    S6 --> S7["7 Notifications + Hardening"]
    S2 -.-> S5
    S3 -.-> S5
    S5 -.-> S6
```

| Dependency | Why it cannot be reordered |
|---|---|
| Catalog before Cart | Cart validates against real prices and statuses |
| Inventory before Checkout | Reservation is a checkout prerequisite |
| Seller approval before Catalog activation | Only eligible sellers may publish |
| Payment before Commission | Commission is triggered by a confirmed, paid order |
| Order confirmation before Shipping | Shipments attach to confirmed seller orders |

## 12. Definition of Done

A feature is done when:

1. The business rule and owning service are documented.
2. The API contract and authorisation are reviewed.
3. The Flyway migration runs from a clean database.
4. Validation and the standard error handling are implemented.
5. Unit tests cover normal, boundary and failure cases.
6. Integration tests cover persistence and service boundaries.
7. Events use the outbox and consumers are idempotent.
8. Logs carry the correlation ID and expose no secrets.
9. OpenAPI, the service document and the README are updated.
10. Code review and QA acceptance are complete.

## 13. Acceptance checklist

- [ ] Customer can register, authenticate, manage profile and addresses.
- [ ] A user can apply to be a seller; an admin can approve, reject or suspend.
- [ ] Only approved sellers can manage sellable products.
- [ ] Admin can moderate products and manage categories.
- [ ] Seller data, products, inventory and orders are isolated per seller.
- [ ] A customer can buy from multiple sellers in one cart.
- [ ] Checkout creates one parent order and seller-specific child orders.
- [ ] Inventory cannot oversell under concurrent checkout.
- [ ] Payment is verified through the backend and webhook, never the browser alone.
- [ ] Cash on Delivery is unavailable everywhere.
- [ ] Commission and seller payable ledger are accurate and reversible on refund.
- [ ] Seller-fulfilled and platform-arranged shipping both work.
- [ ] A customer can track each seller shipment.
- [ ] Cancellation and refund state changes are auditable.
- [ ] Outbox, idempotency, retry, DLT and reconciliation scenarios are tested.
- [ ] All service APIs and database schemas are documented.
