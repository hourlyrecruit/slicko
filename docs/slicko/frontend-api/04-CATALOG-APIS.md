# 04 – Catalog APIs (`slicko-catalog`)

Gateway routes:

| Pattern | Service |
|---|---|
| `/api/v1/products/**`, `/api/v1/categories/**`, `/api/v1/brands/**` | `lb://slicko-catalog` (GET public) |
| `/api/v1/seller/products/**` | `lb://slicko-catalog` (role SELLER at gateway) |
| `/api/v1/admin/products/**`, `/api/v1/admin/categories/**`, `/api/v1/admin/brands/**` | `lb://slicko-catalog` |
| `/api/v1/admin/product-attributes/**` | `lb://slicko-catalog` |

Service security:

- Public GET: products list/detail/slug/search, categories, brands.
- `/api/v1/admin/products/**` requires `product.moderate`.
- `/api/v1/admin/categories/**`, `/api/v1/admin/brands/**` require `catalog.manage`.
- `/api/v1/seller/**` requires authentication; the seller id comes from the seller service,
  never from the request body.

Money is integer paise. `currency` is `INR`.

## Endpoints

| # | Method | Path | Auth | Notes |
|---|---|---|---|---|
| 1 | GET | `/api/v1/products` | Public | Browse with filters |
| 2 | GET | `/api/v1/products/{id}` | Public | Detail (UUID) |
| 3 | GET | `/api/v1/products/slug/{slug}` | Public | Detail by slug |
| 4 | GET | `/api/v1/products/search?q=` | Public | `q` 2–100 |
| 5 | POST | `/api/v1/seller/products` | SELLER | Create draft |
| 6 | PUT | `/api/v1/seller/products/{id}` | SELLER | Update |
| 7 | GET | `/api/v1/seller/products/{id}` | SELLER | Own detail |
| 8 | DELETE | `/api/v1/seller/products/{id}` | SELLER | Deactivate |
| 9 | POST | `/api/v1/seller/products/{id}/submit` | SELLER | Submit for review |
| 10 | GET | `/api/v1/seller/products` | SELLER | Own list |
| 11 | POST | `/api/v1/seller/products/{productId}/variants` | SELLER | Create |
| 12 | GET | `/api/v1/seller/products/{productId}/variants` | SELLER | List |
| 13 | GET | `/api/v1/seller/products/{productId}/variants/{variantId}` | SELLER | Get |
| 14 | PUT | `/api/v1/seller/products/{productId}/variants/{variantId}` | SELLER | Update |
| 15 | PATCH | `/api/v1/seller/products/{productId}/variants/{variantId}/default` | SELLER | Default |
| 16 | PATCH | `/api/v1/seller/products/{productId}/variants/{variantId}/deactivate` | SELLER | 204 |
| 17 | POST | `/api/v1/seller/products/{productId}/images` | SELLER | Add |
| 18 | GET | `/api/v1/seller/products/{productId}/images` | SELLER | List |
| 19 | PATCH | `/api/v1/seller/products/{productId}/images/{imageId}/primary` | SELLER | Primary |
| 20 | PUT | `/api/v1/seller/products/{productId}/images/order` | SELLER | 204 |
| 21 | DELETE | `/api/v1/seller/products/{productId}/images/{imageId}` | SELLER | 204 |
| 22 | POST | `/api/v1/seller/products/{productId}/attributes` | SELLER | Save value |
| 23 | GET | `/api/v1/seller/products/{productId}/attributes` | SELLER | List values |
| 24 | PUT | `/api/v1/seller/products/{productId}/attributes/{attributeId}` | SELLER | Update |
| 25 | DELETE | `/api/v1/seller/products/{productId}/attributes/{attributeId}` | SELLER | 204 |
| 26 | GET | `/api/v1/categories` | Public | Flat list |
| 27 | GET | `/api/v1/categories/{categoryId}` | Public | One |
| 28 | POST | `/api/v1/admin/categories` | `catalog.manage` | Create |
| 29 | PUT | `/api/v1/admin/categories/{categoryId}` | `catalog.manage` | Update |
| 30 | GET | `/api/v1/brands` | Public | List |
| 31 | GET | `/api/v1/brands/{brandId}` | Public | One |
| 32 | POST | `/api/v1/admin/brands` | `catalog.manage` | Create |
| 33 | PUT | `/api/v1/admin/brands/{brandId}` | `catalog.manage` | Update |
| 34 | GET | `/api/v1/admin/products` | `product.moderate` | Queue |
| 35 | POST | `/api/v1/admin/products/{productId}/approve` | `product.moderate` | Approve |
| 36 | POST | `/api/v1/admin/products/{productId}/reject` | `product.moderate` | Reject |
| 37 | POST | `/api/v1/admin/products/{productId}/deactivate` | `product.moderate` | Deactivate |
| 38 | GET | `/api/v1/admin/products/{productId}/moderation-history` | `product.moderate` | Raw array |
| 39 | POST | `/api/v1/admin/product-attributes` | `product.moderate` | Create |
| 40 | GET | `/api/v1/admin/product-attributes` | `product.moderate` | List |
| 41 | GET | `/api/v1/admin/product-attributes/category/{categoryId}` | `product.moderate` | By category |
| 42 | GET | `/api/v1/admin/product-attributes/code/{code}` | `product.moderate` | By code |
| 43 | GET | `/api/v1/admin/product-attributes/{attributeId}` | `product.moderate` | One |
| 44 | PUT | `/api/v1/admin/product-attributes/{attributeId}` | `product.moderate` | Update |

---

## Browse and detail (public)

`GET /api/v1/products?categoryId=&brandId=&sellerId=&minPricePaise=&maxPricePaise=&q=&sort=&page=0&size=20`

Response shape: envelope; `data` is a Spring `Page`:

```json
{
  "data": {
    "content": [
      {
        "productId": "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b",
        "name": "Indigo Handloom Saree",
        "slug": "indigo-handloom-saree",
        "categoryId": "aa11...",
        "brandName": "Priya Textiles",
        "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
        "sellerName": "Priya Textiles",
        "minPricePaise": 249900,
        "maxPricePaise": 279900,
        "currency": "INR",
        "primaryImageKey": "products/saree-1.jpg",
        "availabilityHint": "IN_STOCK"
      }
    ],
    "pageable": { "pageNumber": 0, "pageSize": 20 },
    "totalElements": 42,
    "totalPages": 3,
    "number": 0,
    "size": 20,
    "first": true,
    "last": false,
    "empty": false
  },
  "meta": { "correlationId": "..." }
}
```

Read `data.content`, `data.totalElements`, `data.totalPages`, `data.number`.
`sort` example: `minPricePaise,asc`.

`GET /api/v1/products/{id}` and `/api/v1/products/slug/{slug}` → `200`:

```json
{
  "data": {
    "productId": "5e6f...",
    "name": "Indigo Handloom Saree",
    "slug": "indigo-handloom-saree",
    "shortDescription": "Handwoven cotton saree",
    "description": "Full description",
    "categoryId": "aa11...",
    "brandId": "bb22...",
    "brandName": "Priya Textiles",
    "sellerId": "7b3e...",
    "sellerName": "Priya Textiles",
    "status": "ACTIVE",
    "minPricePaise": 249900,
    "maxPricePaise": 279900,
    "currency": "INR",
    "taxRateBps": 500,
    "taxCode": "GST5",
    "isReturnable": true,
    "variants": [
      { "variantId": "cc33...", "sku": "PRIYA-SAREE-INDIGO-01", "variantName": "Indigo / Free Size",
        "pricePaise": 249900, "mrpPaise": 299900, "currency": "INR", "taxRateBps": 500,
        "weightGrams": 450, "isDefault": true, "status": "ACTIVE" }
    ],
    "images": [
      { "imageId": "dd44...", "storageKey": "products/saree-1.jpg", "altText": "Saree front",
        "sortOrder": 0, "isPrimary": true }
    ],
    "attributes": [
      { "code": "fabric", "name": "Fabric", "dataType": "TEXT", "value": "Cotton" }
    ]
  }
}
```

`GET /api/v1/products/search?q=saree&page=0&size=20` → envelope with `Page<ProductResponse>`.
Statuses: `200`, `404`, `422` (query too short).

## Seller product CRUD

Create body:

```json
{
  "categoryId": "aa11...",
  "brandId": "bb22...",
  "name": "Indigo Handloom Saree",
  "slug": "indigo-handloom-saree",
  "shortDescription": "Handwoven cotton saree",
  "description": "Full description",
  "taxRateBps": 500,
  "taxCode": "GST5",
  "isReturnable": true
}
```

Required: `categoryId`, `name` (2–200), `slug` (`^[a-z0-9]+(-[a-z0-9]+)*$`, max 220).
`taxRateBps` 0–10000.

`ProductResponse` (returned by create/update/own detail/list):

```json
{
  "productId": "5e6f...",
  "sellerId": "7b3e...",
  "name": "Indigo Handloom Saree",
  "slug": "indigo-handloom-saree",
  "shortDescription": "...",
  "description": "...",
  "status": "DRAFT",
  "rejectionReasonCode": null,
  "rejectionReason": null,
  "currency": "INR",
  "isReturnable": true,
  "categoryId": "aa11...",
  "brandId": "bb22...",
  "taxRateBps": 500,
  "taxCode": "GST5",
  "minPricePaise": null,
  "maxPricePaise": null,
  "submittedAt": null,
  "approvedAt": null,
  "approvedBy": null,
  "publishedAt": null
}
```

`status` ∈ `DRAFT`, `PENDING_APPROVAL`, `ACTIVE`, `INACTIVE`, `REJECTED`.
Create/update return `200` (not 201). `DELETE` → `200` with `data: null`.
`POST /{id}/submit` → `200` with `data: null`.
`GET /api/v1/seller/products?page=0&size=20` → envelope with `Page<ProductResponse>`.

Statuses: `200`, `400` (not an eligible seller), `403`, `404`, `409` (duplicate slug), `422`.

## Variants

Create body:

```json
{
  "sku": "PRIYA-SAREE-INDIGO-01",
  "variantName": "Indigo / Free Size",
  "pricePaise": 249900,
  "mrpPaise": 299900,
  "currency": "INR",
  "taxRateBps": 500,
  "weightGrams": 450,
  "lengthMm": 300,
  "widthMm": 200,
  "heightMm": 40,
  "defaultVariant": true
}
```

SKU: `^[A-Z0-9][A-Z0-9-]{2,63}$`. `pricePaise`, `mrpPaise` > 0. `currency` must be `INR`.
`taxRateBps` 0–5000.

**Response shape: raw DTO, no envelope.**

```json
{
  "variantId": "cc33...",
  "productId": "5e6f...",
  "sku": "PRIYA-SAREE-INDIGO-01",
  "variantName": "Indigo / Free Size",
  "pricePaise": 249900,
  "mrpPaise": 299900,
  "currency": "INR",
  "status": "ACTIVE",
  "defaultVariant": true,
  "createdAt": "2026-12-10T09:00:00Z",
  "updatedAt": "2026-12-10T09:00:00Z"
}
```

Create → `201`; update → `200`; list → raw JSON array; default → variant; deactivate → `204`.
Update body: `variantName`, `pricePaise`, `mrpPaise`, `taxRateBps`, `weightGrams`,
`lengthMm`, `widthMm`, `heightMm` (no SKU/currency).

## Images

Create body:

```json
{
  "objectKey": "products/saree-1.jpg",
  "altText": "Saree front",
  "sortOrder": 0,
  "primaryImage": true,
  "contentType": "image/jpeg",
  "sizeBytes": 182000
}
```

`contentType` matches `image/(jpeg|png|webp)`. `sizeBytes` 1–5242880.
Upload the file to object storage first; this API stores metadata only.

Response `201` (raw): `{ imageId, productId, objectKey, altText, sortOrder, primaryImage, createdAt }`.
Reorder body `{ "imageIds": ["dd44...", "ee55..."] }` → `204`.

## Product attribute values (seller)

Body:

```json
{ "attributeId": "ff66...", "value": "Cotton" }
```

`attributeId` is required; `value` 1–1000 characters. Responses are **raw JSON**:

```json
{
  "attributeId": "ff66...",
  "code": "fabric",
  "name": "Fabric",
  "value": "Cotton"
}
```

Create → `201`; list → array; update → object; delete → `204`.

## Categories and brands

Category body (create and update are the same):

```json
{ "name": "Sarees", "slug": "sarees", "description": "Traditional sarees", "parentId": null }
```

`name` 2–80, `slug` pattern `^[a-z0-9]+(-[a-z0-9]+)*$` max 100, `description` max 500.

Response:

```json
{
  "data": {
    "categoryId": "aa11...", "name": "Sarees", "slug": "sarees",
    "description": "Traditional sarees", "parentId": null, "depth": 0, "active": true
  }
}
```

Brand body:

```json
{ "name": "Priya Textiles", "slug": "priya-textiles", "description": "Handloom", "logoKey": "brands/priya.png" }
```

`name` 2–80, `slug` max 120, `description` max 500, `logoKey` max 512.
Response: `{ brandId, name, slug, description, logoKey, active }`.
Create returns `200` (the controller does not set 201).

## Moderation (admin)

`GET /api/v1/admin/products?page=0&size=20` → envelope with `Page<ProductResponse>`.
`POST .../approve` body optional `{ "note": "..." }`.
`POST .../reject` body:

```json
{ "reasonCode": "IMAGE_QUALITY", "reason": "Images are blurry" }
```

`reasonCode` ∈ `IMAGE_QUALITY`, `MISLEADING_INFORMATION`, `PROHIBITED_ITEM`, `PRICING_ISSUE`,
`CATEGORY_MISMATCH`, `SELLER_NOT_ELIGIBLE`, `OTHER`.

`POST .../deactivate` body optional `{ "reason": "..." }`.
`GET .../moderation-history` → raw JSON array.

## Not frontend APIs

`/api/v1/productvariant/health` and `/api/v1/productimage/health` are scaffold controllers that
return a text string. They have no gateway route and must not be used.

## Product attributes (admin)

Create body:

```json
{ "name": "Fabric", "code": "fabric", "dataType": "TEXT", "categoryId": "aa11...", "filterable": true }
```

`name` max 80, `code` max 80, `dataType` ∈ `TEXT`, `NUMBER`, `BOOLEAN`, `DATE`.
Response (raw): `{ attributeId, categoryId, name, code, dataType, filterable }`.
Create → `201`; list/get/update → `200`.
