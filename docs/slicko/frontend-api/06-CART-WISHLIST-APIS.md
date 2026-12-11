# 06 – Cart and Wishlist APIs (`slicko-cart`)

Gateway route: `Path=/api/v1/cart/**,/api/v1/wishlist/**` → `lb://slicko-cart`.

Both resources require authentication. Customer identity comes from the JWT `sub`.
All responses use the shared envelope.

## Cart endpoints

| # | Method | Path | Notes |
|---|---|---|---|
| 1 | GET | `/api/v1/cart` | Get active cart |
| 2 | POST | `/api/v1/cart/items` | Add SKU → 201 |
| 3 | PUT | `/api/v1/cart/items/{sku}` | Set quantity |
| 4 | DELETE | `/api/v1/cart/items/{sku}` | Remove → 204 |
| 5 | DELETE | `/api/v1/cart` | Clear → 204 |
| 6 | POST | `/api/v1/cart/validate` | Validate before checkout |

SKU path values must match `^[A-Z0-9][A-Z0-9-]{2,63}$`.

### Cart response

```json
{
  "data": {
    "cartId": "6a7b8c9d-0e1f-4a2b-8c3d-4e5f6a7b8c9d",
    "currency": "INR",
    "itemCount": 3,
    "subtotalPaise": 749700,
    "checkoutAllowed": true,
    "lastValidatedAt": "2026-12-10T09:10:00Z",
    "lines": [
      {
        "sku": "PRIYA-SAREE-INDIGO-01",
        "productId": "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b",
        "productName": "Indigo Handloom Saree",
        "variantName": "Indigo / Free Size",
        "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
        "sellerName": "Priya Textiles",
        "imageKey": "products/saree-1.jpg",
        "quantity": 1,
        "unitPricePaise": 249900,
        "mrpPaise": 299900,
        "lineTotalPaise": 249900,
        "availabilityStatus": "IN_STOCK",
        "validationStatus": "VALID",
        "priceCapturedAt": "2026-12-10T09:00:00Z"
      }
    ]
  },
  "meta": { "correlationId": "..." }
}
```

`availabilityStatus` ∈ `IN_STOCK`, `LOW_STOCK`, `OUT_OF_STOCK`, `UNKNOWN`.
`validationStatus` ∈ `VALID`, `STALE_PRICE`, `PRODUCT_INACTIVE`, `SELLER_INELIGIBLE`,
`OUT_OF_STOCK`, `UNKNOWN`.

### 1. Get cart

`GET /api/v1/cart` → `200` cart response. If the customer has no cart the service returns an
empty cart (no lines, `itemCount: 0`, `subtotalPaise: 0`). Statuses: `200`, `401`.

### 2. Add item

```json
{ "sku": "PRIYA-SAREE-INDIGO-01", "quantity": 1 }
```

`quantity` 1–10. If the SKU already exists the quantities merge (the merged total must stay
legal). Catalog details and price are captured at add time.

Response `201` with the updated cart.
Statuses: `201`, `401`, `404` (SKU not found), `409` (limit reached), `422`.

### 3. Update quantity

`PUT /api/v1/cart/items/{sku}`

```json
{ "quantity": 2 }
```

`quantity` 0–10. `0` removes the line. Response `200` with the cart.
Statuses: `200`, `401`, `404`, `422`.

### 4. Remove item

`DELETE /api/v1/cart/items/{sku}` → `204`. Statuses: `204`, `401`, `404`.

### 5. Clear cart

`DELETE /api/v1/cart` → `204`.

### 6. Validate cart

`POST /api/v1/cart/validate` → `200`:

```json
{
  "data": {
    "cartId": "6a7b...",
    "checkoutAllowed": false,
    "lines": [
      {
        "sku": "PRIYA-SAREE-INDIGO-01",
        "validationStatus": "STALE_PRICE",
        "previousPricePaise": 229900,
        "currentPricePaise": 249900
      }
    ],
    "blockingReasons": ["Price changed for PRIYA-SAREE-INDIGO-01"],
    "validatedAt": "2026-12-10T09:10:00Z"
  }
}
```

Use `checkoutAllowed` to enable the checkout button and show `blockingReasons`.

## Wishlist endpoints

| # | Method | Path | Notes |
|---|---|---|---|
| 1 | GET | `/api/v1/wishlist` | Get wishlist |
| 2 | POST | `/api/v1/wishlist/items` | Add → 200 |
| 3 | DELETE | `/api/v1/wishlist/items/{sku}` | Remove → 204 |
| 4 | DELETE | `/api/v1/wishlist` | Clear → 204 |

### Wishlist response

```json
{
  "data": {
    "customerAuthUserId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "totalItems": 2,
    "items": [
      {
        "wishlistItemId": "ab12...",
        "sku": "KRAFT-MUG-350",
        "note": "Birthday gift",
        "createdAt": "2026-12-10T09:00:00Z"
      }
    ]
  }
}
```

### Add item

`POST /api/v1/wishlist/items`

```json
{ "sku": "KRAFT-MUG-350", "note": "Birthday gift" }
```

`sku` required (3–64, uppercase pattern), `note` max 255.
Response `200` with the updated wishlist (not 201). Statuses: `200`, `401`, `404`, `409`, `422`.

### Remove / clear

`DELETE /api/v1/wishlist/items/{sku}` → `204`.
`DELETE /api/v1/wishlist` → `204`.

## Checkout handoff

The cart is not sent to checkout directly. The customer portal builds
`POST /api/v1/checkout` lines from the cart response (`sku`, `quantity`, `sellerId`) and the
selected address id. See file 07.
