# 11 — Cart Service Testing

## Service overview

The cart service owns the customer cart and wishlist. Cart lines are keyed by SKU.
Adding requires a real catalog variant; prices are captured at add time and re-checked at
validation/checkout. Quantity per line is 1–10.

- **Port:** 8086. **Base URL (direct):** `http://localhost:8086`
- **Swagger UI:** `http://localhost:8086/swagger-ui/index.html`
- **OpenAPI JSON:** `http://localhost:8086/v3/api-docs`
- **Gateway base:** `http://localhost:8080` (route `/api/v1/cart/**`, `/api/v1/wishlist/**`)

## Dependencies

- Postgres (cart database): `carts`, `cart_items`, `wishlist_items`. Migration: `V1__init.sql`.
- Catalog service: SKU lookup for price/name/seller (internal client).
- Inventory service: availability during add and validation. The cart calls
  `GET /internal/v1/inventory/availability?productId=<uuid>&sellerId=<uuid>&quantity=<n>`
  with `X-Caller-Service: slicko-cart` and the internal token. The product and seller IDs
  come from the catalog variant (on add) or from the stored cart line (on validate).
  A 404 from inventory (no stock row) gives the line UNKNOWN availability and does not
  block checkout. Checkout still checks stock again.
- Auth JWT for ownership (cart belongs to the token user).

## Authentication requirements

All cart/wishlist endpoints need a customer JWT. The cart is created lazily per customer.

## Test data needed

- ACTIVE product variant SKU (for example `STUB-SKU-RED`) with stock — see [05-TEST-DATA-PREPARATION](05-TEST-DATA-PREPARATION.md).
- Customer A and Customer B tokens.

## Shapes

`CartResponse`: `cartId`, `currency`, `itemCount`, `subtotalPaise`, `checkoutAllowed`, `lastValidatedAt`, items list (check schema for exact item field name).
`CartItemResponse`: `sku`, `productId`, `productName`, `variantName`, `sellerId`, `sellerName`, `imageKey`, `quantity`, `unitPricePaise`, `mrpPaise`, `lineTotalPaise`, `priceCapturedAt`.
Cart statuses: `ACTIVE`, `CONVERTED`. Validation statuses: `VALID`, `STALE_PRICE`, `PRODUCT_INACTIVE`, `SELLER_INELIGIBLE`, `OUT_OF_STOCK`.

---

## CART-API-001 — Get cart

- **Method / endpoint:** `GET /api/v1/cart`
- **Role / permission:** Authenticated customer.
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Preconditions:** New customer (empty cart) or after CART-API-002.
- **Expected status:** 200 with `CartResponse`; a new customer gets an empty cart (`itemCount: 0`, `subtotalPaise: 0`) — or 404 on some builds before first add (record actual). After adds, items and subtotal must match.
- **Database verification:** `carts` row for the user; `cart_items` rows per SKU.
- **Business outcome:** Cart baseline readable.

## CART-API-002 — Add item

- **Method / endpoint:** `POST /api/v1/cart/items`
- **Role / permission:** Authenticated customer.
- **Headers:** `Authorization: Bearer <customer-A-token>`, `Content-Type: application/json`
- **Request body** (`AddItemRequest`): sku required pattern `^[A-Z0-9][A-Z0-9-]{2,63}$` size 3–64; quantity required 1–10:

```json
{ "sku": "STUB-SKU-RED", "quantity": 2 }
```

- **Preconditions:** SKU is an ACTIVE variant (CATALOG-API-019 + approve CATALOG-API-041).
- **Expected status:** 201 or 200 (record actual) with updated `CartResponse`.
- **Expected response:** line `unitPricePaise` = variant price (10000 in examples), `lineTotalPaise` = price × quantity, `subtotalPaise` updated.
- **Database verification:** `cart_items` row with captured price and `priceCapturedAt`.
- **Business outcome:** Item in cart; checkout can reference the SKU.

Negative: lowercase SKU → 422. quantity 0 → 422. quantity 11 → 422. Unknown SKU → 400/404 (record actual `code`). Adding the same SKU again increments quantity (check cap 10 behavior; over-cap → 422 or clamp — record actual).
Authorization: no token → 401.

## CART-API-003 — Update item quantity

- **Method / endpoint:** `PUT /api/v1/cart/items/{sku}`
- **Role / permission:** Authenticated owner.
- **Headers:** `Authorization: Bearer <customer-A-token>`, `Content-Type: application/json`
- **Path variables:** `sku`.
- **Request body** (`UpdateQuantityRequest`: quantity required 0–10; 0 removes the line in most flows — confirm):

```json
{ "quantity": 3 }
```

- **Preconditions:** CART-API-002 done.
- **Expected status:** 200 with updated cart; subtotal recalculated.
- **Database verification:** `cart_items.quantity` = 3.
- **Business outcome:** Quantity correction saved. Quantity 0 → line removed (record actual if it errors instead).

Negative: quantity 11 → 422. SKU not in cart → 404 (record actual).

## CART-API-004 — Remove item

- **Method / endpoint:** `DELETE /api/v1/cart/items/{sku}`
- **Role / permission:** Authenticated owner.
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Path variables:** `sku`.
- **Preconditions:** Item in cart.
- **Expected status:** 200 or 204 (record actual); GET cart no longer shows the SKU; subtotal drops.
- **Business outcome:** Single-line removal works.

Negative: second DELETE → 404. Customer B deleting A's SKU → 404 (own cart only).

## CART-API-005 — Clear cart

- **Method / endpoint:** `DELETE /api/v1/cart`
- **Role / permission:** Authenticated owner.
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Preconditions:** At least one item in cart.
- **Expected status:** 200 or 204 (record actual); GET cart shows empty.
- **Database verification:** `cart_items` empty for the user (cart row may remain ACTIVE).
- **Business outcome:** Cart reset for a fresh test.

## CART-API-006 — Validate cart

- **Method / endpoint:** `POST /api/v1/cart/validate`
- **Role / permission:** Authenticated customer.
- **Headers:** `Authorization: Bearer <customer-A-token>`, `Content-Type: application/json`
- **Request body:** empty or `{}` per schema.
- **Preconditions:** Cart has an ACTIVE-SKU item (CART-API-002).
- **Expected status:** 200.
- **Expected response** (`CartValidationResponse`): `cartId`, `checkoutAllowed`, `lines[]` (`sku`, `previousPricePaise`, `currentPricePaise`, status fields per schema — validation statuses: `VALID`, `STALE_PRICE`, `PRODUCT_INACTIVE`, `SELLER_INELIGIBLE`, `OUT_OF_STOCK`), `blockingReasons[]`, `validatedAt`.
- **Business outcome:** `checkoutAllowed: true` for a clean cart. Change the variant price (CATALOG-API-022) and re-validate → line shows `STALE_PRICE` and checkout is blocked (record actual blocking reason text).

Negative: empty cart validate → `checkoutAllowed: false` (record actual). Suspend the seller (SELLER-API-015) → `SELLER_INELIGIBLE` line. If inventory is down, the line shows UNKNOWN availability (`validationStatus: UNKNOWN`) and `checkoutAllowed` stays true (record actual) — file a defect only if it blocks or fails with a server error.

## CART-API-007 — Get wishlist

- **Method / endpoint:** `GET /api/v1/wishlist`
- **Role / permission:** Authenticated customer.
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Expected status:** 200 with `WishlistResponse` (`customerAuthUserId`, `totalItems`, items per schema). New customer → empty list.

## CART-API-008 — Add wishlist item

- **Method / endpoint:** `POST /api/v1/wishlist/items`
- **Role / permission:** Authenticated customer.
- **Headers:** `Authorization: Bearer <customer-A-token>`, `Content-Type: application/json`
- **Request body** (`WishlistItemRequest`: sku pattern as cart, note max 255 optional):

```json
{ "sku": "STUB-SKU-RED", "note": "Birthday gift idea" }
```

- **Expected status:** 201 or 200 (record actual).
- **Expected response** (`WishlistItemResponse`): `wishlistItemId`, `sku`, `note`, `createdAt`.
- **Database verification:** `wishlist_items` row for the user.
- **Business outcome:** Item saved for later. Adding the same SKU twice → duplicate rejected or deduped (record actual).

Negative: bad SKU format → 422. Unknown SKU → 400/404 (record actual).

## CART-API-009 — Remove wishlist item

- **Method / endpoint:** `DELETE /api/v1/wishlist/items/{sku}`
- **Role / permission:** Authenticated owner.
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Expected status:** 200 or 204 (record actual); wishlist list no longer shows the SKU.

## CART-API-010 — Clear wishlist

- **Method / endpoint:** `DELETE /api/v1/wishlist`
- **Role / permission:** Authenticated owner.
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Preconditions:** At least one wishlist item.
- **Expected status:** 200 or 204 (record actual); list empty afterwards.

## Ownership and authorization pattern (apply to every CART-API case)

Repeat CART-API-001/002 as Customer B: B sees only B's cart. B cannot update/remove A's SKU
(404 in B's cart). A seller/admin token on customer cart endpoints → 403 or empty own cart
(record actual per endpoint; service rules say authenticated, ownership is by token user).

## Cleanup

CART-API-005 (clear cart) and CART-API-010 (clear wishlist) reset state. Local DB cleanup:
delete `cart_items`, `carts`, `wishlist_items` rows for test users only.

## Known limitations

- No guest cart and no move-wishlist-to-cart API (**NOT IMPLEMENTED**).
- No coupon support (no coupon endpoints; `COUPON_INVALID` code exists unused).
- Cart does not reserve stock; availability is advisory until checkout.
- Cart availability is a hint per line. It is not a stock guarantee.
