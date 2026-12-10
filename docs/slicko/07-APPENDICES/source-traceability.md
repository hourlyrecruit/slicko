# Source Traceability and Requirements Analysis

**Purpose:** record where every documented requirement comes from, what the sources do not cover, and how each ambiguity was resolved.

**Related:** [pending-decisions.md](pending-decisions.md) · [../00-MASTER-PROJECT-DOCUMENT.md](../00-MASTER-PROJECT-DOCUMENT.md) · [../README.md](../README.md)

## Table of contents

1. [Source inventory](#1-source-inventory)
2. [Requirement traceability](#2-requirement-traceability)
3. [Scope traceability](#3-scope-traceability)
4. [Role and permission traceability](#4-role-and-permission-traceability)
5. [Database ownership traceability](#5-database-ownership-traceability)
6. [Ambiguities and their resolutions](#6-ambiguities-and-their-resolutions)
7. [Conflicts between sources and their resolutions](#7-conflicts-between-sources-and-their-resolutions)
8. [Information absent from both sources](#8-information-absent-from-both-sources)
9. [How labels were applied](#9-how-labels-were-applied)

---

## 1. Source inventory

| ID | Document | Version / date | Availability | Authoritative for |
|---|---|---|---|---|
| SRC-A | *Slicko MVP Architecture and Team Implementation Guide* | v1.0, 08 Dec 2026 | Available, read in full (695 lines) | Business scope, architecture, service ownership, database ownership, status models, API and event conventions, workflows, phases, team allocation |
| SRC-B | *SLICKO UI/UX Design* (PDF) | Not stated | **Unavailable during authoring** | Customer screens and visual journeys |
| SRC-C | *SLICKO – An All-in-One E-Commerce Platform* (10 pages) | Not stated | Referenced by SRC-A §19 only; not supplied | Customer-facing UI and journey reference (per SRC-A) |
| SRC-D | *SLICKO Backend Architecture & System Design* | v1.1 draft, 08 Dec 2026, 56 pages | Referenced by SRC-A §19 only; not supplied | Technical baseline later adapted by SRC-A |

SRC-A states that it consolidates SRC-C and SRC-D and adapts them for the confirmed multi-vendor model, and that it **intentionally overrides** SRC-D's "single-vendor first" recommendation. SRC-A is therefore treated as the single primary source. SRC-C and SRC-D were not independently available and no requirement in this package relies on them beyond what SRC-A records.

### 1.1 Consequence of the missing design file

SRC-A §19 lists the customer-facing surfaces SRC-C covered: homepage, product listings, cart, address edit, payment, order success, order tracking, profile/account settings, admin dashboard. That list is evidence that these screens exist, **not** evidence of their layout, components, copy, field order or visual states.

Therefore, in [../05-FRONTEND/](../05-FRONTEND/customer-portal.md):

- Each screen's **existence and purpose** is documented from the SRC-A journey description.
- Each screen's **route, required states, API dependency and validation rules** are documented as engineering requirements derived from the confirmed backend behaviour.
- Each screen's **layout, visual hierarchy, component composition and copy** is marked `UI Design Pending`.
- No screen is described as "shown in the design" anywhere in this package.

The seller portal has **no** UI reference in any available source. All seller screens are `Proposed Screen – UI Design Pending`.

## 2. Requirement traceability

| # | Requirement | Source | Label | Documented in |
|---|---|---|---|---|
| R-01 | Multi-vendor B2C marketplace business model | SRC-A §1 | Confirmed | Master, system architecture |
| R-02 | Seller onboarding = application + mandatory admin approval | SRC-A §1, §6.1 | Confirmed | seller-service, integration-workflows W2 |
| R-03 | Platform collects the complete customer payment | SRC-A §1 | Confirmed | payment-service, order-service |
| R-04 | Hybrid shipping: seller-fulfilled or platform-arranged | SRC-A §1, §6.5 | Confirmed | shipping-service, integration-workflows W11 |
| R-05 | Cash on Delivery disabled | SRC-A §1, §2.2 | Confirmed | payment-service, customer-portal, master |
| R-06 | Angular frontend | SRC-A §1 | Confirmed | technology-stack, frontend docs |
| R-07 | Java / Spring Boot microservices | SRC-A §1 | Confirmed | technology-stack |
| R-08 | Spring Cloud Gateway as the single entry point | SRC-A §1, §5.1 | Confirmed | api-gateway |
| R-09 | Apache Kafka for asynchronous communication | SRC-A §1, §10 | Confirmed | kafka-events |
| R-10 | PostgreSQL with database per microservice | SRC-A §1, §8 | Confirmed | database-overview, database-ownership |
| R-11 | Razorpay payment integration | SRC-A §1 (proposed from SRC-D) | Confirmed as provider choice; account suitability `Pending Decision` (PD-15) | payment-service |
| R-12 | Docker Compose for local implementation environment | SRC-A §1 | Confirmed (local only) | technology-stack, development-phases |
| R-13 | Customer registration, authentication, profile, addresses | SRC-A §2.1 | Confirmed | auth-service, user-service |
| R-14 | Seller application, review, approval, rejection, suspension | SRC-A §2.1, §6.1, §7 | Confirmed | seller-service |
| R-15 | Seller-owned catalogue with variants, SKUs, images, moderation | SRC-A §2.1, §6.2 | Confirmed | catalog-service |
| R-16 | Inventory adjustment, reservation, release, deduction | SRC-A §2.1, §5.6 | Confirmed | inventory-service |
| R-17 | Product discovery, search, filter, sort, pagination | SRC-A §2.1, §5.5 | Confirmed | catalog-service, customer-portal |
| R-18 | Cart and wishlist | SRC-A §2.1, §5.7 | Confirmed | cart-service |
| R-19 | Single checkout across multiple sellers | SRC-A §2.1, §6.3 | Confirmed | order-service, integration-workflows W6 |
| R-20 | Parent order with one seller order per seller | SRC-A §2.1, §6.3, §8.2 | Confirmed | order-service |
| R-21 | Platform payment collection, verification, webhooks, refunds | SRC-A §2.1, §5.9 | Confirmed | payment-service |
| R-22 | Commission calculation, seller ledger, admin settlement records | SRC-A §2.1, §6.6 | Confirmed | commission-service |
| R-23 | Shipment records and tracking per seller order | SRC-A §2.1, §6.5 | Confirmed | shipping-service |
| R-24 | Email notifications | SRC-A §2.1, §5.12 | Confirmed (email only; SMS/push not approved) | notification-service |
| R-25 | Audit trail for sensitive actions | SRC-A §2.1, §11 | Confirmed | each service security section |
| R-26 | Role and permission enforcement | SRC-A §3, §11 | Confirmed | auth-service, all services |
| R-27 | Immutable order and pricing snapshots | SRC-A §8, §8.2 | Confirmed | order-service |
| R-28 | Transactional outbox for state-changing events | SRC-A §10 | Confirmed (adopted baseline) | kafka-events |
| R-29 | Saga orchestration for checkout, no distributed transactions | SRC-A §5.8, §6.3 | Confirmed (adopted baseline) | order-service, integration-workflows |
| R-30 | Idempotent consumers with deduplication | SRC-A §10 | Confirmed | kafka-events, every consumer |
| R-31 | Bounded retries and dead-letter topics | SRC-A §10 | Confirmed | kafka-events |
| R-32 | Razorpay webhook signature verification over the raw body | SRC-A §11, §5.9 | Confirmed | payment-service |
| R-33 | Internal endpoints not exposed through the public gateway | SRC-A §5.1, §11 | Confirmed | api-gateway |
| R-34 | Status models per entity | SRC-A §7 | Confirmed | service docs, order-service state machine |
| R-35 | API conventions (`/api/v1`, zero-based pagination, envelope, error body, status codes) | SRC-A §9 | Confirmed | api-contracts |
| R-36 | Development sequence stages 0–7 | SRC-A §15 | Confirmed | development-phases |
| R-37 | Definition of Done per feature | SRC-A §16 | Confirmed | development-phases, team-responsibilities |
| R-38 | Repository and service structure conventions | SRC-A §13 | Confirmed (recommended starting point) | technology-stack, service docs |
| R-39 | Team allocation and per-service deliverables | SRC-A §14 | Confirmed (role-based, no headcount assumed) | team-responsibilities |
| R-40 | Testing levels and minimum quality gate | SRC-A §12 | Confirmed | testing-strategy |
| R-41 | Open business policies must not be hardcoded | SRC-A §17 | Confirmed | pending-decisions, all services |
| R-42 | MVP acceptance checklist | SRC-A §18 | Confirmed | development-phases, testing-strategy |

## 3. Scope traceability

### 3.1 In scope (SRC-A §2.1)

Every in-scope bullet maps to a documented feature: registration/authentication/profile/addresses (auth, user), seller lifecycle (seller), catalogue and moderation (catalog), inventory (inventory), discovery/search (catalog), cart and wishlist (cart), multi-seller checkout (order), platform payment and refunds (payment), commission and settlement records (commission), hybrid fulfilment and tracking (shipping), email notifications, audit and permissions (notification, all services).

### 3.2 Out of MVP (SRC-A §2.2)

| Excluded item | Where the exclusion is recorded |
|---|---|
| Cash on Delivery | payment-service, master, customer-portal (no UI option exists) |
| Automated seller payouts and split settlement automation | commission-service, pending-decisions PD-09 |
| Advanced coupon/promotion engine | cart-service, order-service; Future Considerations in master |
| Product reviews and ratings | catalog-service; Future Considerations in master |
| AI assistant, recommendations, dedicated search infrastructure | catalog-service; Future Considerations in master |
| Native mobile applications | frontend docs |
| International currencies and cross-border tax | all services: single currency INR, `currency` column retained |
| Automated courier integration for every partner | shipping-service (carrier webhook `Pending Decision` PD-10) |
| Advanced BI warehouse, multi-region deployment | outside documentation scope |

Items excluded here are not modelled as services, tables or endpoints. Where a future need is obvious (reviews, promotions, reporting, support tickets), it is listed under **Future Considerations** in the master document, never in the MVP architecture.

## 4. Role and permission traceability

| Role | Source | Confirmed restrictions | Documented in |
|---|---|---|---|
| `SUPER_ADMIN` | SRC-A §3 | Manages admins, roles, permissions; all sensitive actions audited | auth-service, admin-portal |
| `ADMIN` | SRC-A §3 | Seller/product review, customers, orders, refunds, commission rules, operations; only explicitly granted permissions | auth-service, admin-portal |
| `SUPPORT` | SRC-A §3 | Read permitted customer/order information; no stock, payment, role or refund approval by default | auth-service, admin-portal |
| `CUSTOMER` | SRC-A §3 | Own private resources only | auth, user, cart, order, payment, shipping |
| `SELLER` | SRC-A §3 | Own catalogue, inventory, seller orders, fulfilment, own earnings; only after approval | seller, catalog, inventory, order, shipping, commission |

Registration rule (SRC-A §3): public registration creates `CUSTOMER` only; seller privileges are granted only by an authorized approval operation; admin roles are never self-assigned or publicly selectable. Enforced in auth-service and re-checked in every service.

## 5. Database ownership traceability

Ownership is identical in the request baseline and SRC-A §5. Only the level of table detail differs, and SRC-A is more detailed. The reconciliation is recorded in [database-ownership.md](../03-DATABASE-DESIGN/database-ownership.md), which lists:

- the baseline tables given in the task specification,
- the SRC-A tables that carry the same data under different names (alias table),
- the SRC-A tables that add capability the confirmed features require (with justification),

No table moved from one service database to another. Every service database is owned by exactly one service.

## 6. Ambiguities and their resolutions

| ID | Ambiguity | Sources involved | Resolution adopted | Status | Recorded in |
|---|---|---|---|---|---|
| A-01 | Table names differ between the request baseline and SRC-A §5 (`reservations`/`inventory_reservations`, `tracking_events`/`shipment_tracking`, `templates`/`notification_templates`, `transactions`/`payment_transactions`, `webhook_events`/`payment_webhook_events`, "fulfilment details"/`shipments.fulfilment_type`) | Task baseline, SRC-A §5 | SRC-A names are canonical (more specific, closer to the code teams will write); aliases documented | Proposed | database-ownership |
| A-02 | SRC-A requires tables not present in the request baseline | SRC-A §5, §8 | Documented as additions with a per-table justification; ownership unchanged | Proposed | database-ownership |
| A-03 | Commission trigger: SRC-A §6.3 runs it after confirmation, §10 lists `PAYMENT_SUCCESSFUL` | SRC-A §6.3, §10 | Calculate on seller order `CONFIRMED`, which itself derives from verified payment; idempotent per seller order | Proposed | commission-service, kafka-events |
| A-04 | Mechanism for granting the `SELLER` role after approval ("event/command") | SRC-A §5.2, §5.4 | `SELLER_APPROVED` event consumed idempotently by Auth, plus an Auth status re-check at token issue | Proposed | auth-service, seller-service |
| A-05 | Checkout idempotency has no table in either source | SRC-A §6.3, §9 | `idempotency_keys` table in `order_db`, unique per (customer, endpoint, key) | Proposed | order-service |
| A-06 | Cart line identity: SRC-A endpoints use `{sku}`, tables could key on variant | SRC-A §5.7 | One cart line per SKU, quantity merged, unique `(cart_id, sku)` | Proposed | cart-service |
| A-07 | Reservation TTL not specified | SRC-A §5.6, §6.3 | Configurable TTL (default proposed 15 minutes) held in configuration, not code | Pending Decision | inventory-service PD-01 |
| A-08 | Cancellation granularity (item, seller order, whole order) | SRC-A §6.4 | Seller-order granularity with derived parent status; item-level recorded as a possible refinement | Proposed | order-service |
| A-09 | Parent order status aggregation rules not enumerated | SRC-A §7 | Explicit derivation matrix documented | Proposed | order-service |
| A-10 | Number of shipments per seller order ("one or more if split fulfilment is later enabled") | SRC-A §8.2 | Shipments modelled 1:N from the start, which SRC-A already permits; split fulfilment behaviour not exposed in the UI | Proposed | shipping-service |
| A-11 | `AUTHORIZED` payment state exists but the platform captures immediately | SRC-A §7, §5.9 | State retained for gateway variance; normal path is create → capture-verified → `CAPTURED` | Proposed | payment-service |
| A-12 | `SUPPORT` role exists but support tickets are not approved | SRC-A §3, §5.3 | No support tables; `SUPPORT` gets read-only scoped endpoints; ticketing listed under Future Considerations | Confirmed (no tickets) | user-service, admin-portal |
| A-13 | Tax, shipping charge, commission rate, return windows, settlement cadence undefined | SRC-A §17 | Values remain configuration; snapshots exist in the order schema; dependent features marked blocked | Pending Decision | pending-decisions PD-02…PD-09 |
| A-14 | Whether the three portals are one Angular workspace or three applications | SRC-A §13.2, ADR-008 | Documented as a single workspace with three applications (shared `core/`, `shared/`), decision still open | Pending Decision | technology-stack PD-11 |
| A-15 | Exact Java/Spring versions | SRC-A ADR-007 | Version families proposed (Java 25, Spring Boot 4.0.9, Spring Cloud 2025.1.4) to be validated in the foundation spike | Pending Decision | technology-stack PD-44 |
| A-16 | Redis and object storage scope | SRC-A §1, §4 | Redis limited to cache and rate limiting; object storage for product and seller media only; provider open | Pending Decision | technology-stack PD-13, PD-14 |
| A-17 | Email provider not named | SRC-A §5.12 | Provider abstracted behind a `NotificationSender` port; provider open | Pending Decision | notification-service PD-16 |
| A-18 | Whether guest checkout is supported | Not mentioned in SRC-A | Not supported: checkout requires an authenticated customer with a saved address | Proposed | order-service |
| A-19 | Whether a seller can be reinstated after suspension | SRC-A §7 lists statuses but no reinstatement flow | Reinstatement documented as an admin operation with history | Proposed | seller-service |
| A-20 | Password policy, token lifetimes, lockout thresholds | Not specified in SRC-A | Documented as proposed defaults held in configuration | Proposed | auth-service |

## 7. Conflicts between sources and their resolutions

| ID | Conflict | Resolution | Impact |
|---|---|---|---|
| C-01 | SRC-D recommended single-vendor first; Slicko's business model is multi-vendor | SRC-A explicitly overrides SRC-D; multi-vendor is the documented architecture | Parent/seller order model, commission ledger, hybrid fulfilment are first-class, not future scope |
| C-02 | SRC-A §6.3 orders commission calculation after order confirmation; §10 attributes the trigger to `PAYMENT_SUCCESSFUL` | Resolution A-03: confirmation is the trigger, payment is the cause; both events are consumed, the ledger is keyed by seller order so double delivery is harmless | Commission service consumes `SELLER_ORDER_CONFIRMED` and treats `PAYMENT_SUCCESSFUL` as informational |
| C-03 | Request baseline enumerates five tables for `auth_db`; SRC-A lists eight | SRC-A is primary and the extra tables implement confirmed features (role→permission mapping, password reset, verification) | Eight tables documented; no ownership change |
| C-04 | Request baseline says "fulfilment details" as a shipping table; SRC-A models `fulfilment_type` on the shipment | `fulfilment_type` column on `shipments`; alias noted | No separate table created |
| C-05 | Request baseline names `reservations`; SRC-A names `inventory_reservations` | SRC-A name canonical | Consumers and APIs use the canonical name only |

## 8. Information absent from both sources

These items are genuinely undefined and are recorded as `Pending Decision` rather than invented:

1. Tax model: GST rates, HSN codes, inclusive vs exclusive pricing, invoice numbering rules.
2. Commission percentage, calculation base (item value vs order value, before/after discount, tax treatment) and per-category variance.
3. Shipping charge computation (flat, weight, pincode, seller-specific) and who pays.
4. Serviceable pincodes and regional delivery rules.
5. Seller KYC document set and verification standard.
6. Cancellation cut-off and return eligibility rules, replacement vs refund policy.
7. Refund timing, partial refund rules, and who bears gateway fees.
8. Settlement frequency, approval chain, payout evidence and reconciliation process.
9. Seller fulfilment SLA and who must post tracking updates.
10. Courier partners and any carrier API contract.
11. Reservation TTL and expiry-sweep cadence.
12. Search implementation (PostgreSQL full-text vs dedicated engine) for MVP scale.
13. Object storage provider and image transformation rules.
14. Email provider, sender domains and bounce handling.
15. Rate-limit values per route and per role.
16. Data retention periods for notifications, webhook payloads and audit logs.

Each appears in [pending-decisions.md](pending-decisions.md) with an owner-facing question and the documents it blocks.

## 9. How labels were applied

| Situation | Label used |
|---|---|
| Stated in SRC-A as a decision or requirement | `Confirmed` |
| A technology or design choice made by this documentation to fill a gap, without changing business behaviour | `Proposed` |
| A business policy, rate, threshold or duration that must be agreed by the business or finance | `Pending Decision` |
| Listed in SRC-A §2.2 or otherwise excluded | `Not in MVP Scope` |
| A screen or interaction required by scope but not evidenced by an available design | `UI Design Pending` |

Rule applied throughout: where the source is silent, the document says so and records the question; it does not assert an answer as if it were agreed.
