# Cart & Wishlist Service

**Service:** `cart-service` · **Database:** `cart_db` · **Port (local):** 8086

**Purpose:** hold what a customer intends to buy, and what they are considering, without ever becoming the authority on price or stock.

**Related:** [catalog-service](catalog-service.md) · [inventory-service](inventory-service.md) · [order-service](order-service.md) · [customer portal](../05-FRONTEND/customer-portal.md)

## Table of contents

1. [Service overview](#1-service-overview)
2. [Functional requirements](#2-functional-requirements)
3. [Internal module structure](#3-internal-module-structure)
4. [Database design](#4-database-design)
5. [Entity relationship diagram](#5-entity-relationship-diagram)
6. [API documentation](#6-api-documentation)
7. [Kafka events](#7-kafka-events)
8. [Service communication](#8-service-communication)
9. [Security](#9-security)
10. [Business workflows and state transitions](#10-business-workflows-and-state-transitions)
11. [Testing strategy](#11-testing-strategy)

---

## 1. Service overview

### 1.1 Business purpose

Give a customer a persistent, validated basket that can contain products from several sellers, and a wishlist for items they are not ready to buy. The cart's job is to make checkout fast and predictable, not to be a source of truth.

### 1.2 Responsibilities

| Responsibility | Detail |
|---|---|
| Cart ownership | One active cart per customer |
| Cart lines | Add, change quantity, remove, clear; one line per SKU |
| Price display | Show the latest known price with its capture time |
| Validation | Detect stale prices, inactive products, ineligible sellers, unavailable stock |
| Checkout readiness | Provide a validated snapshot of lines for the checkout request |
| Wishlist | Save and remove SKUs; move an item into the cart |

### 1.3 Scope

Included: cart, cart lines, wishlist, validation, display totals.

Excluded: authoritative price (Catalog), stock reservation (Inventory), tax and shipping computation (Order at checkout), saved-for-later lists beyond the wishlist (`Not in MVP Scope`), guest carts (`Proposed`: not supported — checkout requires authentication), coupons (`Not in MVP Scope`).

### 1.4 Dependencies

| Direction | Service | Why |
|---|---|---|
| Depends on | Catalog | Current price, product status, seller, display data |
| Depends on | Inventory | Availability hint |
| Depended on by | Order | Receives requested lines in the checkout request; never reads the cart |
| Depended on by | Customer portal | Cart and wishlist screens |

## 2. Functional requirements

### F-CART-01 — View cart

| Aspect | Detail |
|---|---|
| Description | Return the customer's active cart with lines, cached prices and validation state |
| Actors | `CUSTOMER` (owner) |
| Preconditions | Authenticated |
| Main workflow | Find or lazily create the active cart → load lines → compute display totals from cached unit prices |
| Validation | None beyond authentication |
| Outcome | `200` with cart, lines, `subtotalPaise`, `itemCount`, `lastValidatedAt` |
| Failures | None expected; a missing cart returns an empty cart, never `404` |
| Business rules | Totals shown are indicative. Final amounts are computed by Order at checkout. An empty cart is a valid state |

### F-CART-02 — Add item

| Aspect | Detail |
|---|---|
| Description | Add a SKU to the cart, or increase the quantity of an existing line |
| Actors | `CUSTOMER` (owner) |
| Preconditions | SKU exists and is purchasable |
| Main workflow | Resolve variant from Catalog → reject if product inactive or seller ineligible → if the line exists, add quantities (capped) → otherwise insert with cached price, timestamp and availability hint → recompute totals |
| Validation | Quantity 1–10 per line `Proposed`; resulting line quantity ≤ 10; SKU valid; maximum 50 lines per cart `Proposed` |
| Outcome | `201` with the created or updated line and the cart totals |
| Failures | Unknown SKU → `404 SKU_NOT_FOUND`; inactive product → `422 PRODUCT_NOT_AVAILABLE`; seller ineligible → `422 SELLER_NOT_ELIGIBLE`; over limit → `422 QUANTITY_LIMIT_EXCEEDED` or `422 CART_LINE_LIMIT_REACHED` |
| Business rules | Adding an existing SKU merges quantities into one line. Stock is **not** reserved by adding to the cart. A customer can add a SKU whose availability is unknown; checkout decides |

### F-CART-03 — Update quantity

| Aspect | Detail |
|---|---|
| Description | Set the quantity of a line, or remove it by setting zero |
| Actors | `CUSTOMER` (owner) |
| Preconditions | Line exists in the caller's cart |
| Main workflow | Validate → update → recompute totals |
| Validation | Quantity 1–10; zero removes the line |
| Outcome | `200` with the updated cart |
| Failures | Line not in cart → `404 CART_ITEM_NOT_FOUND`; over limit → `422 QUANTITY_LIMIT_EXCEEDED` |
| Business rules | Updating quantity does not re-validate price; validation happens on read and at checkout |

### F-CART-04 — Remove and clear

| Aspect | Detail |
|---|---|
| Description | Remove one line, or empty the cart |
| Actors | `CUSTOMER` (owner) |
| Outcome | `204` |
| Failures | Removing an absent line → `204` (idempotent) |
| Business rules | Clearing keeps the cart row and resets totals; it does not delete the cart |

### F-CART-05 — Validate cart

| Aspect | Detail |
|---|---|
| Description | Refresh price, status and availability for every line and mark the cart's checkout readiness |
| Actors | `CUSTOMER` (owner) |
| Preconditions | Cart has lines |
| Main workflow | Bulk variant lookup from Catalog → bulk availability from Inventory → set each line's `validationStatus` and `availabilityStatus` → update cached prices with a capture timestamp → return a summary |
| Validation | Each line classified as `VALID`, `STALE_PRICE`, `PRODUCT_INACTIVE`, `SELLER_INELIGIBLE`, `OUT_OF_STOCK`, or `UNKNOWN` |
| Outcome | `200` with per-line status and `checkoutAllowed` |
| Failures | Catalog unavailable → `503` with lines marked `UNKNOWN`; Inventory unavailable → availability `UNKNOWN` but `checkoutAllowed` still true because Order re-checks |
| Business rules | `checkoutAllowed` is false when any line is `PRODUCT_INACTIVE`, `SELLER_INELIGIBLE` or `STALE_PRICE`. An `OUT_OF_STOCK` line blocks checkout for that line but the customer may remove it and continue. The cart never mutates the checkout; Order revalidates everything |

### F-CART-06 — Stale marking on product events

| Aspect | Detail |
|---|---|
| Description | When a product changes or is deactivated, mark affected cart lines so the next view shows the problem |
| Actors | System |
| Workflow | Consume `PRODUCT_UPDATED` / `PRODUCT_DEACTIVATED` / `PRODUCT_APPROVED` → update matching lines' `validationStatus` |
| Business rules | Marking is cheap and non-blocking. It never deletes lines and never calls Catalog |

### F-CART-07 — Wishlist management

| Aspect | Detail |
|---|---|
| Description | Save a SKU for later, list saved items, remove, and move an item to the cart |
| Actors | `CUSTOMER` (owner) |
| Preconditions | Authenticated |
| Workflow | Add: validate SKU exists → insert (unique per SKU) → remove: delete → move: add to cart then remove from wishlist |
| Validation | Max 100 wishlist items `Proposed`; one entry per SKU |
| Outcome | `201`/`200`/`204` |
| Failures | Duplicate add → `200` (idempotent); unknown SKU → `404`; limit → `422 WISHLIST_LIMIT_REACHED` |
| Business rules | Wishlist has no stock or price authority; it is a list of SKUs with an optional note |

### F-CART-08 — Cart ownership isolation

| Aspect | Detail |
|---|---|
| Description | A customer can only ever see and change their own cart |
| Actors | All cart endpoints |
| Business rules | The cart is resolved from `sub`. No endpoint accepts a customer ID. A cart ID from another customer returns `404` |

## 3. Internal module structure

```text
src/main/java/com/slicko/cart/
├── CartServiceApplication.java
├── config/        (SecurityConfig, KafkaConfig, ClientsConfig, OpenApiConfig)
├── controller/
│   ├── CartController.java
│   ├── CartValidationController.java
│   └── WishlistController.java
├── dto/
│   ├── request/  (AddItemRequest, UpdateQuantityRequest, WishlistItemRequest)
│   └── response/ (CartResponse, CartItemResponse, CartValidationResponse, WishlistResponse)
├── entity/       (Cart, CartItem, Wishlist, WishlistItem)
├── enums/        (CartStatus, ValidationStatus, AvailabilityStatus)
├── exception/    (GlobalExceptionHandler, ErrorCode)
├── mapper/       (CartMapper, WishlistMapper)
├── repository/   (CartRepository, CartItemRepository, WishlistRepository, WishlistItemRepository)
├── service/
│   ├── CartService.java
│   ├── CartTotalsCalculator.java
│   ├── CartValidationService.java
│   ├── WishlistService.java
│   └── CatalogClient.java, InventoryClient.java
├── messaging/
│   └── consumer/ProductChangeListener.java
└── util/         (QuantityPolicy, MoneyFormatter)
```

Cart has no outbox because it publishes no events.

## 4. Database design

Database: `cart_db`. Four domain tables plus `processed_events`.

### 4.1 `carts`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public cart ID |
| customer_auth_user_id | UUID | — | — | No | — | partial unique, no FK | Owner from the token |
| currency | CHAR(3) | — | — | No | `'INR'` | `CHECK (currency = 'INR')` | Currency |
| status | VARCHAR(12) | — | — | No | `'ACTIVE'` | `CHECK (status IN ('ACTIVE','CONVERTED','ABANDONED'))` | Cart state |
| item_count | INT | — | — | No | `0` | `CHECK (item_count >= 0)` | Number of lines |
| subtotal_paise | BIGINT | — | — | No | `0` | `CHECK (subtotal_paise >= 0)` | Cached display total |
| last_validated_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Last successful validation |
| version | BIGINT | — | — | No | `0` | Optimistic lock | Concurrency |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Index: `uq_carts_active_customer UNIQUE (customer_auth_user_id) WHERE status = 'ACTIVE'`, `ix_carts_customer (customer_auth_user_id)`.

### 4.2 `cart_items`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public line ID |
| cart_id | BIGINT | — | `carts.id` | No | — | `ON DELETE CASCADE` | Cart |
| sku | VARCHAR(64) | — | — | No | — | `UNIQUE (cart_id, sku)` | SKU, the line identity |
| product_id | UUID | — | — | No | — | — | External product reference |
| variant_id | UUID | — | — | Yes | NULL | — | External variant reference |
| seller_id | UUID | — | — | No | — | indexed | External seller reference |
| product_name_cached | VARCHAR(200) | — | — | No | — | — | Display cache |
| variant_name_cached | VARCHAR(120) | — | — | Yes | NULL | — | Display cache |
| image_key_cached | VARCHAR(512) | — | — | Yes | NULL | — | Display cache |
| unit_price_paise | BIGINT | — | — | No | — | `CHECK (unit_price_paise > 0)` | Last known price |
| mrp_paise | BIGINT | — | — | Yes | NULL | — | Last known MRP |
| currency | CHAR(3) | — | — | No | `'INR'` | — | Currency |
| price_captured_at | TIMESTAMPTZ | — | — | No | `now()` | — | Freshness of the price |
| quantity | INT | — | — | No | `1` | `CHECK (quantity BETWEEN 1 AND 10)` | Units |
| availability_status | VARCHAR(16) | — | — | No | `'UNKNOWN'` | `CHECK (availability_status IN ('IN_STOCK','LOW_STOCK','OUT_OF_STOCK','UNKNOWN'))` | Hint |
| validation_status | VARCHAR(24) | — | — | No | `'VALID'` | `CHECK (validation_status IN ('VALID','STALE_PRICE','PRODUCT_INACTIVE','SELLER_INELIGIBLE','OUT_OF_STOCK','UNKNOWN'))` | Readiness |
| added_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Indexes: `uq_cart_items_cart_sku UNIQUE (cart_id, sku)`, `ix_cart_items_seller (seller_id)`, `ix_cart_items_product (product_id)`.

### 4.3 `wishlists`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| customer_auth_user_id | UUID | — | — | No | — | `UNIQUE` | Owner |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

### 4.4 `wishlist_items`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| wishlist_id | BIGINT | — | `wishlists.id` | No | — | `ON DELETE CASCADE` | Wishlist |
| sku | VARCHAR(64) | — | — | No | — | `UNIQUE (wishlist_id, sku)` | SKU |
| product_id | UUID | — | — | No | — | — | External reference |
| variant_id | UUID | — | — | Yes | NULL | — | External reference |
| seller_id | UUID | — | — | No | — | — | External reference |
| product_name_cached | VARCHAR(200) | — | — | Yes | NULL | — | Display cache |
| image_key_cached | VARCHAR(512) | — | — | Yes | NULL | — | Display cache |
| note | VARCHAR(255) | — | — | Yes | NULL | — | Customer note |
| added_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |

### 4.5 Business validations

1. One active cart per customer, enforced by a partial unique index.
2. One line per SKU per cart; adding merges.
3. Quantity per line is 1–10.
4. Cached prices are never treated as authoritative; `price_captured_at` records staleness.
5. Wishlist rows are unique per SKU.
6. No cart row references an order; conversion is recorded only by clearing the cart and setting `CONVERTED` after a successful checkout `Proposed`.

## 5. Entity relationship diagram

```mermaid
erDiagram
    CARTS ||--o{ CART_ITEMS : "contains"
    WISHLISTS ||--o{ WISHLIST_ITEMS : "contains"

    CARTS {
        bigint id PK
        uuid public_id UK
        uuid customer_auth_user_id UK
        varchar status
        int item_count
        bigint subtotal_paise
    }
    CART_ITEMS {
        bigint id PK
        uuid public_id UK
        bigint cart_id FK
        varchar sku
        uuid seller_id
        int quantity
        varchar validation_status
    }
    WISHLISTS {
        bigint id PK
        uuid public_id UK
        uuid customer_auth_user_id UK
    }
    WISHLIST_ITEMS {
        bigint id PK
        uuid public_id UK
        bigint wishlist_id FK
        varchar sku
    }
```

## 6. API documentation

Base path `/api/v1`. Endpoint count: **11** (all customer-facing).

### 6.1 Endpoint summary

| # | Method | Endpoint | Description | Auth | Authorization |
|---|---|---|---|---|---|
| 1 | GET | `/cart` | View cart | Yes | Owner |
| 2 | POST | `/cart/items` | Add SKU | Yes | Owner |
| 3 | PUT | `/cart/items/{sku}` | Set quantity | Yes | Owner |
| 4 | DELETE | `/cart/items/{sku}` | Remove line | Yes | Owner |
| 5 | DELETE | `/cart` | Clear cart | Yes | Owner |
| 6 | POST | `/cart/validate` | Revalidate cart | Yes | Owner |
| 7 | GET | `/wishlist` | View wishlist | Yes | Owner |
| 8 | POST | `/wishlist/items` | Save SKU | Yes | Owner |
| 9 | DELETE | `/wishlist/items/{sku}` | Remove saved SKU | Yes | Owner |
| 10 | POST | `/wishlist/items/{sku}/move-to-cart` | Move to cart | Yes | Owner |
| 11 | GET | `/cart/checkout-lines` | Lines for the checkout request | Yes | Owner |

Endpoint 11 exists so the client can build a checkout request without guessing quantities; it returns the same shape Order accepts and never reserves anything.

### 6.2 View cart

`GET /api/v1/cart`

```json
{
  "data": {
    "cartId": "8c7d6e5f-4a3b-4c2d-9e1f-0a9b8c7d6e5f",
    "currency": "INR",
    "itemCount": 2,
    "subtotalPaise": 749700,
    "checkoutAllowed": false,
    "lastValidatedAt": "2026-12-08T09:45:00Z",
    "lines": [
      {
        "sku": "PRIYA-SAREE-INDIGO-01",
        "productId": "b1c2d3e4-f5a6-4b7c-8d9e-0f1a2b3c4d5e",
        "productName": "Handwoven Cotton Saree",
        "variantName": "Indigo / Free Size",
        "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
        "sellerName": "Priya Handlooms",
        "imageKey": "products/2026/12/saree-1.jpg",
        "quantity": 1,
        "unitPricePaise": 249900,
        "mrpPaise": 299900,
        "lineTotalPaise": 249900,
        "availabilityStatus": "IN_STOCK",
        "validationStatus": "VALID",
        "priceCapturedAt": "2026-12-08T09:45:00Z"
      },
      {
        "sku": "KRAFT-MUG-350",
        "productName": "Kraft Ceramic Mug 350ml",
        "sellerId": "c14a2b3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d",
        "quantity": 2,
        "unitPricePaise": 249900,
        "lineTotalPaise": 499800,
        "availabilityStatus": "OUT_OF_STOCK",
        "validationStatus": "OUT_OF_STOCK"
      }
    ]
  },
  "meta": { "correlationId": "..." }
}
```

### 6.3 Add item

`POST /api/v1/cart/items`

```json
{ "sku": "PRIYA-SAREE-INDIGO-01", "quantity": 1 }
```

`201 Created` returns the line and refreshed cart totals. Adding the same SKU again returns `200` with `quantity: 2`.

Errors: `404 SKU_NOT_FOUND`, `422 PRODUCT_NOT_AVAILABLE`, `422 SELLER_NOT_ELIGIBLE`, `422 QUANTITY_LIMIT_EXCEEDED`, `422 CART_LINE_LIMIT_REACHED`.

### 6.4 Validate

`POST /api/v1/cart/validate`

```json
{
  "data": {
    "cartId": "8c7d...",
    "checkoutAllowed": false,
    "lines": [
      { "sku": "PRIYA-SAREE-INDIGO-01", "validationStatus": "VALID", "previousPricePaise": 249900, "currentPricePaise": 249900 },
      { "sku": "KRAFT-MUG-350", "validationStatus": "OUT_OF_STOCK", "previousPricePaise": 249900, "currentPricePaise": 249900 }
    ],
    "blockingReasons": ["OUT_OF_STOCK: KRAFT-MUG-350"],
    "validatedAt": "2026-12-08T09:50:00Z"
  }
}
```

### 6.5 Checkout lines

`GET /api/v1/cart/checkout-lines`

```json
{
  "data": {
    "lines": [
      { "sku": "PRIYA-SAREE-INDIGO-01", "quantity": 1, "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55" }
    ],
    "subtotalPaise": 249900,
    "currency": "INR"
  }
}
```

The client sends these lines plus an address to `POST /api/v1/checkout`.

### 6.6 Wishlist

`POST /api/v1/wishlist/items`

```json
{ "sku": "KRAFT-MUG-350", "note": "Gift idea" }
```

`201 Created`. Duplicate → `200` with the existing item.

### 6.7 Validation rules summary

| Field | Rule |
|---|---|
| `sku` | 3–64, `^[A-Z0-9][A-Z0-9-]{2,63}$` |
| `quantity` | 1–10 |
| Lines per cart | ≤ 50 `Proposed` |
| Wishlist items | ≤ 100 `Proposed` |
| `note` | ≤ 255 characters |

## 7. Kafka events

### 7.1 Produced

None. The cart is a private, disposable view; other services have no reason to react to cart changes.

### 7.2 Consumed

Topic `slicko.catalog.product.v1`, group `cart-service`.

| Event | Effect |
|---|---|
| `PRODUCT_UPDATED` | Mark matching lines `STALE_PRICE` when price or name changed; refresh cached display fields on next read |
| `PRODUCT_DEACTIVATED` | Mark matching lines `PRODUCT_INACTIVE` |
| `PRODUCT_APPROVED` | Clear `PRODUCT_INACTIVE` on matching lines (re-validated on next read) |
| `PRODUCT_REJECTED` | Mark matching lines `PRODUCT_INACTIVE` |

Topic `slicko.seller.seller.v1`, group `cart-service`.

| Event | Effect |
|---|---|
| `SELLER_SUSPENDED`, `SELLER_DEACTIVATED` | Mark matching lines `SELLER_INELIGIBLE` |
| `SELLER_REINSTATED`, `SELLER_APPROVED` | Clear `SELLER_INELIGIBLE` |

Idempotency: the handlers are idempotent status updates; `processed_events` prevents reprocessing.

## 8. Service communication

| Direction | Counterpart | Mechanism | Purpose | Failure |
|---|---|---|---|---|
| Outbound | Catalog | `GET /internal/v1/products/variants?skus=` | Price and status | Serve cached values, mark `UNKNOWN` |
| Outbound | Inventory | `GET /internal/v1/inventory/availability?skus=` | Availability hint | Availability `UNKNOWN` |
| Inbound | Customer portal | Cart endpoints | Browsing and editing | UI error state |
| Consumed | Catalog, Seller | Events | Stale marking | Retry then DLT |

Timeouts: 2 seconds per external call, one retry. A slow Catalog must never make the cart unusable; cached data is shown with its capture timestamp.

## 9. Security

| Concern | Rule |
|---|---|
| Ownership | Cart and wishlist are resolved from `sub`; no customer ID parameter exists |
| Cross-customer access | Any cart ID belonging to another customer returns `404` |
| Price tampering | The client cannot set prices, totals or seller IDs; all are server-derived |
| Internal calls | Cart calls Catalog and Inventory with the user's forwarded token and `X-Caller-Service` |
| Personal data | Cart contents are personal; not logged in full |
| Abuse | Line and quantity limits bound cart size |

## 10. Business workflows and state transitions

### 10.1 Cart and line states

```mermaid
stateDiagram-v2
    [*] --> ACTIVE: first add
    ACTIVE --> CONVERTED: checkout succeeded
    ACTIVE --> ABANDONED: no activity for retention period (Proposed)
    CONVERTED --> [*]
    ABANDONED --> [*]
```

Line validation states: `VALID`, `STALE_PRICE`, `PRODUCT_INACTIVE`, `SELLER_INELIGIBLE`, `OUT_OF_STOCK`, `UNKNOWN`.

### 10.2 Add, merge and validate

```mermaid
flowchart TD
    A["POST /cart/items"] --> B["Catalog variant lookup"]
    B --> C{"SKU exists and active?"}
    C -- No --> D["404 / 422"]
    C -- Yes --> E{"Seller eligible?"}
    E -- No --> F["422 SELLER_NOT_ELIGIBLE"]
    E -- Yes --> G{"Line exists?"}
    G -- Yes --> H["quantity += requested, cap at 10"]
    G -- No --> I["insert line with cached price"]
    H --> J["recompute totals"]
    I --> J
    J --> K["return cart"]
```

### 10.3 Checkout hand-off

```mermaid
sequenceDiagram
    autonumber
    participant U as Customer
    participant C as Cart
    participant O as Order
    U->>C: POST /cart/validate
    C-->>U: checkoutAllowed = true + lines
    U->>O: POST /checkout with lines + addressId + Idempotency-Key
    O->>O: revalidate everything independently
    O-->>U: orderId + payment details
    U->>C: DELETE /cart (clear)
    Note over C,O: Cart is never mutated by Order and never read by Order
```

### 10.4 Failure behaviour

| Failure | Behaviour |
|---|---|
| Catalog down during add | `503`; no line is written |
| Catalog down during view | Cached lines are shown; validation state remains as last known |
| Inventory down during validate | Availability `UNKNOWN`; checkout still allowed because Order re-checks |
| Product deactivated while in cart | Line marked; checkout blocked until removed |
| Customer abandons checkout | Cart remains; stock was never reserved by the cart |

## 11. Testing strategy

| Level | Cases |
|---|---|
| Unit | Quantity policy; totals arithmetic in paise; merge logic; validation state mapping |
| Service | Add → merge → update → remove; validate with mixed states; wishlist move-to-cart |
| Controller | All 11 endpoints; `404` for another customer's cart; limits enforced |
| Repository | Partial unique active cart; unique `(cart_id, sku)`; cascade delete of lines |
| Integration | Catalog and Inventory clients with stubbed failures; timeouts degrade correctly |
| Kafka | Product deactivation marks lines once; duplicate event is a no-op |
| Security | Cart ID from another user returns `404`; client-supplied price ignored |
| Negative | 11th unit; 51st line; unknown SKU; adding an inactive product; empty cart validation |
