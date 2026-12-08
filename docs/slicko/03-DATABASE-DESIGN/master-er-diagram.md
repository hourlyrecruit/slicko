# Master ER Diagram

**Purpose:** a consolidated, readable view of all service-owned tables and the logical relationships between them.

**Critical rule:** every line inside a diagram is a real foreign key within one service database. Lines **between** domains are logical references only — they are drawn as relationships for readability but are **not** foreign keys and must never be implemented as such.

**Related:** [database-ownership.md](database-ownership.md) · [database-overview.md](database-overview.md) · service documents in [../02-SERVICE-DOCUMENTATION/](../02-SERVICE-DOCUMENTATION/order-service.md)

## Table of contents

1. [How to read these diagrams](#1-how-to-read-these-diagrams)
2. [Identity domain: auth and user](#2-identity-domain-auth-and-user)
3. [Seller domain](#3-seller-domain)
4. [Supply domain: catalog and inventory](#4-supply-domain-catalog-and-inventory)
5. [Demand domain: cart, order](#5-demand-domain-cart-order)
6. [Money domain: payment, commission](#6-money-domain-payment-commission)
7. [Fulfilment domain: shipping, notification](#7-fulfilment-domain-shipping-notification)
8. [Logical cross-service reference map](#8-logical-cross-service-reference-map)
9. [Relationship summary](#9-relationship-summary)

---

## 1. How to read these diagrams

| Notation | Meaning |
|---|---|
| `A ||--o{ B` | One A relates to zero or more B rows, inside the same database |
| `A ||--|| B` | One-to-one within the same database |
| `A }o--o{ B` | Many-to-many through a join table in the same database |
| `..` dotted relationship | Logical reference across service boundaries — **no database constraint** |
| Attributes shown | Primary keys, foreign keys and the identifying/unique columns only; full column lists are in the service documents |

Each diagram is deliberately limited to one or two databases so it stays readable.

## 2. Identity domain: auth and user

`auth_db` and `user_db` are separate databases. The only link is `customer_profiles.auth_user_id → users.public_id`, a logical reference.

```mermaid
erDiagram
    USERS ||--o{ USER_ROLES : "is granted"
    ROLES ||--o{ USER_ROLES : "granted to"
    ROLES ||--o{ ROLE_PERMISSIONS : "maps"
    PERMISSIONS ||--o{ ROLE_PERMISSIONS : "mapped in"
    USERS ||--o{ REFRESH_TOKENS : "owns sessions"
    USERS ||--o{ PASSWORD_RESET_TOKENS : "requests"
    USERS ||--o{ VERIFICATION_TOKENS : "verifies"
    USERS ||..|| CUSTOMER_PROFILES : "logical 1:1"
    CUSTOMER_PROFILES ||--o{ CUSTOMER_ADDRESSES : "has"

    USERS {
        bigint id PK
        uuid public_id UK
        varchar email UK
        varchar password_hash
        varchar status
        boolean email_verified
    }
    ROLES {
        bigint id PK
        varchar code UK
        boolean is_system
    }
    PERMISSIONS {
        bigint id PK
        varchar code UK
    }
    USER_ROLES {
        bigint id PK
        bigint user_id FK
        bigint role_id FK
        timestamptz revoked_at
    }
    ROLE_PERMISSIONS {
        bigint role_id PK
        bigint permission_id PK
    }
    REFRESH_TOKENS {
        bigint id PK
        bigint user_id FK
        char token_hash UK
        uuid family_id
        timestamptz expires_at
        timestamptz revoked_at
    }
    PASSWORD_RESET_TOKENS {
        bigint id PK
        bigint user_id FK
        char token_hash UK
        timestamptz expires_at
        timestamptz used_at
    }
    VERIFICATION_TOKENS {
        bigint id PK
        bigint user_id FK
        char token_hash UK
        varchar purpose
        timestamptz expires_at
    }
    CUSTOMER_PROFILES {
        bigint id PK
        uuid public_id UK
        uuid auth_user_id UK
        varchar email
        varchar status
    }
    CUSTOMER_ADDRESSES {
        bigint id PK
        uuid public_id UK
        bigint customer_id FK
        varchar postal_code
        boolean is_default
    }
```

Cardinality notes:

- A user has many role grants; a role is granted to many users. Revocation sets `revoked_at` rather than deleting, so history survives.
- A role has many permissions; permissions are not granted to users directly.
- Refresh tokens form a rotation family (`family_id`); reuse of a rotated token revokes the whole family.
- A customer profile is one-to-one with an auth user and is created by event, not by a database constraint.

## 3. Seller domain

```mermaid
erDiagram
    SELLERS ||--o{ SELLER_APPLICATIONS : "submits"
    SELLERS ||--o{ SELLER_DOCUMENTS : "provides"
    SELLER_APPLICATIONS ||--o{ SELLER_DOCUMENTS : "attaches"
    SELLERS ||--o{ SELLER_STATUS_HISTORY : "records"

    SELLERS {
        bigint id PK
        uuid public_id UK
        uuid auth_user_id UK
        varchar business_name
        varchar status
        varchar fulfilment_type
        timestamptz approved_at
    }
    SELLER_APPLICATIONS {
        bigint id PK
        uuid public_id UK
        bigint seller_id FK
        uuid applicant_auth_user_id
        varchar status
        timestamptz submitted_at
        timestamptz reviewed_at
        varchar rejection_reason_code
    }
    SELLER_DOCUMENTS {
        bigint id PK
        uuid public_id UK
        bigint seller_id FK
        bigint application_id FK
        varchar document_type
        varchar storage_key
        varchar status
    }
    SELLER_STATUS_HISTORY {
        bigint id PK
        bigint seller_id FK
        varchar from_status
        varchar to_status
        uuid actor_auth_user_id
        timestamptz occurred_at
    }
```

Cardinality notes:

- One seller row exists per applicant, created at application time with status `PENDING_APPROVAL`. Applications and status history are append-only records against that seller.
- A rejected applicant may submit a new application; the seller row persists with the latest status.
- Documents attach to a seller and, when uploaded as part of an application, to that application.

## 4. Supply domain: catalog and inventory

`catalog_db` and `inventory_db` are separate. Links are logical.

```mermaid
erDiagram
    CATEGORIES ||--o{ CATEGORIES : "parent of"
    CATEGORIES ||--o{ PRODUCTS : "classifies"
    BRANDS ||--o{ PRODUCTS : "brands"
    PRODUCTS ||--o{ PRODUCT_VARIANTS : "has"
    PRODUCTS ||--o{ PRODUCT_IMAGES : "shows"
    PRODUCT_VARIANTS ||--o{ PRODUCT_IMAGES : "variant images"
    PRODUCTS ||--o{ PRODUCT_ATTRIBUTES : "defines"
    PRODUCT_ATTRIBUTES ||--o{ PRODUCT_ATTRIBUTE_VALUES : "valued by"
    PRODUCTS ||--o{ PRODUCT_MODERATION_HISTORY : "audited by"
    PRODUCT_VARIANTS ||..|| INVENTORY : "logical per SKU"
    INVENTORY ||--o{ STOCK_MOVEMENTS : "ledger"
    INVENTORY ||--o{ INVENTORY_RESERVATIONS : "reserved by"

    CATEGORIES {
        bigint id PK
        uuid public_id UK
        bigint parent_id FK
        varchar slug UK
        varchar path
    }
    BRANDS {
        bigint id PK
        uuid public_id UK
        varchar slug UK
    }
    PRODUCTS {
        bigint id PK
        uuid public_id UK
        uuid seller_id
        bigint category_id FK
        bigint brand_id FK
        varchar status
        bigint min_price_paise
    }
    PRODUCT_VARIANTS {
        bigint id PK
        uuid public_id UK
        bigint product_id FK
        varchar sku UK
        bigint price_paise
        bigint mrp_paise
    }
    PRODUCT_IMAGES {
        bigint id PK
        uuid public_id UK
        bigint product_id FK
        bigint variant_id FK
        varchar storage_key
        boolean is_primary
    }
    PRODUCT_ATTRIBUTES {
        bigint id PK
        bigint product_id FK
        varchar code
        varchar data_type
    }
    PRODUCT_ATTRIBUTE_VALUES {
        bigint id PK
        bigint product_id FK
        bigint attribute_id FK
        bigint variant_id FK
    }
    PRODUCT_MODERATION_HISTORY {
        bigint id PK
        bigint product_id FK
        varchar from_status
        varchar to_status
        uuid actor_auth_user_id
    }
    INVENTORY {
        bigint id PK
        uuid public_id UK
        uuid seller_id
        varchar sku UK
        int on_hand_quantity
        int reserved_quantity
        int available_quantity
    }
    INVENTORY_RESERVATIONS {
        bigint id PK
        uuid public_id UK
        varchar reservation_key UK
        uuid order_id
        varchar sku
        int quantity
        varchar status
        timestamptz expires_at
    }
    STOCK_MOVEMENTS {
        bigint id PK
        bigint inventory_id FK
        varchar movement_type
        int quantity_delta
        int on_hand_after
    }
```

Cardinality notes:

- A category has a self-referencing parent; depth is limited to three levels `Proposed`.
- A product belongs to one category and optionally one brand; it has one or more variants.
- `inventory` is keyed by `(seller_id, sku)`; the logical link to `product_variants.sku` is not a foreign key because they live in different databases.
- A reservation targets one SKU row but is keyed by `reservation_key` for idempotency.

## 5. Demand domain: cart, order

```mermaid
erDiagram
    CARTS ||--o{ CART_ITEMS : "contains"
    WISHLISTS ||--o{ WISHLIST_ITEMS : "contains"
    ORDERS ||--o{ SELLER_ORDERS : "splits into"
    ORDERS ||--o{ ORDER_ITEMS : "contains"
    SELLER_ORDERS ||--o{ ORDER_ITEMS : "owns"
    ORDERS ||--o{ ORDER_STATUS_HISTORY : "records"
    SELLER_ORDERS ||--o{ SELLER_ORDER_STATUS_HISTORY : "records"
    ORDERS ||--o{ CANCELLATION_REQUESTS : "may receive"
    SELLER_ORDERS ||--o{ CANCELLATION_REQUESTS : "targets"
    ORDERS ||--o{ RETURN_REQUESTS : "may receive"
    ORDER_ITEMS ||--o{ RETURN_REQUESTS : "targets"
    ORDERS ||--o{ IDEMPOTENCY_KEYS : "guarded by"
    ORDERS ||..o{ SAGA_STATE : "orchestrated by"

    CARTS {
        bigint id PK
        uuid public_id UK
        uuid customer_auth_user_id
        varchar status
        bigint subtotal_paise
        int item_count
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
    ORDERS {
        bigint id PK
        uuid public_id UK
        varchar order_number UK
        uuid customer_auth_user_id
        varchar status
        bigint grand_total_paise
        uuid payment_id
    }
    SELLER_ORDERS {
        bigint id PK
        uuid public_id UK
        bigint order_id FK
        varchar seller_order_number UK
        uuid seller_id
        varchar fulfilment_type
        varchar status
        bigint total_paise
    }
    ORDER_ITEMS {
        bigint id PK
        uuid public_id UK
        bigint order_id FK
        bigint seller_order_id FK
        varchar sku
        varchar product_name_snapshot
        bigint unit_price_paise
        int quantity
        bigint line_total_paise
    }
    ORDER_STATUS_HISTORY {
        bigint id PK
        bigint order_id FK
        varchar from_status
        varchar to_status
        timestamptz occurred_at
    }
    SELLER_ORDER_STATUS_HISTORY {
        bigint id PK
        bigint seller_order_id FK
        varchar from_status
        varchar to_status
    }
    CANCELLATION_REQUESTS {
        bigint id PK
        uuid public_id UK
        bigint order_id FK
        bigint seller_order_id FK
        varchar status
        bigint refund_amount_paise
    }
    RETURN_REQUESTS {
        bigint id PK
        uuid public_id UK
        bigint order_id FK
        bigint seller_order_id FK
        bigint order_item_id FK
        varchar status
    }
    SAGA_STATE {
        bigint id PK
        uuid saga_id UK
        uuid order_id
        varchar current_step
        varchar status
    }
    IDEMPOTENCY_KEYS {
        bigint id PK
        uuid customer_auth_user_id
        varchar endpoint
        varchar idempotency_key
        varchar request_hash
    }
```

Cardinality notes:

- A cart has many cart items; one line per SKU.
- An order has one or more seller orders and, through them, many order items. Every order item belongs to exactly one seller order.
- Every status change writes a history row; the current status is also on the entity for fast reads.
- Cancellation can target a seller order; returns target an order item.
- Saga state is keyed by `saga_id` and may reference an order once one exists; a checkout that fails before order creation still has a saga row recording the failure.

## 6. Money domain: payment, commission

```mermaid
erDiagram
    PAYMENTS ||--o{ PAYMENT_TRANSACTIONS : "records"
    PAYMENTS ||--o{ REFUNDS : "refunded by"
    PAYMENTS ||--o{ PAYMENT_WEBHOOK_EVENTS : "observed in"
    COMMISSION_RULES ||--o{ SELLER_COMMISSIONS : "applied as"
    SELLER_ORDERS ||..|| SELLER_COMMISSIONS : "logical 1:1"
    SELLER_COMMISSIONS ||--o{ SELLER_EARNINGS : "posts"
    SELLER_EARNINGS ||--o{ SETTLEMENT_ITEMS : "settled in"
    SETTLEMENTS ||--o{ SETTLEMENT_ITEMS : "contains"
    SELLER_COMMISSIONS ||--o{ COMMISSION_ADJUSTMENTS : "adjusted by"
    REFUNDS ||..o{ COMMISSION_ADJUSTMENTS : "logical cause"

    PAYMENTS {
        bigint id PK
        uuid public_id UK
        uuid order_id
        varchar gateway_order_id UK
        bigint amount_paise
        varchar status
        varchar idempotency_key UK
    }
    PAYMENT_TRANSACTIONS {
        bigint id PK
        uuid public_id UK
        bigint payment_id FK
        varchar transaction_type
        varchar status
    }
    REFUNDS {
        bigint id PK
        uuid public_id UK
        bigint payment_id FK
        uuid order_id
        bigint amount_paise
        varchar status
        varchar idempotency_key UK
    }
    PAYMENT_WEBHOOK_EVENTS {
        bigint id PK
        varchar gateway_event_id UK
        varchar event_type
        boolean signature_verified
        varchar processing_status
    }
    COMMISSION_RULES {
        bigint id PK
        uuid public_id UK
        varchar scope
        int rate_bps
        timestamptz effective_from
    }
    SELLER_COMMISSIONS {
        bigint id PK
        uuid public_id UK
        uuid seller_order_id UK
        uuid seller_id
        bigint gross_amount_paise
        bigint commission_amount_paise
        varchar status
    }
    SELLER_EARNINGS {
        bigint id PK
        uuid public_id UK
        uuid seller_id
        uuid seller_order_id
        varchar entry_type
        bigint net_amount_paise
        varchar status
    }
    SETTLEMENTS {
        bigint id PK
        uuid public_id UK
        varchar settlement_number UK
        uuid seller_id
        bigint net_payable_paise
        varchar status
    }
    SETTLEMENT_ITEMS {
        bigint id PK
        bigint settlement_id FK
        bigint seller_earning_id FK
        bigint amount_paise
    }
    COMMISSION_ADJUSTMENTS {
        bigint id PK
        uuid public_id UK
        uuid seller_order_id
        uuid refund_id
        varchar adjustment_type
        bigint amount_paise
    }
```

Cardinality notes:

- One parent order has one payment in the MVP; a payment has many transactions (attempts) and many refunds.
- `seller_order_id` is unique on `seller_commissions`, which is what makes commission posting idempotent.
- A settlement contains settlement items, each pointing at exactly one earnings ledger row; a ledger row can be settled at most once.
- Adjustments reference the seller order and, when caused by a refund, the refund ID.

## 7. Fulfilment domain: shipping, notification

```mermaid
erDiagram
    SHIPMENTS ||--o{ SHIPMENT_TRACKING : "tracked by"
    SHIPMENTS ||--o{ DELIVERY_STATUS_HISTORY : "records"
    NOTIFICATIONS ||--o{ DELIVERY_ATTEMPTS : "attempted by"
    NOTIFICATION_TEMPLATES ||--o{ NOTIFICATIONS : "renders"

    SHIPMENTS {
        bigint id PK
        uuid public_id UK
        varchar shipment_number UK
        uuid order_id
        uuid seller_order_id
        varchar fulfilment_type
        varchar carrier_name
        varchar tracking_number
        varchar status
    }
    SHIPMENT_TRACKING {
        bigint id PK
        bigint shipment_id FK
        varchar tracking_event_code
        varchar status_after
        varchar dedupe_key UK
    }
    DELIVERY_STATUS_HISTORY {
        bigint id PK
        bigint shipment_id FK
        varchar from_status
        varchar to_status
    }
    SERVICEABLE_PINCODES {
        bigint id PK
        varchar postal_code UK
        boolean is_serviceable
        int expected_min_days
    }
    NOTIFICATION_TEMPLATES {
        bigint id PK
        varchar template_code UK
        varchar event_type
        varchar channel
    }
    NOTIFICATIONS {
        bigint id PK
        uuid public_id UK
        uuid event_id
        varchar template_code
        varchar recipient_email
        varchar status
        varchar dedupe_key UK
    }
    DELIVERY_ATTEMPTS {
        bigint id PK
        bigint notification_id FK
        int attempt_number
        varchar status
    }
    NOTIFICATION_PREFERENCES {
        bigint id PK
        uuid auth_user_id UK
        boolean email_transactional
        boolean email_marketing
    }
```

Cardinality notes:

- A seller order may have one or more shipments; each shipment has its own tracking stream.
- `serviceable_pincodes` has no foreign key to any other table; it is reference data.
- A notification is produced from one event (`event_id` records the cause), rendered from one template and may have several delivery attempts.

## 8. Logical cross-service reference map

These lines are **not** database relationships. They are documented so readers can follow identifiers across services.

```mermaid
flowchart LR
    subgraph Auth["auth_db"]
        U["users.public_id"]
    end
    subgraph User["user_db"]
        CP["customer_profiles.auth_user_id"]
        AD["customer_addresses.public_id"]
    end
    subgraph Seller["seller_db"]
        S["sellers.public_id"]
    end
    subgraph Catalog["catalog_db"]
        P["products.public_id"]
        V["product_variants.sku"]
    end
    subgraph Inv["inventory_db"]
        I["inventory.sku"]
        R["inventory_reservations.order_id"]
    end
    subgraph Ord["order_db"]
        O["orders.public_id"]
        SO["seller_orders.public_id"]
        OI["order_items.sku"]
    end
    subgraph Pay["payment_db"]
        PY["payments.order_id"]
    end
    subgraph Com["commission_db"]
        SC["seller_commissions.seller_order_id"]
    end
    subgraph Ship["shipping_db"]
        SH["shipments.seller_order_id"]
    end

    U -.-> CP
    U -.-> S
    S -.-> P
    P -.-> V
    V -.-> I
    O -.-> R
    CP -.-> O
    AD -.-> O
    O -.-> SO
    SO -.-> SC
    SO -.-> SH
    O -.-> PY
    OI -.-> V
```

## 9. Relationship summary

| Relationship | Cardinality | Database | Enforcement |
|---|---|---|---|
| User → role grants | 1:N | `auth_db` | Foreign key |
| Role → permissions | 1:N via `role_permissions` | `auth_db` | Foreign key |
| User → refresh tokens | 1:N | `auth_db` | Foreign key |
| Auth user → customer profile | 1:1 | cross (logical) | Event-driven creation; unique `auth_user_id` |
| Customer → addresses | 1:N | `user_db` | Foreign key |
| Auth user → seller | 1:0..1 | cross (logical) | Unique `auth_user_id` in `seller_db` |
| Seller → applications, documents, history | 1:N | `seller_db` | Foreign key |
| Category → products | 1:N | `catalog_db` | Foreign key |
| Product → variants | 1:N | `catalog_db` | Foreign key |
| Product → images, attributes | 1:N | `catalog_db` | Foreign key |
| Variant ↔ inventory | 1:0..1 | cross (logical) | `(seller_id, sku)` unique in `inventory_db` |
| Inventory → reservations, movements | 1:N | `inventory_db` | Foreign key |
| Cart → cart items | 1:N | `cart_db` | Foreign key |
| Order → seller orders | 1:N | `order_db` | Foreign key |
| Seller order → order items | 1:N | `order_db` | Foreign key |
| Order → payment | 1:0..1 | cross (logical) | `payments.order_id` unique |
| Seller order → commission | 1:0..1 | cross (logical) | `seller_order_id` unique |
| Seller order → shipments | 1:N | cross (logical) | `shipments.seller_order_id` indexed |
| Settlement → ledger entries | N:M via `settlement_items` | `commission_db` | Foreign key plus unique pair |
| Notification → attempts | 1:N | `notification_db` | Foreign key |
