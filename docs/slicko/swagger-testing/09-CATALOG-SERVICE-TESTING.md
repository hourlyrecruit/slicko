# 09 — Catalog Service Testing

## Service overview

The catalog service owns categories, brands, products, variants (SKUs), images, product
attributes and moderation. Customers browse only `ACTIVE` products. Sellers manage their own
products as SELLER. Admins manage categories/brands/attributes and moderate products.

- **Port:** 8084. **Base URL (direct):** `http://localhost:8084`
- **Swagger UI:** `http://localhost:8084/swagger-ui/index.html`
- **OpenAPI JSON:** `http://localhost:8084/v3/api-docs`
- **Gateway base:** `http://localhost:8080` (routes `/api/v1/products/**`, `/api/v1/categories/**`, `/api/v1/brands/**`, `/api/v1/seller/products/**`, `/api/v1/admin/products/**`, `/api/v1/admin/categories/**`, `/api/v1/admin/brands/**`, `/api/v1/admin/product-attributes/**`)

## Dependencies

- Postgres (catalog database): `categories`, `brands`, `products`, `product_variants`, `product_images`, `product_attributes`, `product_attribute_values`, `product_moderation_history`. Migration: `V1__init.sql`.
- Seller service eligibility: product actions and checkout require an APPROVED seller (internal call).
- Inventory service for availability hints.
- S3 keys are strings only here; image upload is metadata (`objectKey`), not file transfer.

## Authentication requirements

- Public: product list/detail/search, categories, brands (gateway permits GET on these).
- SELLER role: seller product/variant/image/attribute-value endpoints (ownership enforced).
- ADMIN (with the service's admin authority checks): category/brand create/update targets
  `/api/v1/admin/...`, product moderation, product attributes.

## Roles and permissions

Product statuses (`ProductStatus`): `DRAFT`, `PENDING_APPROVAL`, `ACTIVE`, `INACTIVE`.
Moderation reason codes: `IMAGE_QUALITY`, `MISLEADING_INFORMATION`, `PROHIBITED_ITEM`, `PRICING_ISSUE`, `CATEGORY_MISMATCH`, `SELLER_NOT_ELIGIBLE`.
Attribute types (`AttributeType`): `TEXT`, `NUMBER`, `BOOLEAN`.
Sort options for product list: `newest`, `price_asc`, `price_desc`, `name_asc`, `name_desc`, `popular`.

Note: public product IDs are UUIDs (`ProductResponse.productId`). Inventory stock uses this UUID.

## Test accounts needed

Customer (public browsing), approved SELLER, ADMIN for moderation/category/brand/attributes.

## Required test data

- One category and one brand (admin-created).
- One seller product with one default variant (SKU matching `^[A-Z0-9][A-Z0-9-]{2,63}$`), approved to ACTIVE.
- Optional: product attributes for the category.

---

## CATALOG-API-001 — List categories (public)

- **Method / endpoint:** `GET /api/v1/categories`
- **Role / permission:** Public.
- **Headers:** none.
- **Preconditions:** At least one category exists (CATALOG-API-005) or empty list.
- **Expected status:** 200; items are `CategoryResponse` (`categoryId`, `name`, `slug`, `description`, `parentId`, `depth`, `active`).
- **Business outcome:** Storefront navigation data confirmed.

## CATALOG-API-002 — Get category (public)

- **Method / endpoint:** `GET /api/v1/categories/{categoryId}`
- **Role / permission:** Public.
- **Path variables:** `categoryId` (UUID).
- **Expected status:** 200 with the category; unknown UUID → 404.

## CATALOG-API-003 — List brands (public)

- **Method / endpoint:** `GET /api/v1/brands`
- **Role / permission:** Public.
- **Expected status:** 200; items are `BrandResponse` (`brandId`, `name`, `slug`, `description`, `logoKey`, `active`).

## CATALOG-API-004 — Get brand (public)

- **Method / endpoint:** `GET /api/v1/brands/{brandId}`
- **Role / permission:** Public.
- **Path variables:** `brandId` (UUID).
- **Expected status:** 200; unknown UUID → 404.

## CATALOG-API-005 — Create category (admin)

- **Method / endpoint:** `POST /api/v1/admin/categories`
- **Role / permission:** ADMIN.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body** (`CreateCategoryRequest`: name 2–80 required, slug pattern `^[a-z0-9]+(-[a-z0-9]+)*$` max 100 required, description max 500, parentId optional UUID):

```json
{ "name": "Test Shoes", "slug": "test-shoes", "description": "Local test category" }
```

- **Expected status:** 201 (record actual).
- **Expected response:** `CategoryResponse` with `categoryId`. Save it for product tests.
- **Database verification:** `categories` row exists.
- **Business outcome:** Products can reference this category.

Negative: uppercase slug → 422. One-letter name → 422. Duplicate slug → 409 (record actual). CUSTOMER token → 403.

## CATALOG-API-006 — Update category (admin)

- **Method / endpoint:** `PUT /api/v1/admin/categories/{categoryId}`
- **Role / permission:** ADMIN.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body:** same fields as create. Send the full updated category.
- **Expected status:** 200 with updated `CategoryResponse`.
- **Database verification:** row updated.
- **Business outcome:** Category edits saved. There is no category DELETE API (**NOT IMPLEMENTED**).

## CATALOG-API-007 — Create brand (admin)

- **Method / endpoint:** `POST /api/v1/admin/brands`
- **Role / permission:** ADMIN.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body** (`CreateBrandRequest`: name required, slug required pattern `^[a-z0-9]+(-[a-z0-9]+)*$`, description/logoKey optional with size limits):

```json
{ "name": "TestBrand", "slug": "testbrand", "description": "Local test brand" }
```

- **Expected status:** 201 (record actual). Save `brandId`.
- **Database verification:** `brands` row exists.
- **Business outcome:** Products can reference this brand.

Negative: bad slug → 422. Duplicate slug → 409 (record actual).

## CATALOG-API-008 — Update brand (admin)

- **Method / endpoint:** `PUT /api/v1/admin/brands/{brandId}`
- **Role / permission:** ADMIN.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body:** full brand fields as in create.
- **Expected status:** 200 with updated `BrandResponse`.
- **Database verification:** row updated. No brand DELETE API exists (**NOT IMPLEMENTED**).

## CATALOG-API-009 — List products (public, filters)

- **Method / endpoint:** `GET /api/v1/products`
- **Role / permission:** Public.
- **Query parameters** (`ProductFilterRequest` fields as query params): `categoryId`, `brandId`, `search`, `sort` (one of `newest|price_asc|price_desc|name_asc|name_desc|popular`), plus pagination per schema (`page`/`size`).
- **Preconditions:** One ACTIVE product exists (CATALOG-API-018) for a non-empty result.
- **Expected status:** 200. Items are `ProductSummaryResponse` (`productId` UUID, `name`, `slug`, `categoryId`, `brandName`, `sellerId`, `sellerName`, `minPricePaise`, `maxPricePaise`, `currency`, `primaryImageKey`, `availabilityHint`). DRAFT products must not appear.
- **Database verification:** only ACTIVE products returned; `minPricePaise` matches cheapest active variant.
- **Business outcome:** Storefront listing works with filters.

Negative: invalid sort value → 422. Unknown categoryId → empty list (record actual).

## CATALOG-API-010 — Get product detail (public)

- **Method / endpoint:** `GET /api/v1/products/{id}`
- **Role / permission:** Public.
- **Path variables:** `id` is the product UUID.
- **Expected status:** 200 with `ProductDetailResponse` (`productId`, `name`, `slug`, `shortDescription`, `description`, `categoryId`, `brandId`, `brandName`, `sellerId`, `sellerName`, `status`, `minPricePaise`, `maxPricePaise`, `currency`, `taxRateBps`, `taxCode`, `isReturnable`, `variants[]`, `images[]`, `attributes[]`).
- **Business outcome:** Product page data confirmed. Checkout uses the same UUIDs (`productId`, variant `sku`).

Negative: unknown UUID → 404. DRAFT product by UUID as public → 404 (record actual).

## CATALOG-API-011 — Get product by slug (public)

- **Method / endpoint:** `GET /api/v1/products/slug/{slug}`
- **Role / permission:** Public.
- **Path variables:** `slug` (for example `test-shoes-red-runner`).
- **Expected status:** 200 with the same detail shape as CATALOG-API-010 for an ACTIVE product; unknown slug → 404.
- **Business outcome:** SEO-friendly product URL works.

Route order warning: `/products/search` and `/products/slug/...` must win over `/products/{id}`. If you get 400 type-mismatch on `id`, record it as a defect.

## CATALOG-API-012 — Search products (public)

- **Method / endpoint:** `GET /api/v1/products/search`
- **Role / permission:** Public.
- **Query parameters:** search text + filters/pagination per Swagger schema (check live schema for parameter names).
- **Expected status:** 200; only ACTIVE products matching the term.
- **Business outcome:** Keyword search works without exposing drafts.

## CATALOG-API-013 — Create product (seller)

- **Method / endpoint:** `POST /api/v1/seller/products`
- **Role / permission:** SELLER (approved seller; ownership = token user).
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body** (`CreateProductRequest`): categoryId required UUID; brandId optional; name required; slug required pattern `^[a-z0-9]+(-[a-z0-9]+)*$`; shortDescription/description size-limited; taxRateBps 0–10000; taxCode max length per schema; isReturnable boolean:

```json
{
  "categoryId": "<category-uuid>",
  "brandId": "<brand-uuid>",
  "name": "Test Runner Shoes",
  "slug": "test-runner-shoes",
  "shortDescription": "Lightweight runner",
  "description": "Local test product description",
  "taxRateBps": 1200,
  "taxCode": "GST12",
  "isReturnable": true
}
```

- **Preconditions:** Approved seller (SELLER-API-013); category/brand exist.
- **Expected status:** 201 (record actual).
- **Expected response:** `ProductResponse` with `productId` (UUID), `status` = `DRAFT`. Save `productId`.
- **Database verification:** `products` row with seller = token user, status DRAFT.
- **Business outcome:** Seller can now add variants (CATALOG-API-019).

Negative: CUSTOMER token → 403. Suspended seller → 403 (record actual). Bad slug → 422. Unknown category → 400/422/404 (record actual).

## CATALOG-API-014 — Update product (seller)

- **Method / endpoint:** `PUT /api/v1/seller/products/{id}`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Path variables:** `id` (product UUID).
- **Request body:** `UpdateProductRequest` (same shape as create).
- **Expected status:** 200 with updated `ProductResponse`.
- **Database verification:** row updated; status unchanged.
- **Business outcome:** Draft corrections saved before submit.

Authorization: another seller's token → 403/404. CUSTOMER → 403.

## CATALOG-API-015 — Get seller product (seller)

- **Method / endpoint:** `GET /api/v1/seller/products/{id}`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Expected status:** 200 with `ProductResponse` (seller view includes `rejectionReason`, `approvedBy` fields per DTO).
- **Business outcome:** Seller sees own product in any status, including DRAFT.

## CATALOG-API-016 — Delete product (seller)

- **Method / endpoint:** `DELETE /api/v1/seller/products/{id}`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Path variables:** `id`.
- **Preconditions:** Use a throwaway DRAFT product (create one just for this test).
- **Expected status:** 200 (record actual). This is a **soft delete**: the product status becomes `INACTIVE`.
- **Follow-up:** the owning seller keeps access: seller GET returns 200 with status `INACTIVE`. Public GET and public detail return 404.
- **Database verification:** `products.status` = `INACTIVE`; the row remains for order history.
- **Business outcome:** Draft cleanup works without breaking existing orders.

## CATALOG-API-017 — Submit product for moderation (seller)

- **Method / endpoint:** `POST /api/v1/seller/products/{id}/submit`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body:** empty or `{}` per schema.
- **Preconditions:** Product DRAFT with at least one variant (CATALOG-API-019). Submitting without a variant may be rejected — record actual.
- **Expected status:** 200 with `data: null` (the endpoint returns no body). Confirm the new status with CATALOG-API-015/016 or the seller GET.
- **Database verification:** `products.status` = PENDING_APPROVAL; moderation history row added (read it with CATALOG-API-044).
- **Business outcome:** Product enters admin queue (CATALOG-API-025).

Negative: submitting an ACTIVE product again → 409 (record actual).

## CATALOG-API-018 — List my products (seller)

- **Method / endpoint:** `GET /api/v1/seller/products`
- **Role / permission:** SELLER.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Query parameters:** pagination/status filter per schema.
- **Expected status:** 200; only the token seller's products, all statuses visible to the owner.
- **Business outcome:** Seller inventory of listings confirmed.

## CATALOG-API-019 — Create variant (seller)

- **Method / endpoint:** `POST /api/v1/seller/products/{productId}/variants`
- **Role / permission:** SELLER owner of the product.
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body** (`CreateProductVariantRequest`): sku required pattern `^[A-Z0-9][A-Z0-9-]{2,63}$`; variantName max 120 required; pricePaise/mrpPaise positive required; currency must be exactly `INR`; taxRateBps 0–5000; weightGrams min 0; lengthMm/widthMm/heightMm positive if sent; defaultVariant boolean:

```json
{
  "sku": "STUB-SKU-RED",
  "variantName": "Red / UK 9",
  "pricePaise": 10000,
  "mrpPaise": 12000,
  "currency": "INR",
  "taxRateBps": 1200,
  "weightGrams": 800,
  "defaultVariant": true
}
```

- **Preconditions:** Product exists (CATALOG-API-013), seller owns it.
- **Expected status:** 201 (record actual).
- **Expected response:** `ProductVariantResponse` with `variantId`, `sku`, prices, `status`, `defaultVariant`.
- **Database verification:** `product_variants` row; exactly one default variant after this create.
- **Business outcome:** SKU exists for cart, stock and checkout.

Negative: lowercase SKU → 422. currency `USD` → 422. Duplicate SKU → 409 (record actual). pricePaise 0 → 422.

## CATALOG-API-020 — List variants (seller)

- **Method / endpoint:** `GET /api/v1/seller/products/{productId}/variants`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Expected status:** 200; includes the variant from CATALOG-API-019.

## CATALOG-API-021 — Get variant (seller)

- **Method / endpoint:** `GET /api/v1/seller/products/{productId}/variants/{variantId}`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Expected status:** 200 with the single variant. Wrong product/variant pair → 404.

## CATALOG-API-022 — Update variant (seller)

- **Method / endpoint:** `PUT /api/v1/seller/products/{productId}/variants/{variantId}`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body** (`UpdateProductVariantRequest`: variantName, pricePaise, mrpPaise required; tax/dimensions optional; SKU is not in this DTO — SKU cannot be changed here):

```json
{ "variantName": "Red / UK 9", "pricePaise": 11000, "mrpPaise": 12000, "taxRateBps": 1200 }
```

- **Expected status:** 200 with updated variant. Public detail price (`minPricePaise`) updates after approval state allows.
- **Database verification:** `product_variants` row updated.
- **Business outcome:** Price/name corrections saved. Restore the price after the test if later tests assume 10000.

## CATALOG-API-023 — Set default variant (seller)

- **Method / endpoint:** `PATCH /api/v1/seller/products/{productId}/variants/{variantId}/default`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Preconditions:** Product has two variants.
- **Expected status:** 200; this variant `defaultVariant` true, the other false (verify with CATALOG-API-020).
- **Business outcome:** Exactly one default variant invariant holds.

## CATALOG-API-024 — Deactivate variant (seller)

- **Method / endpoint:** `PATCH /api/v1/seller/products/{productId}/variants/{variantId}/deactivate`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Preconditions:** Use a non-default throwaway variant.
- **Expected status:** 200; variant `status` inactive (record actual value). Public detail no longer offers it.
- **Business outcome:** Dead SKU retired without deleting history.

## CATALOG-API-025 — Add product image (seller)

- **Method / endpoint:** `POST /api/v1/seller/products/{productId}/images`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body** (`CreateProductImageRequest`): objectKey max 512 required; altText max 250; sortOrder min 0; primaryImage boolean; contentType required; sizeBytes positive required:

```json
{ "objectKey": "products/test/red.jpg", "altText": "Red runner", "sortOrder": 0, "primaryImage": true, "contentType": "image/jpeg", "sizeBytes": 20480 }
```

- **Expected status:** 201 (record actual).
- **Expected response** (`ProductImageResponse`): `imageId`, `productId`, `objectKey`, `sortOrder`, `primaryImage`.
- **Database verification:** `product_images` row.
- **Business outcome:** Image metadata attached. No file bytes move through this API.

Negative: sizeBytes 0 → 422. Missing objectKey → 422.

## CATALOG-API-026 — List product images (seller)

- **Method / endpoint:** `GET /api/v1/seller/products/{productId}/images`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Expected status:** 200; includes CATALOG-API-025 image.

## CATALOG-API-027 — Set primary image (seller)

- **Method / endpoint:** `PATCH /api/v1/seller/products/{productId}/images/{imageId}/primary`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Preconditions:** Two images exist.
- **Expected status:** 200; only this image `primaryImage` true. Public `primaryImageKey` updates.
- **Business outcome:** Listing thumbnail controlled.

## CATALOG-API-028 — Reorder images (seller)

- **Method / endpoint:** `PUT /api/v1/seller/products/{productId}/images/order`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body** (`ReorderImagesRequest`: imageIds `@NotEmpty` list):

```json
{ "imageIds": ["<image-uuid-2>", "<image-uuid-1>"] }
```

- **Expected status:** 200; subsequent list order matches the sent order.
- **Business outcome:** Gallery order saved.

Negative: empty list → 422. Foreign image ID → 400/404 (record actual).

## CATALOG-API-029 — Delete image (seller)

- **Method / endpoint:** `DELETE /api/v1/seller/products/{productId}/images/{imageId}`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Expected status:** 200 or 204 (record actual). Follow-up list excludes it.
- **Business outcome:** Image removed from product.

## CATALOG-API-030 — Save attribute value (seller)

- **Method / endpoint:** `POST /api/v1/seller/products/{productId}/attributes`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body** (`SaveProductAttributeValueRequest`: attributeId required UUID, value max 1000 required):

```json
{ "attributeId": "<attribute-uuid>", "value": "UK 9" }
```

- **Preconditions:** Attribute exists for the product category (CATALOG-API-035).
- **Expected status:** 201 or 200 (record actual).
- **Expected response** (`ProductAttributeValueResponse`): `valueId`, `productId`, `attributeId`, `attributeName`, `attributeCode`, `value`.
- **Database verification:** `product_attribute_values` row.
- **Business outcome:** Specification shown on product detail.

## CATALOG-API-031 — List attribute values (seller)

- **Method / endpoint:** `GET /api/v1/seller/products/{productId}/attributes`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Expected status:** 200; includes CATALOG-API-030 value.

## CATALOG-API-032 — Update attribute value (seller)

- **Method / endpoint:** `PUT /api/v1/seller/products/{productId}/attributes/{attributeId}`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body:** same `SaveProductAttributeValueRequest` shape.
- **Expected status:** 200 with updated value.
- **Database verification:** row value changed.
- **Business outcome:** Specification corrected.

## CATALOG-API-033 — Delete attribute value (seller)

- **Method / endpoint:** `DELETE /api/v1/seller/products/{productId}/attributes/{attributeId}`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Expected status:** 200 or 204 (record actual). Follow-up list excludes it.

## CATALOG-API-034 — Create product attribute (admin)

- **Method / endpoint:** `POST /api/v1/admin/product-attributes`
- **Role / permission:** ADMIN.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body** (`CreateProductAttributeRequest`): name max 80 required; code max 80 required; dataType required (`TEXT`/`NUMBER`/`BOOLEAN`); categoryId required UUID; filterable boolean:

```json
{ "name": "Shoe Size", "code": "shoe_size", "dataType": "TEXT", "categoryId": "<category-uuid>", "filterable": true }
```

- **Expected status:** 201 (record actual). Save `attributeId` for CATALOG-API-030.
- **Database verification:** `product_attributes` row.
- **Business outcome:** Sellers can attach values to products in this category.

Negative: missing categoryId → 422. CUSTOMER token → 403.

## CATALOG-API-035 — List product attributes (admin)

- **Method / endpoint:** `GET /api/v1/admin/product-attributes`
- **Role / permission:** ADMIN.
- **Expected status:** 200; includes CATALOG-API-034 attribute.

## CATALOG-API-036 — List attributes by category (admin)

- **Method / endpoint:** `GET /api/v1/admin/product-attributes/category/{categoryId}`
- **Role / permission:** ADMIN.
- **Path variables:** `categoryId`.
- **Expected status:** 200; only attributes of that category.

## CATALOG-API-037 — Get attribute by code (admin)

- **Method / endpoint:** `GET /api/v1/admin/product-attributes/code/{code}`
- **Role / permission:** ADMIN.
- **Path variables:** `code` (for example `shoe_size`).
- **Expected status:** 200 with the attribute; unknown code → 404.

## CATALOG-API-038 — Get attribute (admin)

- **Method / endpoint:** `GET /api/v1/admin/product-attributes/{attributeId}`
- **Role / permission:** ADMIN.
- **Expected status:** 200 with `ProductAttributeResponse` (`attributeId`, `categoryId`, `name`, `code`, `filterable` plus dataType per schema).

## CATALOG-API-039 — Update attribute (admin)

- **Method / endpoint:** `PUT /api/v1/admin/product-attributes/{attributeId}`
- **Role / permission:** ADMIN.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body:** same shape as create.
- **Expected status:** 200 with updated attribute.
- **Business outcome:** Attribute edits saved. No attribute DELETE API exists (**NOT IMPLEMENTED**).

## CATALOG-API-040 — Admin product queue

- **Method / endpoint:** `GET /api/v1/admin/products`
- **Role / permission:** ADMIN.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Query parameters:** status filter/pagination per schema.
- **Preconditions:** A product submitted (CATALOG-API-017) in PENDING_APPROVAL.
- **Expected status:** 200; pending product visible to admin (customers never see it here).
- **Business outcome:** Moderation queue works.

Authorization: SELLER token → 403 (seller uses CATALOG-API-018 for own list).

## CATALOG-API-041 — Approve product (admin)

- **Method / endpoint:** `POST /api/v1/admin/products/{productId}/approve`
- **Role / permission:** ADMIN.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body:** empty or reason note per schema (check live schema).
- **Preconditions:** Product PENDING_APPROVAL with a default variant.
- **Steps:** Approve, then CATALOG-API-009/010 as public.
- **Expected status:** 200; status `ACTIVE` (`approvedBy` set).
- **Database verification:** `products.status` = ACTIVE; `product_moderation_history` row.
- **Business outcome:** Product becomes sellable: public listing, cart add and checkout can use it.

Negative: approving a DRAFT (not submitted) → 409 (record actual). Unknown product → 404.

## CATALOG-API-042 — Reject product (admin)

- **Method / endpoint:** `POST /api/v1/admin/products/{productId}/reject`
- **Role / permission:** ADMIN.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body:** reason code/note per schema; reason codes: `IMAGE_QUALITY`, `MISLEADING_INFORMATION`, `PROHIBITED_ITEM`, `PRICING_ISSUE`, `CATEGORY_MISMATCH`, `SELLER_NOT_ELIGIBLE`.
- **Preconditions:** Use a second submitted product.
- **Expected status:** 200; status back to DRAFT/INACTIVE per code (record actual) with `rejectionReason` visible to the seller (CATALOG-API-015).
- **Database verification:** history row with reason code.
- **Business outcome:** Seller fixes and resubmits. Product stays invisible publicly.

## CATALOG-API-043 — Deactivate product (admin)

- **Method / endpoint:** `POST /api/v1/admin/products/{productId}/deactivate`
- **Role / permission:** ADMIN.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body:** empty or reason per schema.
- **Preconditions:** Use a throwaway ACTIVE product.
- **Expected status:** 200; status `INACTIVE`; public list and public detail no longer show it (404 on detail). Seller and admin keep access.
- **Business outcome:** Kill switch works. Existing orders are unaffected.

## CATALOG-API-044 — Moderation history (admin)

- **Method / endpoint:** `GET /api/v1/admin/products/{productId}/moderation-history`
- **Role / permission:** ADMIN.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Expected status:** 200; `ProductModerationHistoryResponse` rows (`historyId`, `fromStatus`, `toStatus`, `actorAuthUserId`, `actorRole`, `reasonCode`, `reason`, `correlationId`) cover submit/approve/reject transitions.
- **Business outcome:** Audit trail complete.

## Internal endpoints (not customer APIs)

- `POST /internal/v1/products/checkout-validation`
- `GET /internal/v1/products/variants`
- `GET /internal/v1/products/variants/{sku}`

Used by order/cart services with the internal token. Negative test with customer JWT only → 401.

## Known limitations

- `GET /api/v1/productvariant/health` and `GET /api/v1/productimage/health` are placeholder health stubs, not real APIs. Do not write frontend calls on them. (**PENDING** removal)
- Image and document handling is metadata only; no multipart upload endpoint exists (**NOT IMPLEMENTED**).
- No category/brand/attribute DELETE endpoints (**NOT IMPLEMENTED**).
- Product search is keyword + filters; there is no exact-SKU public endpoint for customers (SKU lookup is internal).
- Coupon fields exist in shared error codes (`COUPON_INVALID`) but there is no coupon API (**NOT IMPLEMENTED**).
