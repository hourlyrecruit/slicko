# 12 — Order Service Testing

## Service overview

The order service owns checkout (saga), orders, seller orders, cancellations and returns.
Checkout is the critical flow: validate catalog lines → reserve inventory → create payment →
return `PAYMENT_PENDING`. Payment verification confirms the order. Failures run compensation
(release reservations, void payment intent) and keep a failed-idempotency record.

- **Port:** 8087. **Base URL (direct):** `http://localhost:8087`
- **Swagger UI:** `http://localhost:8087/swagger-ui/index.html` — **off by default**; start order with `SWAGGER_ENABLED=true`.
- **OpenAPI JSON:** `http://localhost:8087/v3/api-docs` (only with Swagger enabled).
- **Gateway base:** `http://localhost:8080` (routes `/api/v1/checkout`, `/api/v1/seller-orders/**`, `/api/v1/orders/**`, `/api/v1/admin/orders/**`, `/api/v1/admin/cancellation-requests/**`, `/api/v1/admin/return-requests/**`)

## Dependencies

- Postgres (order database): `orders`, `seller_orders`, `order_items`, `order_status_history`, `seller_order_status_history`, `saga_state`, `cancellation_requests`, `return_requests`, `outbox_events`. Migration: `V1__init.sql`.
- User service (address + profile, internal). Catalog service (checkout validation, internal).
  Inventory service (reserve/release/commit, internal). Payment service (create payment, internal).
  Seller eligibility (internal). All need `INTERNAL_SERVICE_TOKEN` (32+ chars, same everywhere).
- Kafka outbox for order/payment events.
- Payment stub mode for local tests: `PAYMENT_GATEWAY_MODE=stub` on the payment service.

## Authentication and roles (SecurityConfig)

| Path | Rule |
|---|---|
| `POST /api/v1/checkout` | `CUSTOMER` role |
| `/api/v1/orders/**` | `CUSTOMER` role |
| `/api/v1/seller-orders/**` | `SELLER` role |
| GET `/api/v1/admin/**` | permission `order.read.all` |
| POST `/api/v1/admin/**` | permission `order.cancel.any` |
| `/internal/v1/**` | authenticated + internal token filter |

## Statuses (from code enums)

- Order (`OrderStatus`): `PENDING`, `INVENTORY_RESERVED`, `PAYMENT_PENDING`, `CONFIRMED`, `PARTIALLY_FULFILLED`, `COMPLETED`, `CANCELLED`, `REFUND_PENDING`.
- Seller order (`SellerOrderStatus`): `CREATED`, `CONFIRMED`, `PROCESSING`, `PACKED`, `SHIPPED`, `OUT_FOR_DELIVERY`, `DELIVERED`, `CANCELLED`, `RETURN_REQUESTED`, `RETURNED`, `REFUND_PENDING`.
- Item (`ItemStatus`): `ORDERED`, `CANCELLED`, `RETURN_REQUESTED`, `RETURNED`.
- Cancellation (`CancellationStatus`): `REQUESTED`, `APPROVED`, `REJECTED`. Scopes: `ORDER`, `SELLER_ORDER`.
- Return (`ReturnStatus`): `REQUESTED`, `APPROVED`, `REJECTED`, `PICKUP_SCHEDULED`, `RECEIVED`.
- Saga (`SagaStatus`): `STARTED`, `IN_PROGRESS`, `COMPLETED`, `COMPENSATING`, `COMPENSATED`.
- Payment method (`PaymentMethod`): `RAZORPAY` only. COD is **NOT IMPLEMENTED**.

## Idempotency contract (checkout)

- Header `Idempotency-Key` is required (1–128 chars per current validation — confirm in Swagger schema).
- Scope: customer + endpoint + key. Retention: 24 hours.
- Same key + same body → replays the stored first response (201) with the original order/payment IDs.
  The replayed `status` stays `PAYMENT_PENDING` (stored snapshot) even after the live order becomes `CONFIRMED`. Poll `GET /api/v1/orders/{orderId}` for live status; do not trust the replay status.
- Same key + different body → 409 `CONFLICT`.
- Failed checkout: the error is stored. Same key + same body replays the error (no second order).
  After fixing the cause, use a **new** key.

## Test data needed (full chain in 05)

Customer A with default address; approved seller; ACTIVE product + default variant (SKU); stock ≥ quantity; payment stub mode ON (local).

---

## ORDER-API-001 — Checkout (single seller, happy path)

- **Method / endpoint:** `POST /api/v1/checkout`
- **Role / permission:** CUSTOMER.
- **Headers:** `Authorization: Bearer <customer-A-token>`, `Content-Type: application/json`, `Idempotency-Key: <unique-key-001>`
- **Request body** (`CheckoutRequest`): addressId required UUID; lines 1–50 required (`sku`, `quantity` 1–10, `sellerId` UUID per line); paymentMethod required `RAZORPAY`:

```json
{
  "addressId": "<address-uuid>",
  "lines": [ { "sku": "STUB-SKU-RED", "quantity": 1, "sellerId": "<seller-uuid>" } ],
  "paymentMethod": "RAZORPAY"
}
```

- **Preconditions:** Full chain ready (address, ACTIVE product/variant, APPROVED seller, stock ≥ 1).
- **Steps:** Send with a fresh key. Save `orderId`, `payment.paymentId`, `payment.gatewayOrderId`.
- **Expected status:** 201.
- **Expected response** (`CheckoutResponse`): `orderId`, `orderNumber`, `status: PAYMENT_PENDING`, `currency`, `amountPaise` (= variant price × qty, for example 10000), `reservationExpiresAt`, `payment{gateway, gatewayOrderId, amountPaise, currency, checkoutKey}`, `sellerOrders[]` (one entry for single seller: `sellerOrderId`, `sellerOrderNumber`, `sellerId`, `sellerName`, `totalPaise`).
- **Database verification:** `orders` row PAYMENT_PENDING; one `seller_orders` row; `order_items` rows; `saga_state` saga COMPLETED at step AWAITING_PAYMENT (check enum names in DB); inventory `reservedQuantity` increased, `availableQuantity` decreased by qty; payment row exists (see payment file).
- **Business outcome:** Order awaits payment. Stock is held until reservation expiry.

Negative: missing `Idempotency-Key` → 400/422 (record actual). quantity 0 or 11 → 422. paymentMethod COD → 422. SELLER token → 403. No token → 401.

## ORDER-API-002 — Checkout idempotent replay (same key, same body)

- **Method / endpoint:** `POST /api/v1/checkout`
- **Role / permission:** CUSTOMER (same customer).
- **Headers:** same `Idempotency-Key: <unique-key-001>` as ORDER-API-001.
- **Request body:** byte-identical to ORDER-API-001.
- **Preconditions:** ORDER-API-001 passed.
- **Expected status:** 201 again.
- **Expected response:** same `orderId`, `paymentId`, `gatewayOrderId` as the first call. `status` in the replay stays `PAYMENT_PENDING` (snapshot) — this is expected, not a bug.
- **Database verification:** still exactly one order for the key; inventory reserved only once.
- **Business outcome:** Safe retry after a network drop creates no duplicate order or double reservation.

## ORDER-API-003 — Checkout same key, different body (conflict)

- **Method / endpoint:** `POST /api/v1/checkout`
- **Role / permission:** CUSTOMER.
- **Headers:** `Idempotency-Key: <unique-key-001>`
- **Request body:** change quantity to 2 (everything else identical).
- **Preconditions:** ORDER-API-001 passed.
- **Expected status:** 409 `CONFLICT`.
- **Expected response:** error envelope with code `CONFLICT`.
- **Database verification:** no new order row; stock unchanged.
- **Business outcome:** Key misuse is rejected loudly. Use a new key for a genuinely new checkout.

## ORDER-API-004 — Checkout (multi-seller)

- **Method / endpoint:** `POST /api/v1/checkout`
- **Role / permission:** CUSTOMER.
- **Headers:** `Authorization: Bearer <customer-A-token>`, `Idempotency-Key: <unique-key-004>`
- **Request body:** two lines with different `sellerId` values (two approved sellers, two SKUs, stock on both):

```json
{
  "addressId": "<address-uuid>",
  "lines": [
    { "sku": "STUB-SKU-RED", "quantity": 1, "sellerId": "<seller-1-uuid>" },
    { "sku": "STUB-SKU-BLUE", "quantity": 2, "sellerId": "<seller-2-uuid>" }
  ],
  "paymentMethod": "RAZORPAY"
}
```

- **Preconditions:** Second seller/product/stock ready (repeat Steps 3–7 of file 05).
- **Expected status:** 201.
- **Expected response:** one parent `orderId`; `sellerOrders[]` has two entries; `amountPaise` = sum of lines.
- **Database verification:** one `orders` row, two `seller_orders` rows, items split by seller; both stock rows reserved.
- **Business outcome:** Parent order fans out to per-seller orders. Each seller later ships independently.

Failure variant: if seller 2 has insufficient stock, the whole checkout fails (compensation releases seller 1's reservation). Verify no partial order remains sellable.

## ORDER-API-005 — Checkout validation failures

Run each as its own case with a fresh key. Expected: error status (400/409/422 per code), no order row, stock unchanged.

| Case | Setup | Expected |
|---|---|---|
| Inactive product | DRAFT product SKU | Rejected (record code/message) |
| Wrong sellerId on line | SKU exists but sellerId belongs to another seller | Rejected |
| Suspended seller | Suspend seller (SELLER-API-015), retry with NEW key | Rejected (eligibility) |
| Insufficient stock | quantity > available | 409 `INSUFFICIENT_STOCK` |
| Bad address | addressId of Customer B, or random UUID | 404 `NOT_FOUND`, message "Address not found for this customer" |
| Wrong seller | SKU exists but sellerId belongs to another seller | 422 `VALIDATION_FAILED` (catalog rejects the line with `SELLER_MISMATCH`) |
| Empty lines | `lines: []` | 422 |

Database verification for each: zero new `orders` rows; inventory row unchanged; `saga_state` shows COMPENSATED/FAILED per code (record actual status values).

## ORDER-API-006 — Failed checkout replay, then retry with new key

- **Method / endpoint:** `POST /api/v1/checkout`
- **Preconditions:** Run ORDER-API-005 insufficient-stock case with key `K-SHOULD-FAIL` (it fails).
- **Steps:** 1) Restock (INVENTORY-API-005). 2) Replay key `K-SHOULD-FAIL` with the same body. 3) Send same body with a NEW key.
- **Expected:** Step 2 replays the stored error (same status/code as the first failure; no new order). Step 3 succeeds 201.
- **Business outcome:** Failed attempts are remembered for 24h; fixes need a new key. This is by design.

## ORDER-API-007 — List my orders (customer)

- **Method / endpoint:** `GET /api/v1/orders`
- **Role / permission:** CUSTOMER.
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Query parameters:** pagination/filters per schema.
- **Preconditions:** ORDER-API-001 done.
- **Expected status:** 200; list includes the new order (`OrderSummaryResponse`: `orderId`, `orderNumber`, `grandTotalPaise`, `currency`, `placedAt` + status fields per schema).
- **Business outcome:** Customer order history works. Customer B's list must not contain A's order.

## ORDER-API-008 — Get order detail (customer)

- **Method / endpoint:** `GET /api/v1/orders/{orderId}`
- **Role / permission:** CUSTOMER owner.
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Path variables:** `orderId`.
- **Expected status:** 200 with `OrderDetailResponse` (`orderId`, `orderNumber`, `placedAt`, `confirmedAt`, `currency`, `amounts{subtotalPaise, discountPaise, taxPaise, shippingPaise, grandTotalPaise}`, `sellerOrders[]` with items). After payment verification (payment file), `confirmedAt` is set and status is `CONFIRMED`.
- **Database verification:** amounts match checkout `amountPaise`; history rows exist.
- **Business outcome:** Live status source of truth (use this, not the idempotent replay snapshot).

Authorization: Customer B token → 403/404. Unknown UUID → 404.

## ORDER-API-009 — Cancel order (customer)

- **Method / endpoint:** `POST /api/v1/orders/{orderId}/cancel`
- **Role / permission:** CUSTOMER owner.
- **Headers:** `Authorization: Bearer <customer-A-token>`, `Content-Type: application/json`
- **Path variables:** `orderId`.
- **Request body** (`CancelRequest`): sellerOrderId required UUID (yes — scope is per seller order; use `CancellationScope.SELLER_ORDER` semantics per schema), reasonCode required, reason optional:

```json
{ "sellerOrderId": "<seller-order-uuid>", "reasonCode": "CHANGED_MIND", "reason": "Ordered by mistake" }
```

- **Preconditions:** Order in a cancellable state (PAYMENT_PENDING or CONFIRMED before shipment). Use a fresh checkout for this case.
- **Expected status:** 200 or 201 (record actual) with `CancellationResponse` (`cancellationRequestId`, `cancelledSellerOrderId`, `refundAmountPaise`, `refundStatus`).
- **Business outcome:** Seller order cancelled (or request queued `REQUESTED` if the flow requires admin approval — record actual status), reservation released (stock available back up), refund pending if paid. Verify inventory row.
- **Database verification:** `cancellation_requests` row; `seller_orders`/`orders` status updated; stock restored.

Negative: cancel a DELIVERED/completed order → 409. Cancel another customer's order → 403/404. Missing reasonCode → 422.
Note: the request DTO field is `sellerOrderId` even on the order-level endpoint — send the seller-order UUID from the checkout/detail response.

## ORDER-API-010 — Request return (customer)

- **Method / endpoint:** `POST /api/v1/orders/{orderId}/returns`
- **Role / permission:** CUSTOMER owner.
- **Headers:** `Authorization: Bearer <customer-A-token>`, `Content-Type: application/json`
- **Path variables:** `orderId`.
- **Request body** (`ReturnRequest`): orderItemId required UUID; quantity min 1 required; reasonCode required; reason optional:

```json
{ "orderItemId": "<item-uuid>", "quantity": 1, "reasonCode": "DAMAGED", "reason": "Box damaged" }
```

- **Preconditions:** Delivered/confirmed order with items (use the confirmed order from payment tests if eligible; otherwise record the rejection and why).
- **Expected status:** 200 or 201 (record actual) with `ReturnResponse` (`returnRequestId`, `orderId`, `sellerOrderId`, `orderItemId`, `quantity`, `refundAmountPaise`, `createdAt`).
- **Database verification:** `return_requests` row status `REQUESTED`; item status `RETURN_REQUESTED`.
- **Business outcome:** Return queued for admin decision (ORDER-API-014).

Negative: quantity above ordered → 422/409 (record actual). Item from another order → 400/404.

## ORDER-API-011 — List seller orders (seller)

- **Method / endpoint:** `GET /api/v1/seller-orders`
- **Role / permission:** SELLER.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Query parameters:** status/pagination per schema.
- **Preconditions:** A confirmed order exists for this seller.
- **Expected status:** 200; only this seller's seller orders (`SellerOrderResponse` shape).
- **Business outcome:** Seller queue works. Other sellers' orders invisible.

## ORDER-API-012 — Get seller order (seller)

- **Method / endpoint:** `GET /api/v1/seller-orders/{sellerOrderId}`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Expected status:** 200 with full seller order (amounts breakdown `subtotalPaise`, `discountPaise`, `taxPaise`, `shippingPaise`, `totalPaise`, `createdAt` + items per schema).
- **Business outcome:** Seller sees fulfilment details.

Authorization: other seller → 403/404. CUSTOMER → 403 (path requires SELLER role).

## ORDER-API-013 — Update seller order status (seller)

- **Method / endpoint:** `PATCH /api/v1/seller-orders/{sellerOrderId}/status`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body** (`SellerStatusRequest`): seller order status required (values: `PROCESSING`, `PACKED`, `SHIPPED`, ... from `SellerOrderStatus`), note optional:

```json
{ "status": "PROCESSING", "note": "Picking started" }
```

- **Preconditions:** Seller order CONFIRMED.
- **Steps:** PROCESSING → PACKED (each a separate call). Try skipping states (CONFIRMED → DELIVERED) as a negative.
- **Expected status:** 200 per valid step; invalid jump → 409 `INVALID_STATE_TRANSITION`.
- **Database verification:** `seller_orders.status` + `seller_order_status_history` row per step.
- **Business outcome:** Fulfilment progresses in order. SHIPPED normally follows shipment creation (shipping file).

## ORDER-API-014 — Seller cancel seller order

- **Method / endpoint:** `POST /api/v1/seller-orders/{sellerOrderId}/cancel`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body:** `CancelRequest` shape (sellerOrderId, reasonCode, reason) per schema.
- **Preconditions:** Fresh confirmed seller order (not yet shipped).
- **Expected status:** 200/201 (record actual). Stock released; customer-visible order status reflects cancellation.
- **Database verification:** cancellation row with requester SELLER; inventory restored.

## ORDER-API-015 — Admin list orders

- **Method / endpoint:** `GET /api/v1/admin/orders`
- **Role / permission:** `order.read.all`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Expected status:** 200; orders across customers (filters per schema).
- **Authorization:** CUSTOMER/SELLER tokens → 403.

## ORDER-API-016 — Admin get order

- **Method / endpoint:** `GET /api/v1/admin/orders/{orderId}`
- **Role / permission:** `order.read.all`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Expected status:** 200 with full order detail (same shapes as ORDER-API-008 admin variant per schema).
- **Business outcome:** Support can inspect any order.

## ORDER-API-017 — Admin cancellation queue + decide

- **Endpoints:** `GET /api/v1/admin/cancellation-requests`; `POST /api/v1/admin/cancellation-requests/{requestId}/decide`
- **Role / permission:** list `order.read.all`; decide `order.cancel.any` (POST admin rule).
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json` (decide).
- **Request body** (`DecisionRequest`): decision required enum `APPROVE`/`REJECT`, decisionNote max 500:

```json
{ "decision": "APPROVE", "decisionNote": "Customer confirmed by phone" }
```

- **Preconditions:** A cancellation in REQUESTED (ORDER-API-009 or seller cancel).
- **Expected:** list shows the request (`CancellationQueueResponse` fields); APPROVE → status APPROVED, refund flow starts, reservation released if still held; REJECT → order continues.
- **Database verification:** `cancellation_requests.status` + decidedAt; order/seller-order status consistent.

## ORDER-API-018 — Admin return queue + decide

- **Endpoints:** `GET /api/v1/admin/return-requests`; `POST /api/v1/admin/return-requests/{requestId}/decide`
- **Role / permission:** list `order.read.all`; decide `order.cancel.any`.
- **Request body:** `DecisionRequest` as above (`APPROVE`/`REJECT`).
- **Preconditions:** Return requested (ORDER-API-010).
- **Expected:** APPROVE → return progresses (`PICKUP_SCHEDULED` flow per code), refund amount set on `ReturnQueueResponse`; REJECT → item back to normal.
- **Database verification:** `return_requests` status transitions; history rows.

## Internal endpoints (not customer APIs)

- `GET /internal/v1/orders/{orderId}/payment-context` (used by payment verify)
- `GET /internal/v1/orders/seller-orders/{sellerOrderId}` (used by shipping/commission)
- `GET /internal/v1/orders/{orderId}/summary`

Negative: customer JWT without internal token → 401.

## Cleanup

Cancel unpaid test orders to release reservations (or let TTL expire), then follow payment/inventory cleanup. Local DB only: delete test orders/items/history/saga rows in FK order.

## Known limitations

- COD checkout is **NOT IMPLEMENTED** (`PaymentMethod` only `RAZORPAY`).
- No direct order-create API outside checkout; no address change after checkout.
- Replay snapshot status caveat (ORDER-API-002) is contractual: always poll order detail for live status.
- Partial quantity cancellation of a single line is limited to the DTO shapes above; do not assume line-level cancel beyond seller-order scope.
