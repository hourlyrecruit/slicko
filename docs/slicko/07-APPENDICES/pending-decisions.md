# Pending Decisions Register

**Purpose:** the single place where unresolved business and technical questions are tracked. No other document resolves an open question silently.

**Related:** [source-traceability.md](source-traceability.md) · [../00-MASTER-PROJECT-DOCUMENT.md](../00-MASTER-PROJECT-DOCUMENT.md) · [../README.md](../README.md)

## How to use this register

- Each item has an identifier `PD-nn`, a current understanding, a status, the decision required, an owner category and the documents it blocks.
- Status values: `Pending Decision` (needs confirmation), `Open – Proposed` (a recommendation exists and is used until rejected), `Not in MVP Scope` (deliberately undecided until after MVP), `Resolved` (closed; keep the row for history).
- Implementation rule: anything marked `Pending Decision` must be **configuration, not code**. Dependent features are built behind a flag or with approved test data only.
- When a decision is made, update this row to `Resolved`, record the outcome and the date, and update the documents that cite it.

---

## 1. Inventory and reservation policies

| Item | Current understanding | Status | Decision required |
|---|---|---|---|
| PD-01 Reservation TTL | Checkout reserves stock for a configurable window; the documentation uses a default of 15 minutes in examples only | `Open – Proposed` | What is the official reservation TTL, and does it vary by category or seller? Who owns the expiry-sweep cadence? |
| PD-02 Oversell policy | Inventory uses atomic conditional updates and never allows negative stock; the whole checkout fails if any line cannot be reserved | `Open – Proposed` | Confirm all-or-nothing reservation for a multi-seller checkout versus partial fulfilment of available lines. Current documentation assumes all-or-nothing |
| PD-03 Low-stock threshold | `LOW_STOCK_THRESHOLD_REACHED` fires against a per-SKU configurable threshold, default not set | `Pending Decision` | Who sets thresholds: platform default, seller override, or both? Is the alert email, in-app, or both? |

## 2. Tax, pricing and charges

| Item | Current understanding | Status | Decision required |
|---|---|---|---|
| PD-04 Tax model | Orders and items store tax-rate and tax-amount snapshots; no rate values are documented | `Pending Decision` | Confirm GST rates per category, HSN capture requirement, inclusive vs exclusive pricing, and invoice numbering. Blocks checkout total calculation and commission base |
| PD-05 Item price and MRP | Catalog stores `price_paise` and `mrp_paise` per variant with `price <= mrp` | `Open – Proposed` | Confirm whether MRP display is mandatory and whether discounts beyond MRP are ever allowed |
| PD-06 Shipping charge | Order stores a shipping-charge snapshot per seller order; computation rule undefined | `Pending Decision` | Flat, weight-based, pincode-based or seller-specific? Who pays? Is free shipping above a threshold allowed? Blocks checkout totals |
| PD-07 Serviceable pincodes | A `serviceable_pincodes` table exists; population and enforcement are undefined | `Pending Decision` | Who maintains serviceability, is it platform-wide or per seller, and must checkout reject non-serviceable addresses? |

## 3. Commission and settlement

| Item | Current understanding | Status | Decision required |
|---|---|---|---|
| PD-08 Commission rules | Rules have scope (global/category/seller), a percentage in basis points, effective dates and a rule snapshot on each seller order | `Pending Decision` | Confirm the percentage, the calculation base (item subtotal, subtotal after discount, or including tax), rounding mode, and precedence when several rules match |
| PD-09 Settlement and payouts | Admin creates a settlement batch, marks it paid after external transfer; no payout API exists in the MVP | `Pending Decision` | Confirm settlement cadence, minimum payout, hold period after delivery, approval chain, and what evidence is stored for a paid settlement. Automated payouts remain `Not in MVP Scope` |
| PD-10 Refund fee treatment | Refunds return the customer-paid amount for eligible items; gateway fee handling is undefined | `Pending Decision` | Does the seller or platform absorb Razorpay fees on refunds? Are shipping charges refundable? |

## 4. Orders, cancellation, returns

| Item | Current understanding | Status | Decision required |
|---|---|---|---|
| PD-11 Cancellation window | Cancellation is allowed before shipment at seller-order level; cut-off rule undefined | `Pending Decision` | Exact cut-off (before packing, before pickup, configurable per category?), and whether item-level partial cancellation is required in the MVP |
| PD-12 Return policy | `return_requests` and `RETURN_REQUESTED`/`RETURNED` states exist; eligibility rules undefined | `Pending Decision` | Return window per category, who pays return shipping, replacement vs refund, and whether returns require admin approval |
| PD-13 Refund timing | Refund is initiated automatically after approval and confirmed by webhook | `Pending Decision` | Target refund SLA and communication wording; whether partial refunds are allowed at item level |
| PD-14 Post-delivery commission reversal | Commission is reversed when a refund is completed after delivery | `Open – Proposed` | Confirm the adjustment timing: at refund approval, or at gateway confirmation |

## 5. Shipping and fulfilment

| Item | Current understanding | Status | Decision required |
|---|---|---|---|
| PD-15 Fulfilment method selection | `fulfilment_type` is set per seller order by platform policy; sellers cannot choose it | `Pending Decision` | Who decides seller-fulfilled vs platform-arranged per seller (approval-time setting, per order, per category)? |
| PD-16 Seller fulfilment SLA | Documented as a tracked but unenforced metric | `Pending Decision` | Required dispatch SLA, consequences of breach, and who may mark a shipment delayed |
| PD-17 Carrier integration | Platform-arranged shipments record carrier name and tracking number manually; no carrier API in the MVP | `Pending Decision` | Which carriers, and is a carrier webhook contract required within the MVP or later? |
| PD-18 Multiple shipments per seller order | Schema supports 1:N shipments per seller order | `Open – Proposed` | Confirm whether split shipment is needed in the MVP UI or only schema-ready |

## 6. Seller onboarding

| Item | Current understanding | Status | Decision required |
|---|---|---|---|
| PD-19 KYC documents | `seller_documents` stores document type, storage key and review outcome; the required set is undefined | `Pending Decision` | Which documents are mandatory (GSTIN, PAN, bank proof, address proof), and are they verified manually only? |
| PD-20 Suspension effects | Suspension blocks new product activation, checkout inclusion and new fulfilment actions; existing orders stay processable | `Open – Proposed` | Confirm whether a suspended seller must still fulfil already-confirmed orders, and for how long |
| PD-21 Reinstatement | Admin may reinstate a suspended seller with a status-history record | `Open – Proposed` | Is reinstatement allowed, and does it restore previous product states or require re-moderation? |

## 7. Accounts and security

| Item | Current understanding | Status | Decision required |
|---|---|---|---|
| PD-22 Password policy | Minimum 10 characters, mixed case, digit, symbol; hashed with BCrypt strength 12 | `Open – Proposed` | Confirm the official policy and whether breached-password checks are required |
| PD-23 Token lifetimes | Access token 15 minutes; refresh token 30 days with rotation and reuse detection | `Open – Proposed` | Confirm lifetimes, idle timeout and maximum session count per user |
| PD-24 Account lockout | Lock after 5 failed logins for 15 minutes, then exponential backoff | `Open – Proposed` | Confirm thresholds and whether admins can unlock manually |
| PD-25 MFA | Not implemented | `Not in MVP Scope` | Revisit for admin roles after MVP |
| PD-26 Email verification | Registration sends a verification token; unverified users may browse but cannot check out | `Open – Proposed` | Confirm whether checkout is blocked before verification |

## 8. Notifications

| Item | Current understanding | Status | Decision required |
|---|---|---|---|
| PD-27 Email provider | Sending is abstracted behind a `NotificationSender` port; provider not chosen | `Pending Decision` | Which transactional email provider, which sender domains, and who owns DNS/bounce handling |
| PD-28 Channel scope | Email only in the MVP; SMS and push are excluded | `Not in MVP Scope` | Confirm no SMS for OTP or delivery alerts is required at launch |
| PD-29 Preferences | `notification_preferences` allows opt-out of non-essential messages; transactional messages always send | `Open – Proposed` | Confirm which messages are legally/operationally essential and cannot be disabled |

## 9. Frontend and design

| Item | Current understanding | Status | Decision required |
|---|---|---|---|
| PD-30 UI design reference | The SLICKO UI/UX design file was not available; screens are documented functionally and marked `UI Design Pending` | `Pending Decision` | Supply the design file, or approve building screens from the functional specifications in [../05-FRONTEND/](../05-FRONTEND/customer-portal.md) |
| PD-31 Portal packaging | One Angular workspace with three applications sharing `core/` and `shared/` | `Open – Proposed` | Confirm one workspace vs three repositories, and release cadence per portal |
| PD-32 Seller portal design | No seller UI reference exists in any supplied document | `Pending Decision` | Approve the proposed seller screens or supply a design |
| PD-33 Responsive scope | Desktop-first with mobile web support for the customer portal; admin and seller portals desktop-only | `Open – Proposed` | Confirm whether the customer portal must be fully mobile-responsive at launch |

## 10. Technology and operations

| Item | Current understanding | Status | Decision required |
|---|---|---|---|
| PD-44 Java/Spring versions | Java 25, Spring Boot 4.0.9, Spring Cloud 2025.1.4 proposed | `Open – Proposed` | Validate in the foundation spike and record as ADR-007 |
| PD-35 Object storage | Provider not chosen; only storage keys are stored in databases | `Pending Decision` | Which object store for product and seller media, and what are the size/type limits? |
| PD-36 Search implementation | PostgreSQL full-text and trigram indexes for MVP scale | `Open – Proposed` | Confirm that no dedicated search engine is required at launch |
| PD-37 Redis scope | Cache and rate limiting only; never a source of truth for stock | `Open – Proposed` | Confirm the cache keys that are acceptable and the rate-limit values per route |
| PD-38 Rate limits | Gateway defaults proposed: 100 req/min anonymous, 300 req/min authenticated, 10 req/min on auth endpoints | `Open – Proposed` | Confirm production values and whether they differ per portal |
| PD-39 Observability | Structured JSON logs with correlation IDs, health endpoints, metrics endpoint per service | `Open – Proposed` | Confirm the monitoring stack. Deployment planning is out of scope, so this stays at instrumentation level |
| PD-40 Data retention | Notifications and webhook payloads retained indefinitely in the schema as written | `Pending Decision` | Confirm retention periods for notifications, webhook payloads and audit history |

---

## 11. Delivery

| Item | Current understanding | Status | Decision required |
|---|---|---|---|
| PD-41 Team size and assignment | Documentation is role-based; no headcount is assumed | `Pending Decision` | Assign named owners per service before Stage 1 |
| PD-42 Environment strategy | Local Docker Compose for all services; shared integration environment implied but unspecified | `Pending Decision` | Confirm the number of shared environments and who owns test data |
| PD-43 Acceptance data | Test sellers, products, categories and commission rules must be approved before end-to-end testing | `Pending Decision` | Approve seed data for categories, attributes, commission rules and shipping charges |

---

## 12. Decision log

| PD | Decision | Decided by | Date | Effect on documents |
|---|---|---|---|---|
| — | Register created | Documentation authoring | 08 Dec 2026 | Initial state; all rows above are open |
