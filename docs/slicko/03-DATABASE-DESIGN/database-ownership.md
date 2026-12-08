# Database Ownership

**Purpose:** the authoritative register of which service owns which tables, how the requested baseline maps to the documented schema, and why tables were added.

**Related:** [database-overview.md](database-overview.md) · [master-er-diagram.md](master-er-diagram.md) · [../07-APPENDICES/source-traceability.md](../07-APPENDICES/source-traceability.md)

## Table of contents

1. [Ownership rules](#1-ownership-rules)
2. [Ownership register](#2-ownership-register)
3. [Baseline table mapping](#3-baseline-table-mapping)
4. [Tables added beyond the baseline](#4-tables-added-beyond-the-baseline)
5. [Table counts](#5-table-counts)
6. [Cross-service references](#6-cross-service-references)
7. [Access matrix](#7-access-matrix)
8. [Changing ownership](#8-changing-ownership)

---

## 1. Ownership rules

1. Exactly one service owns each database and is its only writer.
2. No service reads another service's database, directly or through a shared view.
3. A table is added to the service that owns the entity's lifecycle, not to the service that most often reads it.
4. If two services appear to need the same table, one owns it and the other receives data through an API or an event, or stores a snapshot.
5. Reporting, dashboards and future analytics read through service APIs; they do not get a database.
6. Ownership changes require an explicit decision recorded here; a table is never silently moved.

## 2. Ownership register

| Database | Owner service | Domain tables | Standard technical tables |
|---|---|---|---|
| `auth_db` | auth-service | 8 | `outbox_events` |
| `user_db` | user-service | 2 | `outbox_events`, `processed_events` |
| `seller_db` | seller-service | 4 | `outbox_events`, `processed_events` |
| `catalog_db` | catalog-service | 8 | `outbox_events`, `processed_events` |
| `inventory_db` | inventory-service | 3 | `outbox_events`, `processed_events` |
| `cart_db` | cart-service | 4 | `processed_events` |
| `order_db` | order-service | 9 | `outbox_events`, `processed_events` |
| `payment_db` | payment-service | 4 | `outbox_events`, `processed_events` |
| `commission_db` | commission-service | 6 | `outbox_events`, `processed_events` |
| `shipping_db` | shipping-service | 4 | `outbox_events`, `processed_events` |
| `notification_db` | notification-service | 4 | `outbox_events`, `processed_events` |

Cart Service publishes no events of its own, so `cart_db` has no outbox. It consumes product events, so it has `processed_events`.

## 3. Baseline table mapping

The requested ownership baseline names these tables. Every baseline table exists. Where the architecture guide is more specific, the guide's name is canonical and the baseline name is recorded as an alias.

### 3.1 Direct matches

| Database | Baseline table | Canonical table | Note |
|---|---|---|---|
| `auth_db` | `users` | `users` | — |
| `auth_db` | `roles` | `roles` | — |
| `auth_db` | `permissions` | `permissions` | — |
| `auth_db` | `user_roles` | `user_roles` | — |
| `auth_db` | `refresh_tokens` | `refresh_tokens` | — |
| `user_db` | `customer_profiles` | `customer_profiles` | — |
| `user_db` | `customer_addresses` | `customer_addresses` | — |
| `seller_db` | `sellers` | `sellers` | — |
| `seller_db` | `seller_documents` | `seller_documents` | — |
| `seller_db` | `seller_status_history` | `seller_status_history` | — |
| `seller_db` | `seller_applications` | `seller_applications` | — |
| `catalog_db` | `products` | `products` | — |
| `catalog_db` | `categories` | `categories` | — |
| `catalog_db` | `brands` | `brands` | — |
| `catalog_db` | `product_variants` | `product_variants` | — |
| `catalog_db` | `product_images` | `product_images` | — |
| `inventory_db` | `inventory` | `inventory` | — |
| `inventory_db` | `stock_movements` | `stock_movements` | — |
| `cart_db` | `carts` | `carts` | — |
| `cart_db` | `cart_items` | `cart_items` | — |
| `cart_db` | `wishlists` | `wishlists` | — |
| `order_db` | `orders` | `orders` | — |
| `order_db` | `seller_orders` | `seller_orders` | — |
| `order_db` | `order_items` | `order_items` | — |
| `order_db` | `order_status_history` | `order_status_history` | — |
| `payment_db` | `payments` | `payments` | — |
| `payment_db` | `refunds` | `refunds` | — |
| `commission_db` | `commission_rules` | `commission_rules` | — |
| `commission_db` | `seller_commissions` | `seller_commissions` | — |
| `commission_db` | `settlements` | `settlements` | — |
| `shipping_db` | `shipments` | `shipments` | — |
| `notification_db` | `notifications` | `notifications` | — |
| `notification_db` | `delivery_attempts` | `delivery_attempts` | — |

### 3.2 Renamed tables

| Database | Baseline name | Canonical name | Reason | Status |
|---|---|---|---|---|
| `inventory_db` | `reservations` | `inventory_reservations` | Explicit subject; avoids ambiguity with future order-level reservations | `Proposed` |
| `shipping_db` | `tracking_events` | `shipment_tracking` | Matches the aggregate name and the guide's wording | `Proposed` |
| `notification_db` | `templates` | `notification_templates` | Qualifies the domain; avoids a generic table name | `Proposed` |
| `payment_db` | `transactions` | `payment_transactions` | Distinguishes gateway attempts from database transactions | `Proposed` |
| `payment_db` | `webhook_events` | `payment_webhook_events` | Qualifies the provider scope | `Proposed` |
| `shipping_db` | "fulfilment details" | `shipments.fulfilment_type` + carrier columns | Fulfilment is an attribute of a shipment, not a separate entity | `Proposed` |

Aliases are recorded only here. Endpoints, events and code use the canonical name.

### 3.3 Renamed columns of note

| Table | Column | Convention |
|---|---|---|
| `inventory` | `on_hand_quantity`, `reserved_quantity`, `available_quantity` | Available is a generated column |
| `orders` | `grand_total_paise` | Not `total_amount` |
| `seller_orders` | `total_paise` | Seller-order portion of the parent total |
| `commission_rules` | `rate_bps` | Basis points, not a decimal percentage |

## 4. Tables added beyond the baseline

Each addition is justified by a confirmed feature or by the confirmed technical architecture. None changes ownership.

### 4.1 `auth_db`

| Table | Why it is required | Confirmed by |
|---|---|---|
| `role_permissions` | A role must map to many permissions; the baseline lists `roles` and `permissions` but no mapping | SRC-A §3, §5.2 ("Manage roles, permissions") |
| `password_reset_tokens` | Password reset with expiry and single use is a confirmed feature | SRC-A §5.2 |
| `verification_tokens` | Email verification tokens are a confirmed feature (`USER_EMAIL_VERIFIED` flow) | SRC-A §5.2, §10 |

### 4.2 `catalog_db`

| Table | Why it is required | Confirmed by |
|---|---|---|
| `product_attributes` | Products need attributes for filtering and display | SRC-A §5.5 (products, variants, attributes) |
| `product_attribute_values` | Attribute values must be stored per product or variant | SRC-A §5.5 |
| `product_moderation_history` | Admin moderation must be auditable with reason and actor | SRC-A §2.1 (audit trail), §6.2 |

### 4.3 `cart_db`

| Table | Why it is required | Confirmed by |
|---|---|---|
| `wishlist_items` | A wishlist without items cannot fulfil the wishlist feature | SRC-A §5.7 |

### 4.4 `order_db`

| Table | Why it is required | Confirmed by |
|---|---|---|
| `seller_order_status_history` | Seller orders have their own state machine and must be auditable | SRC-A §7 (seller order statuses) |
| `cancellation_requests` | Cancellation is a request with a decision and a reason | SRC-A §5.8, §6.4 |
| `return_requests` | Return requests are recorded order artefacts | SRC-A §5.8 |
| `saga_state` | Checkout is a saga; its progress must survive a crash | SRC-A §5.8, §6.3 |
| `outbox_events` | Transactional outbox for order events | SRC-A §10 |
| `processed_events` | Idempotent consumption of inventory, payment and shipping events | SRC-A §10 |
| `idempotency_keys` | `Idempotency-Key` on checkout must be enforceable | SRC-A §6.3 step 1, §9 |

### 4.5 `payment_db`

| Table | Why it is required | Confirmed by |
|---|---|---|
| `payment_transactions` | Every gateway interaction must be recorded for reconciliation | SRC-A §5.9 |
| `payment_webhook_events` | Webhooks must be persisted before acknowledgement and deduplicated | SRC-A §11 |
| `outbox_events` | Payment outcome events | SRC-A §10 |
| `processed_events` | Idempotent consumption of order events | SRC-A §10 |

### 4.6 `commission_db`

| Table | Why it is required | Confirmed by |
|---|---|---|
| `seller_earnings` | The seller earnings ledger is a confirmed requirement | SRC-A §5.10, §6.6 |
| `settlement_items` | A settlement batch must reference the ledger entries it pays | SRC-A §5.10 |
| `commission_adjustments` | Refund and cancellation adjustments must be recorded separately from the original accrual | SRC-A §5.10, §6.4 |

### 4.7 `shipping_db`

| Table | Why it is required | Confirmed by |
|---|---|---|
| `shipment_tracking` | Tracking events are the shipment history | SRC-A §5.11 |
| `delivery_status_history` | Status transitions must be auditable | SRC-A §7 |
| `serviceable_pincodes` | Serviceability is a confirmed shipping concept | SRC-A §17 (policy pending), §5.11 |

### 4.8 `notification_db`

| Table | Why it is required | Confirmed by |
|---|---|---|
| `notification_templates` | Template selection is part of the service design | SRC-A §5.12 |
| `notification_preferences` | Preferences must be honoured for non-essential messages | SRC-A §5.12 |

### 4.9 Not added

| Candidate table | Decision | Reason |
|---|---|---|
| `support_tickets`, `support_messages` | `Not in MVP Scope` | SRC-A marks them optional and only if approved; `SUPPORT` role exists without ticketing (A-12) |
| Reviews, ratings, coupons, promotions | `Not in MVP Scope` | SRC-A §2.2 |
| `audit_log` global table | `Not in MVP Scope` | Audit is per-service via history tables and structured logs; a cross-service audit store would be a new component |
| `product_views`, recommendation tables | `Not in MVP Scope` | Excluded features |
| Shared `users` table outside `auth_db` | Rejected | Violates database-per-service |

## 5. Table counts

| Database | Domain tables | Documented in |
|---|---|---|
| `auth_db` | 8 | [auth-service.md](../02-SERVICE-DOCUMENTATION/auth-service.md) |
| `user_db` | 2 | [user-service.md](../02-SERVICE-DOCUMENTATION/user-service.md) |
| `seller_db` | 4 | [seller-service.md](../02-SERVICE-DOCUMENTATION/seller-service.md) |
| `catalog_db` | 8 | [catalog-service.md](../02-SERVICE-DOCUMENTATION/catalog-service.md) |
| `inventory_db` | 3 | [inventory-service.md](../02-SERVICE-DOCUMENTATION/inventory-service.md) |
| `cart_db` | 4 | [cart-service.md](../02-SERVICE-DOCUMENTATION/cart-service.md) |
| `order_db` | 9 | [order-service.md](../02-SERVICE-DOCUMENTATION/order-service.md) |
| `payment_db` | 4 | [payment-service.md](../02-SERVICE-DOCUMENTATION/payment-service.md) |
| `commission_db` | 6 | [commission-service.md](../02-SERVICE-DOCUMENTATION/commission-service.md) |
| `shipping_db` | 4 | [shipping-service.md](../02-SERVICE-DOCUMENTATION/shipping-service.md) |
| `notification_db` | 4 | [notification-service.md](../02-SERVICE-DOCUMENTATION/notification-service.md) |
| **Total** | **56** | Domain tables only; shared technical tables are defined once |

Counting note: **56 domain tables** are fully specified in this package, each with column-level detail in its service document. Two further tables, `outbox_events` and `processed_events`, are specified once in [database-overview.md](database-overview.md#11-standard-technical-tables) and exist physically in every database that publishes or consumes events (ten databases each). They are deliberately not repeated in each service document, so they are not counted in the per-service totals.

## 6. Cross-service references

Stored as plain columns, indexed, never foreign keys.

| Referencing database | Column | Refers to | Validated by |
|---|---|---|---|
| `user_db` | `customer_profiles.auth_user_id` | `auth_db.users.public_id` | Auth user endpoint or `USER_REGISTERED` event |
| `seller_db` | `sellers.auth_user_id` | `auth_db.users.public_id` | Token context |
| `catalog_db` | `products.seller_id` | `seller_db.sellers.public_id` | Seller eligibility endpoint |
| `inventory_db` | `inventory.seller_id`, `inventory.product_id`, `inventory.sku` | Catalog | Catalog variant endpoint |
| `cart_db` | `cart_items.sku`, `product_id`, `seller_id` | Catalog / Seller | Catalog validation endpoint |
| `order_db` | `orders.customer_auth_user_id` | Auth | Token context |
| `order_db` | `seller_orders.seller_id`, `order_items.product_id`, `order_items.sku` | Seller / Catalog | Checkout validation |
| `payment_db` | `payments.order_id` | `order_db.orders.public_id` | Payment context endpoint |
| `commission_db` | `seller_commissions.seller_order_id`, `seller_id` | Order / Seller | Event payload |
| `shipping_db` | `shipments.order_id`, `seller_order_id`, `seller_id` | Order / Seller | Event payload and order lookup |
| `notification_db` | `notifications.recipient_auth_user_id` | Auth | Event payload |

## 7. Access matrix

| Database | Reads/writes | Cross-service read path | Never |
|---|---|---|---|
| `auth_db` | auth-service | `GET /internal/v1/auth/users/**` | Read by User, Seller, Order for anything but identity fields |
| `user_db` | user-service | `GET /internal/v1/users/{id}/addresses/{addressId}` | Read by Catalog, Cart, Payment |
| `seller_db` | seller-service | `GET /internal/v1/sellers/**/eligibility` | Read by Cart directly |
| `catalog_db` | catalog-service | `GET /internal/v1/products/**` | Written by Inventory or Order |
| `inventory_db` | inventory-service | `POST /internal/v1/inventory/reservations` | Read by Catalog |
| `cart_db` | cart-service | none | Read by Order (Order receives lines in the request) |
| `order_db` | order-service | `GET /internal/v1/orders/**` | Written by Payment or Shipping |
| `payment_db` | payment-service | `GET /internal/v1/payments/**` | Written by Order |
| `commission_db` | commission-service | seller/admin APIs | Written by Payment |
| `shipping_db` | shipping-service | tracking APIs | Written by Order |
| `notification_db` | notification-service | own APIs | Read by anyone else |

## 8. Changing ownership

A change of ownership is not a normal schema change. To move a table:

1. Open a `PD` entry describing the move, the reason and the migration path.
2. Get architecture approval and record it in this document and in the decision log.
3. Implement a dual-write or read-through period in the new owner, with the old owner still authoritative.
4. Backfill, verify counts and totals, switch reads, then switch writes.
5. Remove the old table in a later release.

No table in this package is in a transitional state; the register in §2 is the current truth.
