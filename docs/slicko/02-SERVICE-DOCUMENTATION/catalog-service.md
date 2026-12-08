# Product Catalog Service

**Service:** `catalog-service` · **Database:** `catalog_db` · **Port (local):** 8084

**Purpose:** own the product taxonomy, the sellable catalogue, prices, variants and SKUs, media metadata and product moderation. It is the authoritative source of what a product is and what it costs.

**Related:** [seller-service](seller-service.md) · [inventory-service](inventory-service.md) · [cart-service](cart-service.md) · [order-service](order-service.md) · [customer portal](../05-FRONTEND/customer-portal.md) · [admin portal](../05-FRONTEND/admin-portal.md)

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

Give customers a browsable, searchable, trustworthy catalogue, and give approved sellers a controlled way to publish products that admins have moderated. Prices and SKUs here are the values checkout charges and inventory tracks.

### 1.2 Responsibilities

| Responsibility | Detail |
|---|---|
| Taxonomy | Categories with a shallow hierarchy; brands |
| Product lifecycle | Draft, submit, moderate, activate, deactivate, reject |
| Sellable units | Variants with SKUs, price, MRP, dimensions |
| Media metadata | Image records and ordering; bytes in object storage |
| Attributes | Typed attributes and values for display and filtering |
| Public discovery | Browse, filter, sort, paginate, search |
| Price authority | Authoritative price and tax metadata for checkout |
| Moderation audit | Every moderation decision with actor and reason |

### 1.3 Scope

Included: categories, brands, products, variants, images, attributes, moderation, public listing and search, checkout validation endpoint.

Excluded: stock quantities (Inventory), cart and checkout state (Cart, Order), reviews and ratings (`Not in MVP Scope`), promotions and coupons (`Not in MVP Scope`), recommendations and dedicated search infrastructure (`Not in MVP Scope`), cross-border pricing and multi-currency (`Not in MVP Scope`).

### 1.4 Dependencies

| Direction | Service | Why |
|---|---|---|
| Depends on | Seller | Eligibility before create/activate |
| Depends on | Object storage | Image bytes |
| Depended on by | Cart | Price, status, seller for cart lines |
| Depended on by | Inventory | SKU existence |
| Depended on by | Order | Authoritative prices and snapshot data at checkout |
| Depended on by | Notification | Seller notifications for moderation outcomes |

## 2. Functional requirements

### F-CAT-01 — Category and brand administration

| Aspect | Detail |
|---|---|
| Description | Admins create and maintain categories and brands |
| Actors | `ADMIN`, `SUPER_ADMIN` |
| Preconditions | Has `catalog.manage` |
| Main workflow | Validate → insert/update → commit |
| Validation | Name 2–80; slug unique, lowercase kebab-case; parent must exist and depth ≤ 3 `Proposed`; a category with products cannot be deleted, only deactivated; brand name 2–80 |
| Outcome | `201`/`200` |
| Failures | Duplicate slug → `409 SLUG_EXISTS`; cyclic parent → `422 INVALID_CATEGORY_HIERARCHY`; deactivating a category with active products → `409 CATEGORY_HAS_ACTIVE_PRODUCTS` |
| Business rules | Category deletion is not supported in the MVP; deactivation hides the category from public listing but keeps existing products readable in orders |

### F-CAT-02 — Create product draft

| Aspect | Detail |
|---|---|
| Description | An approved seller creates a product with variants and optional attributes |
| Actors | `SELLER` (approved, eligible) |
| Preconditions | Seller eligibility confirmed; category active |
| Main workflow | Verify eligibility → validate → insert product `DRAFT` → insert variants → insert attribute values → recompute min/max price → commit with `PRODUCT_CREATED` |
| Validation | Name 2–200; description ≤ 5000; category active; brand optional; at least one variant; SKU pattern `^[A-Z0-9][A-Z0-9-]{2,63}$` and globally unique; `price_paise > 0`; `mrp_paise >= price_paise`; currency `INR`; weight and dimensions non-negative |
| Outcome | `201` with product and variants |
| Failures | Ineligible seller → `422 SELLER_NOT_ELIGIBLE`; duplicate SKU → `409 SKU_EXISTS`; price above MRP → `422 INVALID_PRICE`; invalid category → `404 CATEGORY_NOT_FOUND` |
| Business rules | A draft is invisible publicly. `seller_id` comes from the token's seller resolution, never from the body |

### F-CAT-03 — Update product

| Aspect | Detail |
|---|---|
| Description | The owning seller edits product details, variants, images and attributes |
| Actors | `SELLER` (owner) |
| Preconditions | Product belongs to the seller; status is `DRAFT`, `REJECTED` or `ACTIVE` |
| Main workflow | Ownership check → apply changes → recompute cached price bounds → if `ACTIVE` and a price changed, publish `PRODUCT_UPDATED` |
| Validation | Same field rules; cannot change `seller_id`; cannot edit while `PENDING_APPROVAL` |
| Outcome | `200` |
| Failures | Not owner → `404 PRODUCT_NOT_FOUND`; edit while pending → `409 PRODUCT_UNDER_REVIEW` |
| Business rules | Editing an active product's price does not change existing order snapshots. Reducing a price publishes an event so carts refresh |

### F-CAT-04 — Submit for moderation

| Aspect | Detail |
|---|---|
| Description | Move a draft to `PENDING_APPROVAL` for admin review |
| Actors | `SELLER` (owner) |
| Preconditions | Status `DRAFT` or `REJECTED`; at least one variant; at least one image `Proposed`; required attributes present |
| Main workflow | Validate completeness → status `PENDING_APPROVAL`, `submitted_at` → outbox `PRODUCT_UPDATED`? — no, the transition publishes `PRODUCT_SUBMITTED_FOR_REVIEW`? — see §7; the moderation queue reads the status |
| Outcome | `200` |
| Failures | Missing image → `422 PRODUCT_INCOMPLETE`; no variants → `422 PRODUCT_INCOMPLETE`; seller ineligible → `422 SELLER_NOT_ELIGIBLE` |
| Business rules | Submission does not make the product visible |

### F-CAT-05 — Moderate product

| Aspect | Detail |
|---|---|
| Description | Admin approves or rejects a submitted product |
| Actors | `ADMIN` with `product.moderate` |
| Preconditions | Status `PENDING_APPROVAL` |
| Main workflow | Approve: status `ACTIVE`, `approved_at`, `approved_by`, `published_at`; Reject: status `REJECTED` with reason code and note → `product_moderation_history` row → outbox `PRODUCT_APPROVED` / `PRODUCT_REJECTED` |
| Validation | Reason required on rejection; reason codes `IMAGE_QUALITY`, `MISLEADING_INFORMATION`, `PROHIBITED_ITEM`, `PRICING_ISSUE`, `CATEGORY_MISMATCH`, `OTHER` |
| Outcome | `200` |
| Failures | Already decided → `409 INVALID_STATE_TRANSITION`; product deleted → `404` |
| Business rules | Approval sets `ACTIVE` immediately (there is no separate "approved but inactive" state in the MVP). Seller eligibility is re-checked at approval; an ineligible seller's product is rejected with `SELLER_NOT_ELIGIBLE` |

### F-CAT-06 — Activate and deactivate

| Aspect | Detail |
|---|---|
| Description | Seller pauses an active product; admin deactivates a product platform-wide |
| Actors | `SELLER` (owner), `ADMIN` |
| Preconditions | `ACTIVE` for deactivation; `INACTIVE` or `ACTIVE` for activation by seller |
| Main workflow | Status change → outbox `PRODUCT_ACTIVATED` / `PRODUCT_DEACTIVATED` |
| Validation | Reactivation by a seller requires `APPROVED` eligibility and, if the product was rejected, a fresh moderation pass `Proposed` |
| Outcome | `200` |
| Failures | Seller suspended → `422 SELLER_NOT_ELIGIBLE` |
| Business rules | A deactivated product disappears from browsing and cannot be newly added to a cart; existing order items keep their snapshots |

### F-CAT-07 — Public browse, filter, sort

| Aspect | Detail |
|---|---|
| Description | Customers browse active, approved products |
| Actors | Anonymous or any authenticated user |
| Preconditions | None |
| Filters | `categoryId`, `brandId`, `sellerId`, `minPricePaise`, `maxPricePaise`, `inStock` (hint only), `q` |
| Sort | `relevance`, `price_asc`, `price_desc`, `newest`, `name_asc` |
| Pagination | `page` from 0, `size` ≤ 100, default 20 |
| Outcome | `200` with a page of product summaries |
| Business rules | Only `status = ACTIVE` products of `APPROVED` sellers are returned. Category filters include descendants. Price filters apply to the product's minimum variant price |

### F-CAT-08 — Product detail

| Aspect | Detail |
|---|---|
| Description | Full product page data: variants, prices, images in order, attributes, seller summary |
| Actors | Anonymous or authenticated |
| Outcome | `200` with the product |
| Failures | Not found, inactive, or seller ineligible → `404 PRODUCT_NOT_FOUND` |
| Business rules | Stock quantity is **not** included as an authoritative value; an availability hint may be added from the Inventory availability endpoint by the client or by a short-lived cache `Proposed` |

### F-CAT-09 — Search

| Aspect | Detail |
|---|---|
| Description | Full-text search over active products |
| Actors | Anonymous or authenticated |
| Implementation | PostgreSQL `to_tsvector` on name and description plus `pg_trgm` for partial matches `Open – Proposed` (PD-36) |
| Validation | Query 2–100 characters; results paginated and sorted by relevance then newest |
| Outcome | `200` |
| Failures | Empty query → `400 VALIDATION_ERROR`; `q` too long → `400` |

### F-CAT-10 — Image management

| Aspect | Detail |
|---|---|
| Description | Register image metadata for uploaded files; reorder; remove |
| Actors | `SELLER` (owner) |
| Validation | Content types `image/jpeg`, `image/png`, `image/webp`; max 5 MB `Proposed`; max 10 images per product; exactly one primary image |
| Outcome | `201`/`200`/`204` |
| Failures | Unsupported type → `422 UNSUPPORTED_IMAGE`; too many → `422 IMAGE_LIMIT_REACHED` |
| Business rules | Removing the primary image promotes the next by `sort_order`. Image bytes never pass through this service |

### F-CAT-11 — Checkout validation (internal)

| Aspect | Detail |
|---|---|
| Description | Given a list of `(sku, quantity, sellerId)`, return authoritative prices and snapshot data or reject |
| Actors | Order Service |
| Preconditions | Allowlisted caller, valid token |
| Main workflow | Look up variants by SKU → verify product `ACTIVE`, seller eligible, quantity ≤ configured per-order max → return one result per requested line with `productName, variantName, sku, unitPricePaise, mrpPaise, taxRateBps, taxCode, sellerId, imageKey` |
| Outcome | `200` with `valid: true/false` per line and a summary |
| Failures | Malformed request → `400`; unknown caller → `403` |
| Business rules | Partial validity is reported per line; Order decides to abort. This endpoint never reserves or writes |

### F-CAT-12 — Variant lookup (internal)

| Aspect | Detail |
|---|---|
| Description | Resolve SKUs to product/variant/seller data; used by Cart and Inventory |
| Actors | Cart, Inventory |
| Outcomes | `200` with variant projections; unknown SKUs returned as `null` entries |
| Business rules | Read-only and cacheable for a short TTL by the caller |

## 3. Internal module structure

```text
src/main/java/com/slicko/catalog/
├── CatalogServiceApplication.java
├── config/        (SecurityConfig, KafkaConfig, StorageConfig, CacheConfig, OpenApiConfig)
├── controller/
│   ├── ProductBrowseController.java
│   ├── CategoryController.java
│   ├── BrandController.java
│   ├── SellerProductController.java
│   ├── SellerVariantController.java
│   ├── SellerImageController.java
│   ├── admin/ProductModerationController.java
│   ├── admin/CategoryAdminController.java
│   ├── admin/BrandAdminController.java
│   └── internal/CatalogInternalController.java
├── dto/
│   ├── request/  (CreateProductRequest, UpdateProductRequest, VariantRequest, ImageRequest, ModerationRequest, CheckoutValidationRequest)
│   └── response/ (ProductSummaryResponse, ProductDetailResponse, VariantResponse, CheckoutValidationResponse, PageResponse)
├── entity/       (Category, Brand, Product, ProductVariant, ProductImage, ProductAttribute, ProductAttributeValue, ProductModerationHistory)
├── enums/        (ProductStatus, AttributeDataType, ModerationReasonCode, SortOption)
├── exception/    (GlobalExceptionHandler, ProductStateException, ErrorCode)
├── mapper/       (ProductMapper, VariantMapper, CategoryMapper)
├── repository/   (ProductRepository, ProductVariantRepository, CategoryRepository, BrandRepository, ProductImageRepository, ProductAttributeRepository, ModerationHistoryRepository)
├── service/
│   ├── ProductService.java
│   ├── ProductModerationService.java
│   ├── CategoryService.java
│   ├── BrandService.java
│   ├── ImageService.java
│   ├── PriceBoundsService.java
│   ├── ProductSearchService.java
│   ├── CheckoutValidationService.java
│   └── SellerEligibilityClient.java
├── messaging/
│   ├── outbox/   (OutboxEvent, OutboxRepository, OutboxRelay)
│   ├── producer/CatalogEventPublisher.java
│   └── consumer/SellerLifecycleListener.java
└── util/         (SkuValidator, Slugger, TaxCodeValidator)
```

## 4. Database design

Database: `catalog_db`. Eight domain tables plus standard technical tables.

### 4.1 `categories`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| parent_id | BIGINT | — | `categories.id` | Yes | NULL | `ON DELETE RESTRICT` | Parent category |
| code | VARCHAR(40) | — | — | No | — | `UNIQUE` | Stable code, e.g. `APPAREL_SAREE` |
| name | VARCHAR(80) | — | — | No | — | — | Display name |
| slug | VARCHAR(120) | — | — | No | — | `UNIQUE`, `CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$')` | URL segment |
| description | VARCHAR(500) | — | — | Yes | NULL | — | Description |
| path | VARCHAR(255) | — | — | No | — | — | Materialised path, e.g. `/1/7/23/` |
| depth | SMALLINT | — | — | No | `0` | `CHECK (depth BETWEEN 0 AND 3)` | Nesting level |
| sort_order | INT | — | — | No | `0` | — | Display order |
| is_active | BOOLEAN | — | — | No | `true` | — | Hidden when false |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Indexes: `uq_categories_slug`, `uq_categories_code`, `ix_categories_parent (parent_id)`, `ix_categories_path (path)`.

### 4.2 `brands`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| name | VARCHAR(80) | — | — | No | — | — | Display name |
| slug | VARCHAR(120) | — | — | No | — | `UNIQUE` | URL segment |
| description | VARCHAR(500) | — | — | Yes | NULL | — | Description |
| logo_key | VARCHAR(512) | — | — | Yes | NULL | — | Storage key |
| is_active | BOOLEAN | — | — | No | `true` | — | Visibility |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

### 4.3 `products`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| seller_id | UUID | — | — | No | — | indexed, no FK | External seller reference |
| category_id | BIGINT | — | `categories.id` | No | — | `ON DELETE RESTRICT` | Category |
| brand_id | BIGINT | — | `brands.id` | Yes | NULL | `ON DELETE SET NULL` | Brand |
| name | VARCHAR(200) | — | — | No | — | — | Product name |
| slug | VARCHAR(220) | — | — | No | — | `UNIQUE` | URL segment |
| short_description | VARCHAR(500) | — | — | Yes | NULL | — | Listing summary |
| description | TEXT | — | — | Yes | NULL | — | Long description |
| status | VARCHAR(20) | — | — | No | `'DRAFT'` | `CHECK (status IN ('DRAFT','PENDING_APPROVAL','ACTIVE','INACTIVE','REJECTED'))` | Lifecycle state |
| rejection_reason_code | VARCHAR(40) | — | — | Yes | NULL | `CHECK (... IN ('IMAGE_QUALITY','MISLEADING_INFORMATION','PROHIBITED_ITEM','PRICING_ISSUE','CATEGORY_MISMATCH','SELLER_NOT_ELIGIBLE','OTHER'))` | Last rejection |
| rejection_reason | VARCHAR(500) | — | — | Yes | NULL | — | Seller-facing note |
| currency | CHAR(3) | — | — | No | `'INR'` | `CHECK (currency = 'INR')` | Currency of all variant prices |
| tax_code | VARCHAR(20) | — | — | Yes | NULL | — | HSN code (PD-04) |
| tax_rate_bps | INT | — | — | Yes | NULL | `CHECK (tax_rate_bps IS NULL OR tax_rate_bps BETWEEN 0 AND 5000)` | Default tax rate (PD-04) |
| is_returnable | BOOLEAN | — | — | No | `true` | — | Return eligibility (PD-12) |
| min_price_paise | BIGINT | — | — | Yes | NULL | `CHECK (min_price_paise IS NULL OR min_price_paise >= 0)` | Cached listing price |
| max_price_paise | BIGINT | — | — | Yes | NULL | `CHECK (max_price_paise IS NULL OR max_price_paise >= min_price_paise)` | Cached listing price |
| submitted_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Last submission |
| approved_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Last approval |
| approved_by | UUID | — | — | Yes | NULL | — | Admin |
| published_at | TIMESTAMPTZ | — | — | Yes | NULL | — | First activation |
| version | BIGINT | — | — | No | `0` | Optimistic lock | Concurrency |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Indexes: `uq_products_slug`, `ix_products_seller_status (seller_id, status)`, `ix_products_category_status (category_id, status)`, `ix_products_status_published (status, published_at DESC)`, `ix_products_price (min_price_paise)`, `ix_products_search (to_tsvector('english', name || ' ' || coalesce(description,'')) gin)`.

### 4.4 `product_variants`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| product_id | BIGINT | — | `products.id` | No | — | `ON DELETE CASCADE` | Parent product |
| sku | VARCHAR(64) | — | — | No | — | `UNIQUE`, `CHECK (sku ~ '^[A-Z0-9][A-Z0-9-]{2,63}$')` | Stock-keeping unit |
| variant_name | VARCHAR(120) | — | — | No | — | — | e.g. "Small / Indigo" |
| price_paise | BIGINT | — | — | No | — | `CHECK (price_paise > 0)` | Selling price |
| mrp_paise | BIGINT | — | — | No | — | `CHECK (mrp_paise >= price_paise)` | Maximum retail price |
| currency | CHAR(3) | — | — | No | `'INR'` | `CHECK (currency = 'INR')` | Currency |
| tax_rate_bps | INT | — | — | Yes | NULL | `CHECK (tax_rate_bps IS NULL OR tax_rate_bps BETWEEN 0 AND 5000)` | Overrides product default |
| weight_grams | INT | — | — | Yes | NULL | `CHECK (weight_grams IS NULL OR weight_grams >= 0)` | Shipping weight |
| length_mm | INT | — | — | Yes | NULL | `CHECK (length_mm IS NULL OR length_mm > 0)` | Package length |
| width_mm | INT | — | — | Yes | NULL | `CHECK (width_mm IS NULL OR width_mm > 0)` | Package width |
| height_mm | INT | — | — | Yes | NULL | `CHECK (height_mm IS NULL OR height_mm > 0)` | Package height |
| status | VARCHAR(12) | — | — | No | `'ACTIVE'` | `CHECK (status IN ('ACTIVE','INACTIVE'))` | Sellable flag |
| is_default | BOOLEAN | — | — | No | `false` | — | Default variant |
| version | BIGINT | — | — | No | `0` | Optimistic lock | Concurrency |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Indexes: `uq_product_variants_sku`, `ix_product_variants_product (product_id, status)`, partial unique `uq_product_variants_one_default UNIQUE (product_id) WHERE is_default`.

### 4.5 `product_images`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| product_id | BIGINT | — | `products.id` | No | — | `ON DELETE CASCADE` | Product |
| variant_id | BIGINT | — | `product_variants.id` | Yes | NULL | `ON DELETE SET NULL` | Optional variant association |
| storage_key | VARCHAR(512) | — | — | No | — | — | Object-storage key |
| alt_text | VARCHAR(200) | — | — | Yes | NULL | — | Accessibility text |
| sort_order | INT | — | — | No | `0` | — | Display order |
| is_primary | BOOLEAN | — | — | No | `false` | — | Main image |
| content_type | VARCHAR(50) | — | — | No | — | `CHECK (content_type IN ('image/jpeg','image/png','image/webp'))` | MIME |
| size_bytes | BIGINT | — | — | No | — | `CHECK (size_bytes > 0 AND size_bytes <= 5242880)` | Max 5 MB |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |

Indexes: `ix_product_images_product (product_id, sort_order)`, partial unique `uq_product_images_one_primary UNIQUE (product_id) WHERE is_primary`.

### 4.6 `product_attributes`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| product_id | BIGINT | — | `products.id` | No | — | `ON DELETE CASCADE` | Product |
| code | VARCHAR(40) | — | — | No | — | — | e.g. `fabric`, `pattern` |
| name | VARCHAR(80) | — | — | No | — | — | Display label |
| data_type | VARCHAR(12) | — | — | No | — | `CHECK (data_type IN ('TEXT','NUMBER','BOOLEAN','ENUM'))` | Value type |
| unit | VARCHAR(20) | — | — | Yes | NULL | — | e.g. `cm`, `g` |
| is_filterable | BOOLEAN | — | — | No | `false` | — | Exposed as a filter |
| sort_order | INT | — | — | No | `0` | — | Display order |

Unique: `uq_product_attributes_code UNIQUE (product_id, code)`.

### 4.7 `product_attribute_values`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| product_id | BIGINT | — | `products.id` | No | — | `ON DELETE CASCADE` | Product |
| attribute_id | BIGINT | — | `product_attributes.id` | No | — | `ON DELETE CASCADE` | Attribute |
| variant_id | BIGINT | — | `product_variants.id` | Yes | NULL | `ON DELETE CASCADE` | Variant-specific value |
| value_text | VARCHAR(255) | — | — | Yes | NULL | — | TEXT/ENUM value |
| value_number | NUMERIC(14,3) | — | — | Yes | NULL | — | NUMBER value |
| value_boolean | BOOLEAN | — | — | Yes | NULL | — | BOOLEAN value |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |

Check: exactly one value column populated.

```sql
CHECK (num_nonnulls(value_text, value_number, value_boolean) = 1)
```

Index: `ix_attribute_values_lookup (attribute_id, value_text)` for filtering.

### 4.8 `product_moderation_history`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| product_id | BIGINT | — | `products.id` | No | — | `ON DELETE CASCADE` | Product |
| from_status | VARCHAR(20) | — | — | Yes | NULL | — | Previous status |
| to_status | VARCHAR(20) | — | — | No | — | — | New status |
| actor_auth_user_id | UUID | — | — | Yes | NULL | — | Admin or seller |
| actor_role | VARCHAR(20) | — | — | Yes | NULL | — | Role at the time |
| reason_code | VARCHAR(40) | — | — | Yes | NULL | — | Coded reason |
| reason | VARCHAR(500) | — | — | Yes | NULL | — | Note |
| occurred_at | TIMESTAMPTZ | — | — | No | `now()` | — | When |
| correlation_id | VARCHAR(64) | — | — | Yes | NULL | — | Trace |

Index: `ix_product_moderation_product (product_id, occurred_at DESC)`.

### 4.9 Business validations

1. SKU is globally unique across the platform, not merely within a seller.
2. `price_paise <= mrp_paise` on every variant.
3. A product has at least one variant before submission.
4. Only `ACTIVE` products of `APPROVED` sellers are publicly visible.
5. Exactly one primary image and at most 10 images per product.
6. Price bounds are recomputed on every variant change and are only a listing optimisation; checkout reads variant prices.
7. Category depth ≤ 3; no cycles.

## 5. Entity relationship diagram

```mermaid
erDiagram
    CATEGORIES ||--o{ CATEGORIES : "parent"
    CATEGORIES ||--o{ PRODUCTS : "classifies"
    BRANDS ||--o{ PRODUCTS : "brands"
    PRODUCTS ||--o{ PRODUCT_VARIANTS : "has"
    PRODUCTS ||--o{ PRODUCT_IMAGES : "has"
    PRODUCT_VARIANTS ||--o{ PRODUCT_IMAGES : "variant images"
    PRODUCTS ||--o{ PRODUCT_ATTRIBUTES : "defines"
    PRODUCT_ATTRIBUTES ||--o{ PRODUCT_ATTRIBUTE_VALUES : "values"
    PRODUCTS ||--o{ PRODUCT_MODERATION_HISTORY : "audited"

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
        varchar to_status
        uuid actor_auth_user_id
    }
```

## 6. API documentation

Base path `/api/v1`. Endpoint count: **31** (8 public, 12 seller, 8 admin, 3 internal).

### 6.1 Endpoint summary

| # | Method | Endpoint | Description | Auth | Authorization |
|---|---|---|---|---|---|
| 1 | GET | `/products` | Browse active products | No | Public |
| 2 | GET | `/products/{productId}` | Product detail | No | Public |
| 3 | GET | `/products/slug/{slug}` | Product detail by slug | No | Public |
| 4 | GET | `/products/search` | Full-text search | No | Public |
| 5 | GET | `/categories` | Category tree | No | Public |
| 6 | GET | `/categories/{categoryId}` | Category detail | No | Public |
| 7 | GET | `/brands` | Brand list | No | Public |
| 8 | GET | `/brands/{brandId}` | Brand detail | No | Public |
| 9 | GET | `/seller/products` | Own products | Yes | `SELLER` |
| 10 | POST | `/seller/products` | Create draft | Yes | `SELLER` |
| 11 | GET | `/seller/products/{productId}` | Own product detail | Yes | Owner |
| 12 | PUT | `/seller/products/{productId}` | Update product | Yes | Owner |
| 13 | DELETE | `/seller/products/{productId}` | Deactivate own product | Yes | Owner |
| 14 | POST | `/seller/products/{productId}/submit` | Submit for review | Yes | Owner |
| 15 | POST | `/seller/products/{productId}/variants` | Add variant | Yes | Owner |
| 16 | PUT | `/seller/products/{productId}/variants/{variantId}` | Update variant | Yes | Owner |
| 17 | DELETE | `/seller/products/{productId}/variants/{variantId}` | Remove variant | Yes | Owner |
| 18 | POST | `/seller/products/{productId}/images` | Register image | Yes | Owner |
| 19 | DELETE | `/seller/products/{productId}/images/{imageId}` | Remove image | Yes | Owner |
| 20 | PUT | `/seller/products/{productId}/images/order` | Reorder images | Yes | Owner |
| 21 | GET | `/admin/products` | Moderation queue | Yes | `product.moderate` |
| 22 | POST | `/admin/products/{productId}/approve` | Approve product | Yes | `product.moderate` |
| 23 | POST | `/admin/products/{productId}/reject` | Reject product | Yes | `product.moderate` |
| 24 | POST | `/admin/products/{productId}/deactivate` | Platform deactivation | Yes | `product.moderate` |
| 25 | POST | `/admin/categories` | Create category | Yes | `catalog.manage` |
| 26 | PUT | `/admin/categories/{categoryId}` | Update category | Yes | `catalog.manage` |
| 27 | POST | `/admin/brands` | Create brand | Yes | `catalog.manage` |
| 28 | PUT | `/admin/brands/{brandId}` | Update brand | Yes | `catalog.manage` |
| 29 | POST | `/internal/v1/products/checkout-validation` | Validate lines for checkout | Yes | Order Service |
| 30 | GET | `/internal/v1/products/variants?skus=` | Bulk variant lookup | Yes | Cart, Inventory |
| 31 | GET | `/internal/v1/products/variants/{sku}` | Single variant lookup | Yes | Inventory |

### 6.2 Browse products

`GET /api/v1/products?categoryId=...&brandId=...&minPricePaise=50000&maxPricePaise=500000&sort=price_asc&page=0&size=20`

```json
{
  "data": [
    {
      "productId": "b1c2d3e4-f5a6-4b7c-8d9e-0f1a2b3c4d5e",
      "name": "Handwoven Cotton Saree",
      "slug": "handwoven-cotton-saree",
      "categoryId": "7d8e9f00-1a2b-4c3d-9e4f-5a6b7c8d9e0f",
      "brandName": "Priya Handlooms",
      "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
      "sellerName": "Priya Handlooms",
      "minPricePaise": 249900,
      "maxPricePaise": 329900,
      "currency": "INR",
      "primaryImageKey": "products/2026/12/saree-1.jpg",
      "availabilityHint": "IN_STOCK"
    }
  ],
  "meta": { "correlationId": "...", "page": 0, "size": 20, "totalElements": 128, "totalPages": 7 }
}
```

`availabilityHint` is a convenience value and may be absent; it is never a purchase guarantee.

### 6.3 Create product

`POST /api/v1/seller/products`

```json
{
  "name": "Handwoven Cotton Saree",
  "categoryId": "7d8e9f00-1a2b-4c3d-9e4f-5a6b7c8d9e0f",
  "brandId": null,
  "shortDescription": "Lightweight handwoven cotton saree with zari border",
  "description": "Woven by hand in ...",
  "taxCode": "5208",
  "isReturnable": true,
  "attributes": [
    { "code": "fabric", "name": "Fabric", "dataType": "TEXT", "value": "Cotton" },
    { "code": "occasion", "name": "Occasion", "dataType": "ENUM", "value": "Festive" }
  ],
  "variants": [
    {
      "sku": "PRIYA-SAREE-INDIGO-01",
      "variantName": "Indigo / Free Size",
      "pricePaise": 249900,
      "mrpPaise": 299900,
      "weightGrams": 450,
      "isDefault": true
    }
  ]
}
```

`201 Created` returns the product with `status: "DRAFT"` and generated `productId`, `slug` and variant IDs.

Errors: `422 SELLER_NOT_ELIGIBLE`, `409 SKU_EXISTS`, `422 INVALID_PRICE`, `404 CATEGORY_NOT_FOUND`, `400 VALIDATION_ERROR`.

### 6.4 Submit and approve

`POST /api/v1/seller/products/{productId}/submit` → `200` with `status: "PENDING_APPROVAL"`.

`POST /api/v1/admin/products/{productId}/approve`

```json
{ "note": "Images and description acceptable" }
```

`200 OK` with `status: "ACTIVE"`, `approvedAt`, `approvedBy`.

Reject:

```json
{ "reasonCode": "IMAGE_QUALITY", "reason": "Primary image is below 800px on the short edge" }
```

`200 OK` with `status: "REJECTED"`.

### 6.5 Checkout validation

`POST /internal/v1/products/checkout-validation`

```json
{
  "lines": [
    { "sku": "PRIYA-SAREE-INDIGO-01", "quantity": 1, "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55" }
  ]
}
```

`200 OK`

```json
{
  "data": {
    "valid": true,
    "lines": [
      {
        "sku": "PRIYA-SAREE-INDIGO-01",
        "valid": true,
        "productId": "b1c2d3e4-f5a6-4b7c-8d9e-0f1a2b3c4d5e",
        "variantId": "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d",
        "productName": "Handwoven Cotton Saree",
        "variantName": "Indigo / Free Size",
        "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
        "sellerName": "Priya Handlooms",
        "unitPricePaise": 249900,
        "mrpPaise": 299900,
        "currency": "INR",
        "taxRateBps": 500,
        "taxCode": "5208",
        "imageKey": "products/2026/12/saree-1.jpg",
        "fulfilmentType": "SELLER_FULFILLED"
      }
    ],
    "rejections": []
  }
}
```

Invalid line example:

```json
{ "sku": "PRIYA-SAREE-INDIGO-01", "valid": false, "reasonCode": "PRODUCT_INACTIVE" }
```

Reason codes: `SKU_NOT_FOUND`, `PRODUCT_INACTIVE`, `PRODUCT_NOT_APPROVED`, `SELLER_NOT_ELIGIBLE`, `QUANTITY_LIMIT_EXCEEDED`.

### 6.6 Validation and listing rules

| Field | Rule |
|---|---|
| `name` | 2–200 characters |
| `slug` | Generated from the name; uniqueness enforced; client edits allowed with validation |
| `sku` | `^[A-Z0-9][A-Z0-9-]{2,63}$`, unique platform-wide |
| `pricePaise` | > 0 and ≤ `mrpPaise` |
| `quantity` | 1–10 per line `Proposed` maximum |
| `sort` (browse) | `relevance`, `price_asc`, `price_desc`, `newest`, `name_asc` |
| `size` | ≤ 100 |

## 7. Kafka events

### 7.1 Produced

Topic `slicko.catalog.product.v1`, key = product `public_id`.

| Event | Trigger | Payload |
|---|---|---|
| `PRODUCT_CREATED` | Draft created | `productId, sellerId, name, skus[], status` |
| `PRODUCT_UPDATED` | Active product edited (price, name, status-relevant fields) | `productId, sellerId, changedFields[], skus[], prices{}` |
| `PRODUCT_SUBMITTED_FOR_REVIEW` | Submit for moderation | `productId, sellerId, submittedAt` |
| `PRODUCT_APPROVED` | Moderation approved | `productId, sellerId, approvedAt, approvedBy` |
| `PRODUCT_REJECTED` | Moderation rejected | `productId, sellerId, reasonCode, reason` |
| `PRODUCT_DEACTIVATED` | Deactivated by seller or admin | `productId, sellerId, deactivatedAt, reason` |

Activation after approval is represented by `PRODUCT_APPROVED` (status becomes `ACTIVE`). A separate `PRODUCT_ACTIVATED` event exists only for reactivation of an `INACTIVE` product:

| `PRODUCT_ACTIVATED` | Reactivated product | `productId, sellerId, activatedAt` |

### 7.2 Consumed

Topic `slicko.seller.seller.v1`, group `catalog-service`.

| Event | Effect |
|---|---|
| `SELLER_APPROVED` | Seller is eligible; existing `INACTIVE` products remain inactive until the seller reactivates |
| `SELLER_SUSPENDED` | All of the seller's `ACTIVE` products move to `INACTIVE` with reason `SELLER_SUSPENDED`; `PRODUCT_DEACTIVATED` published per product |
| `SELLER_REINSTATED` | No automatic reactivation; seller reactivates manually (PD-21) |
| `SELLER_DEACTIVATED` | Same as suspension |

Idempotency: `processed_events` unique on `(consumer_group, event_id)`; the deactivation handler is also naturally idempotent because it only updates rows that are still `ACTIVE`.

## 8. Service communication

| Direction | Counterpart | Mechanism | Purpose | Failure |
|---|---|---|---|---|
| Outbound | Seller | `GET /internal/v1/sellers/{sellerId}/eligibility` | Gate create/activate | Reject write with `422` |
| Outbound | Notification | Events | Moderation outcome emails | Not blocking |
| Inbound | Cart | Variant lookup | Refresh cart line data | Cart marks lines stale |
| Inbound | Order | Checkout validation | Authoritative pricing | Checkout aborts with `503`/`422` |
| Inbound | Inventory | Variant lookup | Validate SKU on stock creation | Stock creation rejected |
| Consumed | Seller | Events | Product visibility on seller status change | Retry then DLT |

Catalog never calls Inventory. Availability is a separate question asked by the client or by Cart.

## 9. Security

| Concern | Rule |
|---|---|
| Seller ownership | Every seller route resolves the caller's `sellerId` from Seller Service; a product's `seller_id` must match |
| Non-disclosure | Another seller's product returns `404`, not `403` |
| Moderation rights | Only `product.moderate`; sellers cannot approve their own products |
| Public exposure | Only `ACTIVE` products of eligible sellers are readable publicly |
| Media | Storage keys are not secrets, but uploads use short-lived signed URLs so arbitrary writes are impossible `Proposed` |
| Input safety | Description is stored as text and rendered escaped by the client; no HTML is accepted |
| Audit | Every moderation decision recorded with actor and reason |

## 10. Business workflows and state transitions

### 10.1 Product status model

```mermaid
stateDiagram-v2
    [*] --> DRAFT: seller creates
    DRAFT --> PENDING_APPROVAL: submit
    PENDING_APPROVAL --> ACTIVE: admin approves
    PENDING_APPROVAL --> REJECTED: admin rejects
    REJECTED --> PENDING_APPROVAL: resubmit after fix
    ACTIVE --> INACTIVE: seller pauses / admin deactivates / seller suspended
    INACTIVE --> ACTIVE: seller reactivates (eligible, previously approved)
    ACTIVE --> PENDING_APPROVAL: significant edit requiring review (Proposed)
```

Significant edits that force re-review are `Proposed`: changing category, name, primary image or tax code. Price-only changes do not.

### 10.2 Creation and moderation

```mermaid
sequenceDiagram
    autonumber
    participant S as Seller
    participant C as Catalog
    participant SE as Seller Service
    participant D as catalog_db
    participant A as Admin
    S->>C: POST /seller/products
    C->>SE: eligibility
    SE-->>C: APPROVED
    C->>D: insert product DRAFT + variants + attributes
    C->>D: outbox PRODUCT_CREATED
    C-->>S: 201
    S->>C: POST /{id}/submit
    C->>D: status PENDING_APPROVAL
    A->>C: POST /admin/products/{id}/approve
    C->>SE: eligibility re-check
    C->>D: status ACTIVE + moderation history + outbox PRODUCT_APPROVED
    C-->>A: 200
```

### 10.3 Suspension cascade

```mermaid
flowchart TD
    A["SELLER_SUSPENDED consumed"] --> B["Find ACTIVE products of seller"]
    B --> C["Set INACTIVE, reason SELLER_SUSPENDED"]
    C --> D["Publish PRODUCT_DEACTIVATED per product"]
    D --> E["Cart marks affected lines stale"]
    D --> F["Checkout validation rejects those SKUs"]
```

### 10.4 Failure handling

| Failure | Behaviour |
|---|---|
| Eligibility call fails at create | Product is not created; `503` returned |
| Outbox publish fails | Row remains `PENDING`; relay retries; the product state is already committed |
| Moderation approved but event not yet consumed | Cart may briefly offer a product that checkout later rejects; checkout validation is authoritative |
| Image upload failed | No DB row is written; the seller retries |

## 11. Testing strategy

| Level | Cases |
|---|---|
| Unit | SKU format; price/MRP rule; slug generation; category depth; attribute value type matching; sort allowlist |
| Service | Create → submit → approve; reject with reason; suspend cascade; reactivation rules; price-bound recomputation |
| Controller | All 31 endpoints; public visibility filtering; ownership `404`; admin permission failures; pagination bounds |
| Repository | Unique SKU platform-wide; one primary image; search query performance smoke test |
| Integration | Flyway from empty; outbox in the same transaction; GIN search index used |
| Kafka | Suspension event deactivates once under duplicate delivery; DLT on malformed payload |
| Security | Seller B cannot read/update seller A's product; customer cannot call seller routes; anonymous cannot see `DRAFT` |
| Negative | Submit without image; approve an already-approved product; price above MRP; duplicate SKU across sellers; 11th image |
