# Integration Workflows

**Purpose:** the end-to-end business flows that cross service boundaries, showing which service owns each step, what is synchronous and what is asynchronous, and how each flow fails safely.

**Related:** [kafka-events.md](kafka-events.md) · [api-contracts.md](api-contracts.md) · [order-service.md](../02-SERVICE-DOCUMENTATION/order-service.md) · [payment-service.md](../02-SERVICE-DOCUMENTATION/payment-service.md)

## Table of contents

1. [How to read these workflows](#1-how-to-read-these-workflows)
2. [W1 Customer registration and login](#w1-customer-registration-and-login)
3. [W2 Seller application and admin approval](#w2-seller-application-and-admin-approval)
4. [W3 Product creation and moderation](#w3-product-creation-and-moderation)
5. [W4 Product browsing and inventory availability](#w4-product-browsing-and-inventory-availability)
6. [W5 Add to cart and wishlist](#w5-add-to-cart-and-wishlist)
7. [W6 Multi-vendor checkout](#w6-multi-vendor-checkout)
8. [W7 Inventory reservation](#w7-inventory-reservation)
9. [W8 Platform payment collection](#w8-platform-payment-collection)
10. [W9 Order confirmation](#w9-order-confirmation)
11. [W10 Commission calculation](#w10-commission-calculation)
12. [W11 Hybrid shipping and fulfilment](#w11-hybrid-shipping-and-fulfilment)
13. [W12 Order tracking and delivery](#w12-order-tracking-and-delivery)
14. [W13 Cancellation and refund](#w13-cancellation-and-refund)
15. [W14 Seller settlement](#w14-seller-settlement)
16. [Cross-workflow failure matrix](#16-cross-workflow-failure-matrix)

---

## 1. How to read these workflows

| Term | Meaning |
|---|---|
| **Synchronous (S)** | A REST call whose result is needed before the flow continues |
| **Asynchronous (E)** | A Kafka event consumed later; the emitter does not wait |
| **Owner** | The single service allowed to change the state in question |
| **Compensation** | The explicit undo of a completed step when a later step fails |

Rules that hold in every workflow:

1. Only the owning service writes its state; other services react.
2. No distributed transaction exists. Consistency is achieved by ordering, idempotency and compensation.
3. Every step carries the same `correlationId` from the originating request.
4. Every state change writes an audit record.
5. Cash on Delivery never appears; every paid order is paid online before confirmation.

## W1 Customer registration and login

**Goal:** create a customer identity and give them a session, with a profile ready for checkout.

| Step | Actor | Service | Mode | Detail |
|---|---|---|---|---|
| 1 | Visitor | Auth | S | `POST /api/v1/auth/register` with email, password, names |
| 2 | Auth | `auth_db` | S | Insert `users`, grant `CUSTOMER`, create verification token, write outbox `USER_REGISTERED` in one transaction |
| 3 | Auth | Client | S | Return tokens and user summary |
| 4 | User | `user_db` | E | Consume `USER_REGISTERED`, create `customer_profiles`, emit `CUSTOMER_PROFILE_CREATED` |
| 5 | Notification | `notification_db` | E | Send verification email |
| 6 | Visitor | Auth | S | `POST /api/v1/auth/verify/email` with the token |
| 7 | Auth | `auth_db` | S | Set `email_verified`, outbox `USER_EMAIL_VERIFIED` |
| 8 | User | `user_db` | E | Mark profile verified |
| 9 | Customer | Auth | S | `POST /api/v1/auth/login` → tokens, roles, permissions |
| 10 | Auth | Seller | S | Optional eligibility check so `SELLER` appears for approved sellers |

```mermaid
sequenceDiagram
    autonumber
    participant V as Visitor
    participant A as Auth
    participant K as Kafka
    participant U as User
    participant N as Notification
    V->>A: register
    A->>A: user + CUSTOMER role + verification token + outbox
    A-->>V: 201 + tokens
    A->>K: USER_REGISTERED
    K->>U: create profile
    K->>N: verification email
    V->>A: verify email
    A->>K: USER_EMAIL_VERIFIED
    K->>U: mark verified
    V->>A: login
    A-->>V: 200 + tokens + roles
```

**Failure behaviour**

| Failure | Result |
|---|---|
| Duplicate email | `409`, no user created |
| Notification down | Registration still succeeds; email retried |
| User Service down | Registration and login still work; profile is created when the event is consumed later |
| Verification never completed | Login works; checkout eligibility depends on PD-26 |
| Seller eligibility call fails at login | Login succeeds without the seller role |

## W2 Seller application and admin approval

**Goal:** allow a customer to become an approved seller, and only then to sell.

| Step | Actor | Service | Mode | Detail |
|---|---|---|---|---|
| 1 | Customer | Seller | S | `POST /api/v1/sellers/apply` with business details and documents metadata |
| 2 | Seller | `seller_db` | S | Create/reuse `sellers` (`PENDING_APPROVAL`), `seller_applications`, `seller_documents`, status history, outbox event |
| 3 | Notification | — | E | Notify applicant and admin queue |
| 4 | Admin | Seller | S | Review documents: `PUT /admin/sellers/{id}/documents/{docId}/review` |
| 5 | Admin | Seller | S | `POST /admin/sellers/{id}/approve` or `/reject` |
| 6 | Seller | `seller_db` | S | Validate reviewer ≠ applicant, prerequisites met, transition legal; write status, history, outbox |
| 7 | Auth | `auth_db` | E | Grant `SELLER` (approval) or revoke (rejection after a prior grant) |
| 8 | Catalog / Inventory / Order / Shipping | — | E | Recognise eligibility; nothing to change on approval |
| 9 | Notification | — | E | Inform the applicant with the decision and reason |

```mermaid
flowchart TD
    A["Apply (PENDING_APPROVAL)"] --> B["Admin reviews documents"]
    B --> C{"Decision"}
    C -- Approve --> D["sellers APPROVED + history + SELLER_APPROVED"]
    C -- Reject --> E["sellers REJECTED + reason + SELLER_REJECTED"]
    D --> F["Auth grants SELLER role"]
    D --> G["Seller can create products"]
    E --> H["Applicant sees reason; may reapply"]
```

**Failure behaviour**

| Failure | Result |
|---|---|
| Admin approves twice | Second call is idempotent; one event, one role grant |
| Role grant event fails | Retried; until it lands, seller endpoints still check eligibility, so no unauthorised selling |
| Reviewer is the applicant | `403 SELF_APPROVAL_FORBIDDEN` |
| Suspension after approval | `SELLER_SUSPENDED` revokes the role, deactivates products and blocks checkout inclusion |

## W3 Product creation and moderation

**Goal:** publish a product that an admin has approved, from an approved seller.

| Step | Actor | Service | Mode | Detail |
|---|---|---|---|---|
| 1 | Seller | Catalog | S | `GET /internal/v1/sellers/{id}/eligibility` (Catalog calls Seller) |
| 2 | Seller | Catalog | S | `POST /seller/products` → `DRAFT` with variants and attributes |
| 3 | Catalog | `catalog_db` | S | Insert product, variants, attributes; recompute price bounds; outbox `PRODUCT_CREATED` |
| 4 | Cart | — | E | Mark affected lines stale if the SKU existed before |
| 5 | Seller | Catalog | S | Upload images via signed URL, then `POST /seller/products/{id}/images` |
| 6 | Seller | Catalog | S | `POST /seller/products/{id}/submit` → `PENDING_APPROVAL` |
| 7 | Admin | Catalog | S | `POST /admin/products/{id}/approve` or `/reject` |
| 8 | Catalog | `catalog_db` | S | Re-check seller eligibility; set `ACTIVE` or `REJECTED`; moderation history; outbox |
| 9 | Inventory | — | E | SKUs become known for stock creation (stock is created separately by the seller) |
| 10 | Notification | — | E | Inform the seller of the outcome |

**Failure behaviour**

| Failure | Result |
|---|---|
| Seller not eligible | Create/activate returns `422 SELLER_NOT_ELIGIBLE` |
| Duplicate SKU | `409 SKU_EXISTS`; nothing written |
| Submitted without an image | `422 PRODUCT_INCOMPLETE` |
| Seller suspended between submission and approval | Approval rejects with `SELLER_NOT_ELIGIBLE` |
| Product approved while stock is zero | Product is visible but not purchasable; checkout rejects the line |

## W4 Product browsing and inventory availability

**Goal:** show a catalogue with a helpful — never authoritative — availability signal.

| Step | Actor | Service | Mode | Detail |
|---|---|---|---|---|
| 1 | Visitor | Gateway → Catalog | S | `GET /api/v1/products?...` |
| 2 | Catalog | `catalog_db` | S | Query `ACTIVE` products; filter, sort, paginate |
| 3 | Client or edge cache | Inventory | S (optional) | `GET /internal/v1/inventory/availability?skus=` for displayed SKUs |
| 4 | Catalog/Client | — | S | Display price, seller, image and availability hint |
| 5 | Visitor | Catalog | S | `GET /api/v1/products/{id}` for detail |

Rules:

- Only `ACTIVE` products of eligible sellers are returned.
- Price comes from Catalog variants, not from a cache of the cart.
- Availability is a hint with a short TTL `Proposed`; it can be stale and is never a promise.
- If Inventory is unavailable, the page renders without the hint rather than failing.

**Failure behaviour**

| Failure | Result |
|---|---|
| Inventory unavailable | Page renders; availability hidden |
| Catalog cache stale | Product shown; checkout still rejects an inactive line |
| Product deactivated during browsing | Detail returns `404` on the next request |

## W5 Add to cart and wishlist

**Goal:** build a basket across sellers, with visible problems before checkout.

| Step | Actor | Service | Mode | Detail |
|---|---|---|---|---|
| 1 | Customer | Cart | S | `POST /api/v1/cart/items` with SKU and quantity |
| 2 | Cart | Catalog | S | Resolve variant: price, status, seller |
| 3 | Cart | `cart_db` | S | Insert or merge line, cache price with `price_captured_at`, recompute totals |
| 4 | Customer | Cart | S | `POST /api/v1/cart/validate` |
| 5 | Cart | Catalog + Inventory | S | Refresh price/status and availability |
| 6 | Cart | `cart_db` | S | Set `validationStatus` and `availabilityStatus`; return `checkoutAllowed` |
| 7 | Customer | Cart | S | `POST /wishlist/items` or `POST /wishlist/items/{sku}/move-to-cart` |

```mermaid
sequenceDiagram
    autonumber
    participant C as Customer
    participant CT as Cart
    participant CA as Catalog
    participant I as Inventory
    C->>CT: POST /cart/items
    CT->>CA: variant lookup
    CA-->>CT: price + status + seller
    CT->>CT: insert/merge line, cache price
    CT-->>C: 201 cart
    C->>CT: POST /cart/validate
    CT->>CA: refresh prices
    CT->>I: availability hints
    CT-->>C: 200 per-line status + checkoutAllowed
```

**Failure behaviour**

| Failure | Result |
|---|---|
| Catalog down on add | `503`; nothing written |
| Catalog down on validate | Cached lines shown; validation unchanged |
| Product deactivated while in cart | `PRODUCT_INACTIVE`; checkout blocked for that line |
| Seller suspended | `SELLER_INELIGIBLE`; checkout blocked |
| Out of stock | `OUT_OF_STOCK`; customer removes the line or continues without it |

## W6 Multi-vendor checkout

**Goal:** one checkout across several sellers that produces one parent order, one seller order per seller, one payment, and correctly reserved stock.

**Actors:** customer, Order (orchestrator), Catalog, Seller, User, Inventory, Payment.

```mermaid
sequenceDiagram
    autonumber
    participant C as Customer
    participant O as Order
    participant CA as Catalog
    participant SE as Seller
    participant U as User
    participant I as Inventory
    participant P as Payment
    participant K as Kafka

    C->>O: POST /checkout (lines, addressId, Idempotency-Key)
    O->>O: idempotency replay check
    O->>CA: checkout-validation(lines)
    CA-->>O: prices, tax, seller, status
    O->>SE: bulk eligibility
    SE-->>O: eligible sellers
    O->>U: address snapshot
    U-->>O: address
    O->>O: write order + seller orders + items + snapshots + saga
    O->>I: reserve all lines
    alt cannot reserve
        I-->>O: 409 INSUFFICIENT_STOCK
        O->>O: saga COMPENSATED (nothing reserved)
        O-->>C: 409 INSUFFICIENT_STOCK
    else reserved
        I-->>O: reservations + expiry
        O->>O: status PAYMENT_PENDING
        O->>P: create payment (parent total)
        P-->>O: paymentId + gateway order
        O->>O: saga AWAITING_PAYMENT + store response
        O-->>C: 201 order + payment handle
        O->>K: ORDER_CREATED
    end
```

**Step ownership**

| Step | Owner | Mode |
|---|---|---|
| Validate lines and prices | Catalog | S |
| Validate sellers | Seller | S |
| Validate and snapshot address | User → Order (snapshot) | S |
| Create parent/seller orders and snapshots | Order | S |
| Reserve stock | Inventory | S |
| Create payment | Payment | S |
| Confirm after payment | Order, driven by Payment event | E |

**Business rules enforced here**

1. The parent total equals the sum of seller-order totals.
2. Every item belongs to exactly one seller order.
3. Prices, tax, seller name, product name, SKU, image key and address are frozen.
4. A payment is created only after all reservations succeed.
5. A duplicate checkout with the same key returns the same order.

**Failure and compensation**

| Failure point | Compensation |
|---|---|
| Validation fails | Nothing written; `422` with per-line reasons |
| Reservation partially fails | Inventory rolls back its own transaction; no stock held; saga marked `COMPENSATED`; `409` |
| Payment creation fails | Order retries with the same idempotency key, then releases reservations and returns `503`; no orphan order is visible as payable |
| Customer abandons payment | Reservation expires; sweep releases; order becomes `CANCELLED` on `PAYMENT_EXPIRED` |
| Payment succeeds late | See W9 and the late-payment path |

## W7 Inventory reservation

**Goal:** hold stock atomically for a checkout and know exactly when to give it back.

| Step | Actor | Service | Mode | Detail |
|---|---|---|---|---|
| 1 | Order | Inventory | S | `POST /internal/v1/inventory/reservations` with `Idempotency-Key` and TTL |
| 2 | Inventory | `inventory_db` | S | Per line: conditional `UPDATE ... WHERE available >= qty`; any zero-row result rolls back all |
| 3 | Inventory | `inventory_db` | S | Insert reservations `RESERVED` with `reservation_key = orderId:sku` and `expires_at` |
| 4 | Inventory | `inventory_db` | S | Outbox `INVENTORY_RESERVED`; commit |
| 5 | Order | — | S | Receive reservation IDs; continue the saga |
| 6 | Inventory | — | E | Publish `INVENTORY_RESERVED` / `INVENTORY_REJECTED` as the safety-net signal |
| 7 | Order | Inventory | S | On success and verified payment: `.../commit` |
| 8 | Order | Inventory | S | On failure or cancellation: `.../release` |

```mermaid
stateDiagram-v2
    [*] --> RESERVED: conditional update succeeds
    [*] --> REJECTED: insufficient stock
    RESERVED --> COMMITTED: payment verified
    RESERVED --> RELEASED: checkout failed / cancelled
    RESERVED --> EXPIRED: TTL elapsed
```

**Failure behaviour**

| Failure | Result |
|---|---|
| Last unit contested | One reservation wins, the other gets `409`; no negative stock |
| Duplicate reserve call | Same `reservation_key` returns the existing reservation |
| Commit after expiry | `409 RESERVATION_NOT_ACTIVE`; Order re-reserves or refunds |
| Release called twice | `200` no-op |
| Order Service crashes after reserving | Reservation expires and the sweep releases; no permanent hold |

## W8 Platform payment collection

**Goal:** collect the whole customer payment once, prove it, and never trust the browser.

| Step | Actor | Service | Mode | Detail |
|---|---|---|---|---|
| 1 | Order | Payment | S | `POST /internal/v1/payments` with order total and `Idempotency-Key` |
| 2 | Payment | Order | S | `GET /internal/v1/orders/{id}/payment-context` to confirm amount and state |
| 3 | Payment | Razorpay | S | Create gateway order |
| 4 | Payment | `payment_db` | S | Insert `payments` (`CREATED`), transaction `CREATE_ORDER`, outbox `PAYMENT_INITIATED` |
| 5 | Customer | Razorpay checkout | S | Pays with a card, UPI or other instrument |
| 6 | Customer | Payment | S | `POST /api/v1/payments/{id}/verify` with the checkout signature |
| 7 | Payment | Razorpay | S | Fetch authoritative status |
| 8 | Razorpay | Payment | S | Webhook `payment.captured` with a signature over the raw body |
| 9 | Payment | `payment_db` | S | Verify signature → store webhook (unique event ID) → update payment `CAPTURED` → outbox `PAYMENT_SUCCESSFUL` |
| 10 | Order, Commission, Notification | — | E | Confirm, accrue, inform |

```mermaid
sequenceDiagram
    autonumber
    participant C as Customer
    participant O as Order
    participant P as Payment
    participant R as Razorpay
    participant K as Kafka
    O->>P: create payment
    P->>O: payment context
    P->>R: create order
    R-->>P: gateway order id
    P-->>O: payment handle
    C->>R: pay
    R->>P: webhook payment.captured (signed)
    P->>P: verify raw-body signature, persist, dedupe
    P->>K: PAYMENT_SUCCESSFUL
    K->>O: confirm orders
```

**Rules**

1. One payment per parent order; the seller split never creates several payments.
2. The amount is verified against the order before the gateway order exists.
3. A browser success callback alone never confirms anything.
4. The webhook is persisted before acknowledgement.
5. COD does not exist: there is no code path that confirms an order without a captured online payment.

**Failure behaviour**

| Failure | Result |
|---|---|
| Gateway unreachable at creation | `503`; Order releases stock and fails the checkout |
| Signature mismatch | `400`; no state change; event stored as unverified |
| Duplicate webhook | `200`; no second effect |
| Webhook delayed | Order stays `PAYMENT_PENDING`; reconciliation flags payments stuck beyond the reservation window |
| Payment captured twice at the gateway | Only one local payment exists; extra capture is surfaced for a refund by reconciliation |

## W9 Order confirmation

**Goal:** move an order to `CONFIRMED` exactly once, after verified payment and valid stock.

| Step | Actor | Service | Mode | Detail |
|---|---|---|---|---|
| 1 | Payment | Kafka | E | `PAYMENT_SUCCESSFUL` with payment and order IDs |
| 2 | Order | `order_db` | E | Deduplicate by `eventId`; verify amount equals order total |
| 3 | Order | Inventory | S | Commit each reservation |
| 4 | Order | `order_db` | S | Set parent `CONFIRMED`, every seller order `CONFIRMED`, write histories, outbox `ORDER_CONFIRMED` and `SELLER_ORDER_CONFIRMED` per seller |
| 5 | Shipping, Commission, Notification | — | E | Start fulfilment, accrue commission, email the customer and sellers |

```mermaid
flowchart TD
    A["PAYMENT_SUCCESSFUL"] --> B{"already processed?"}
    B -- Yes --> Z["skip"]
    B -- No --> C{"amount matches order total?"}
    C -- No --> D["no confirm + reconciliation + refund"]
    C -- Yes --> E{"reservation active?"}
    E -- Yes --> F["commit stock, CONFIRMED, publish events"]
    E -- No --> G["late payment path: re-reserve or refund"]
```

**Late or ambiguous payment**

| Situation | Handling |
|---|---|
| Reservation expired before capture | Commit refused; Order attempts a fresh reservation; on success confirms, on failure refunds automatically |
| Payment captured for a cancelled order | Refund initiated immediately with reason `LATE_PAYMENT` |
| Duplicate confirmation event | No-op via dedupe and transition guard |
| Order Service down during the event | Event retried from Kafka; the order catches up |

**Rule:** an order is never confirmed without valid stock. If stock cannot be secured, money goes back.

## W10 Commission calculation

**Goal:** record what the platform earned and what the seller is owed, per seller order.

| Step | Actor | Service | Mode | Detail |
|---|---|---|---|---|
| 1 | Order | Kafka | E | `SELLER_ORDER_CONFIRMED` with amounts and items |
| 2 | Commission | `commission_db` | E | Deduplicate; resolve rule by precedence (seller → category → global, latest effective) |
| 3 | Commission | — | E | Compute base and commission; apply floor and cap |
| 4 | Commission | `commission_db` | S | Insert `seller_commissions` (unique `seller_order_id`) with `rule_snapshot`; insert `SALE` and `COMMISSION` ledger entries |
| 5 | Commission | Kafka | E | `COMMISSION_CALCULATED` |
| 6 | Notification | — | E | Inform the seller |
| 7 | Commission | Kafka | E | On `ORDER_DELIVERED`: mark earnings eligible |

```mermaid
sequenceDiagram
    autonumber
    participant O as Order
    participant K as Kafka
    participant CM as Commission
    participant D as commission_db
    O->>K: SELLER_ORDER_CONFIRMED
    K->>CM: deliver
    CM->>D: processed_events + rule lookup
    CM->>CM: base, rate, floor, cap
    CM->>D: seller_commissions + SALE + COMMISSION entries
    CM->>K: COMMISSION_CALCULATED
```

**Note on trigger:** the architecture guide lists `PAYMENT_SUCCESSFUL` as a commission trigger and also places calculation after order confirmation. The resolved design (A-03) calculates on `SELLER_ORDER_CONFIRMED`, which is itself caused by verified payment; the uniqueness of `seller_order_id` makes any duplicate delivery harmless.

**Failure behaviour**

| Failure | Result |
|---|---|
| No applicable rule | No posting; alert; an admin creates a rule and a repair recalculates |
| Duplicate confirmation | Unique constraint prevents a double accrual |
| Refund later | Reversal entry posted (see W13) |
| Event arrives before the seller order is queryable | Payload carries all amounts, so no lookup is required; repair endpoint exists if it is |

## W11 Hybrid shipping and fulfilment

**Goal:** let each seller order ship by the method the platform chose, with the customer seeing progress per seller.

| Step | Actor | Service | Mode | Detail |
|---|---|---|---|---|
| 1 | Order | Kafka | E | `SELLER_ORDER_CONFIRMED` carries `fulfilmentType` |
| 2a | Seller | Shipping | S | For `SELLER_FULFILLED`: `POST /shipments` (Shipping verifies the mode and the order) |
| 2b | Operations | Shipping | S | For `PLATFORM_ARRANGED`: `POST /admin/shipments` |
| 3 | Seller/Operations | Shipping | S | Set carrier and tracking; `POST /shipments/{id}/dispatch` |
| 4 | Shipping | Kafka | E | `SHIPMENT_CREATED`, then `ORDER_SHIPPED` |
| 5 | Order | Kafka | E | Seller order `SHIPPED`; parent may become `PARTIALLY_FULFILLED` |
| 6 | Notification | — | E | Email the customer tracking details |

```mermaid
flowchart LR
    A["Seller order confirmed"] --> B{"fulfilmentType"}
    B -- SELLER_FULFILLED --> C["Seller creates shipment + tracking"]
    B -- PLATFORM_ARRANGED --> D["Operations creates shipment + carrier"]
    C --> E["Dispatch -> ORDER_SHIPPED"]
    D --> E
    E --> F["Order: SHIPPED / PARTIALLY_FULFILLED"]
```

**Rules**

1. Fulfilment type is copied from the order; a seller cannot choose it and cannot ship a platform-arranged order.
2. One open shipment per seller order in the MVP; the schema permits 1:N if split shipment is approved (PD-18).
3. Seller order status from `SHIPPED` onward is owned by Shipping events, not by the seller's status endpoint.
4. The parent status is derived, never set directly.

**Failure behaviour**

| Failure | Result |
|---|---|
| Seller tries to ship a platform-arranged order | `403 FULFILMENT_MODE_NOT_PERMITTED` |
| Dispatch without tracking | `422 TRACKING_REQUIRED` |
| Order cancelled before dispatch | Shipment cancelled; stock released and refund initiated |
| Seller suspended with an undispatched shipment | New actions blocked; existing confirmed orders may still ship (PD-20) |

## W12 Order tracking and delivery

**Goal:** give the customer a per-shipment timeline and let delivery unlock settlement eligibility.

| Step | Actor | Service | Mode | Detail |
|---|---|---|---|---|
| 1 | Seller/Operations | Shipping | S | Add tracking events (`IN_TRANSIT`, `OUT_FOR_DELIVERY`, …) |
| 2 | Shipping | `shipping_db` | S | Insert event with dedupe key; advance status if implied; history |
| 3 | Shipping | Kafka | E | `ORDER_SHIPPED`, then `ORDER_DELIVERED` or `SHIPMENT_DELIVERY_FAILED` |
| 4 | Order | `order_db` | E | Update seller order; derive parent `PARTIALLY_FULFILLED`/`COMPLETED` |
| 5 | Commission | `commission_db` | E | Mark earnings eligible on delivery |
| 6 | Customer | Shipping | S | `GET /api/v1/orders/{orderId}/tracking` shows all shipments |
| 7 | Notification | — | E | Delivery email |

```mermaid
sequenceDiagram
    autonumber
    participant S as Seller/Admin
    participant SH as Shipping
    participant K as Kafka
    participant O as Order
    participant CM as Commission
    S->>SH: tracking event / deliver
    SH->>SH: dedupe + status advance + history
    SH->>K: ORDER_DELIVERED
    K->>O: seller order DELIVERED, derive parent
    K->>CM: earnings ELIGIBLE
```

**Failure behaviour**

| Failure | Result |
|---|---|
| Duplicate carrier scan | Dedupe key rejects; one event stored |
| Delivery before dispatch | `409 INVALID_STATE_TRANSITION`; data corrected manually |
| Failed delivery | `FAILED_DELIVERY`; customer notified; re-attempt policy is PD-16 |
| No delivery event ever | Order stays `SHIPPED`; SLA report highlights it; commission stays `PENDING` |

## W13 Cancellation and refund

**Goal:** cancel what can still be cancelled, return money correctly, and reverse commission.

| Step | Actor | Service | Mode | Detail |
|---|---|---|---|---|
| 1 | Customer/Admin | Order | S | `POST /orders/{id}/cancel` or `/admin/orders/{id}/cancel` with scope and reason |
| 2 | Order | `order_db` | S | Validate eligibility (not packed/shipped), create `cancellation_requests`, decide, set seller order `CANCELLED`, history |
| 3 | Order | Inventory | S | Release reservation if not committed; otherwise apply the stock-return rule |
| 4 | Order | `order_db` | S | Compute refund from snapshots; outbox `ORDER_CANCELLED` and `ORDER_REFUND_PENDING` |
| 5 | Payment | `payment_db` | S/E | Create refund with idempotency key; call Razorpay |
| 6 | Payment | Kafka | E | `REFUND_COMPLETED` or `REFUND_FAILED` |
| 7 | Order | `order_db` | E | Seller order `REFUNDED`; parent `REFUND_PENDING` → `REFUNDED` or `COMPLETED` for a partial |
| 8 | Commission | `commission_db` | E | Post `CANCELLATION_REVERSAL` or `REFUND_REVERSAL` |
| 9 | Notification | — | E | Inform customer and seller |

```mermaid
sequenceDiagram
    autonumber
    participant C as Customer
    participant O as Order
    participant I as Inventory
    participant P as Payment
    participant K as Kafka
    participant CM as Commission
    C->>O: cancel seller order
    O->>O: eligibility + cancellation_request + status CANCELLED
    O->>I: release or return stock
    O->>K: ORDER_CANCELLED + ORDER_REFUND_PENDING
    K->>P: refund request (idempotent)
    P->>P: gateway refund
    P->>K: REFUND_COMPLETED
    K->>O: seller order REFUNDED
    K->>CM: reversal
```

**Refund calculation rules**

1. The refund is based on the frozen snapshots of the cancelled seller order: item totals plus that seller's shipping and tax, minus any non-refundable component defined by policy (PD-10, PD-13).
2. Partial cancellation refunds only the cancelled seller order or items.
3. The platform never refunds more than was captured, and never twice for the same cancellation.
4. Commission is reversed proportionally to the refunded amount.

**Failure behaviour**

| Failure | Result |
|---|---|
| Order already shipped | `409 CANCELLATION_NOT_ALLOWED`; return flow instead |
| Refund gateway failure | Refund `FAILED`; retried with the same idempotency key; customer sees `REFUND_PENDING` |
| Refund webhook lost | Reconciliation checks gateway status before re-initiating |
| Duplicate cancellation click | Idempotent; one request, one refund |
| Refund after settlement paid | Adjustment creates a negative balance for the next settlement (PD-14) |

**Return flow (post-delivery)**

| Step | Detail |
|---|---|
| 1 | Customer raises `POST /orders/{id}/returns` for a delivered item |
| 2 | Admin approves or rejects (`/admin/return-requests/{id}/decide`) |
| 3 | Approved: `PICKUP_SCHEDULED` → `RECEIVED` |
| 4 | Refund initiated for the approved quantity; commission reversed |
| 5 | Seller order `RETURNED` → `REFUNDED` |

## W14 Seller settlement

**Goal:** pay sellers what the ledger says they are owed, with a reviewable batch and evidence of payment.

| Step | Actor | Service | Mode | Detail |
|---|---|---|---|---|
| 1 | Commission | `commission_db` | E | Earnings become `ELIGIBLE` on delivery |
| 2 | Admin | Commission | S | `POST /admin/settlements` for a seller and period |
| 3 | Commission | `commission_db` | S | Select eligible unsettled entries; create `settlements` (`DRAFT`) + `settlement_items`; outbox `SETTLEMENT_CREATED` |
| 4 | Admin | Commission | S | `POST /settlements/{id}/submit` → `PENDING_REVIEW` |
| 5 | Different admin | Commission | S | `POST /settlements/{id}/approve` → `APPROVED` |
| 6 | Finance (outside the system) | — | Manual | Bank transfer happens externally |
| 7 | Admin | Commission | S | `POST /settlements/{id}/mark-paid` with `paymentReference` and `paidAt` |
| 8 | Commission | `commission_db` | S | Settlement `PAID`; ledger entries `SETTLED`; outbox `SETTLEMENT_PAID` |
| 9 | Notification | — | E | Inform the seller |

```mermaid
flowchart TD
    A["Eligible ledger entries"] --> B["Create batch (DRAFT)"]
    B --> C["Submit (PENDING_REVIEW)"]
    C --> D["Approve (APPROVED)"]
    D --> E["Manual bank transfer"]
    E --> F["Mark paid with reference (PAID)"]
    F --> G["Entries SETTLED"]
```

**Rules**

1. No automated payout exists in the MVP; marking paid records a transfer that happened elsewhere.
2. A ledger entry is settled at most once.
3. `PAID` requires a payment reference.
4. A cancelled settlement releases its entries.
5. Settlement is not affected by later refunds except through adjustments that reduce the next batch.

**Failure behaviour**

| Failure | Result |
|---|---|
| Nothing eligible | `422 NOTHING_TO_SETTLE` |
| Two batches race for the same entry | Unique settlement item constraint rejects one |
| Transfer failed | Mark `FAILED`; retry later; entries stay unsettled |
| Seller suspended mid-cycle | Existing approved settlement remains payable unless finance cancels it (PD-09) |

## 16. Cross-workflow failure matrix

| Failure | Detected by | Immediate effect | Recovery | Data guarantee |
|---|---|---|---|---|
| Catalog down during checkout | Order call timeout | `503`, nothing written | Client retries | No order without validated prices |
| Seller eligibility call fails | Order call error | `503`, nothing written | Retry | No order from an ineligible seller |
| Reservation fails | Inventory `409` | Checkout fails | Customer retries after restock | No oversell |
| Payment creation fails | Payment error | Stock released | Retry checkout | No charge without stock |
| Payment succeeds, order service down | Kafka retry | Order stays pending | Event redelivered | Money never lost, confirmation eventual |
| Payment after reservation expiry | Commit `409` | Re-reserve or refund | Automatic | No confirmation without stock |
| Duplicate checkout | Idempotency key | Same response | None needed | One order |
| Duplicate webhook | Unique event ID | Ignored | None needed | One capture |
| Duplicate shipment event | Dedupe key | Ignored | None needed | One tracking row |
| Refund fails | Gateway error | `REFUND_PENDING` | Bounded retries | No double refund |
| Refund after settlement | Ledger adjustment | Negative next balance | Next cycle | Ledger stays balanced |
| Notification outage | Provider error | Business flow continues | Retry; DLT | No lost business state |
| Consumer poison message | Retry exhaustion | DLT | Fix and replay | No partial write |
| Service crash mid-saga | `saga_state` | Saga incomplete | Recovery scan resumes or compensates | No orphan stock or order |

**Invariants that survive every failure**

1. Stock is never negative and never oversold.
2. An order is never confirmed without a verified payment and a valid reservation.
3. A payment is never recorded twice for one order.
4. A refund never exceeds the captured amount and never happens twice for one cause.
5. Commission is posted at most once per seller order and reversed at most to zero net.
6. A ledger entry is settled at most once.
7. Every state transition is recorded with time, actor and cause.

