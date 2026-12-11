# 07 – Order and Checkout APIs (`slicko-order`)

Gateway routes:

| Pattern | Service | Notes |
|---|---|---|
| `/api/v1/checkout`, `/api/v1/checkout/**` | `lb://slicko-order` | Rate limited, CUSTOMER |
| `/api/v1/orders/**` | `lb://slicko-order` | CUSTOMER |
| `/api/v1/seller-orders/**` | `lb://slicko-order` | SELLER |
| `/api/v1/admin/orders/**`, `/api/v1/admin/cancellation-requests/**`, `/api/v1/admin/return-requests/**` | `lb://slicko-order` | Admin permissions |

Service security: `POST /checkout` and `/orders/**` require `ROLE_CUSTOMER`;
`/seller-orders/**` requires `ROLE_SELLER`; admin GET requires `order.read.all`, admin POST
requires `order.cancel.any`.

## Endpoints

| # | Method | Path | Auth | Notes |
|---|---|---|---|---|
| 1 | POST | `/api/v1/checkout` | CUSTOMER | Needs `Idempotency-Key` → 201 |
| 2 | GET | `/api/v1/orders` | CUSTOMER | Raw `Page` |
| 3 | GET | `/api/v1/orders/{orderId}` | CUSTOMER | Own order |
| 4 | POST | `/api/v1/orders/{orderId}/cancel` | CUSTOMER | → 202 |
| 5 | POST | `/api/v1/orders/{orderId}/returns` | CUSTOMER | → 201 |
| 6 | GET | `/api/v1/seller-orders` | SELLER | Raw `Page` |
| 7 | GET | `/api/v1/seller-orders/{sellerOrderId}` | SELLER | Own |
| 8 | PATCH | `/api/v1/seller-orders/{sellerOrderId}/status` | SELLER | Transition |
| 9 | POST | `/api/v1/seller-orders/{sellerOrderId}/cancel` | SELLER | → 202 |
| 10 | GET | `/api/v1/admin/orders` | `order.read.all` | Raw `Page` |
| 11 | GET | `/api/v1/admin/orders/{orderId}` | `order.read.all` | Envelope |
| 12 | GET | `/api/v1/admin/cancellation-requests` | `order.read.all` | Raw `Page` |
| 13 | POST | `/api/v1/admin/cancellation-requests/{requestId}/decide` | `order.cancel.any` | Envelope |
| 14 | GET | `/api/v1/admin/return-requests` | `order.read.all` | Raw `Page` |
| 15 | POST | `/api/v1/admin/return-requests/{requestId}/decide` | `order.cancel.any` | Envelope |

---

## 1. Checkout

`POST /api/v1/checkout` — CUSTOMER.
Headers: `Authorization`, `Content-Type`, **`Idempotency-Key`** (required, 1–128 chars).

```json
{
  "addressId": "aa11bb22-cc33-4d44-8e55-ff6677889900",
  "lines": [
    { "sku": "PRIYA-SAREE-INDIGO-01", "quantity": 1, "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55" }
  ],
  "paymentMethod": "RAZORPAY"
}
```

| Field | Type | Required | Rules |
|---|---|---|---|
| addressId | UUID | yes | address that belongs to the customer |
| lines | array | yes | 1–50 lines |
| lines[].sku | string | yes | catalog SKU |
| lines[].quantity | int | yes | 1–10 |
| lines[].sellerId | UUID | yes | must match the catalog listing |
| paymentMethod | enum | yes | only `RAZORPAY` |

The service re-prices every line from catalog, checks seller eligibility, snapshots the address,
reserves inventory, then creates the Razorpay order through the payment service.

Response `201`:

```json
{
  "data": {
    "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "orderNumber": "ORD-2026-3C9A8B7D2E1F",
    "status": "PAYMENT_PENDING",
    "currency": "INR",
    "amountPaise": 262395,
    "reservationExpiresAt": "2026-12-10T10:15:00Z",
    "payment": {
      "paymentId": "9f8e7d6c-5b4a-4392-8170-6f5e4d3c2b1a",
      "gateway": "RAZORPAY",
      "gatewayOrderId": "order_Nq1AbC2dEf3",
      "amountPaise": 262395,
      "currency": "INR",
      "checkoutKey": "rzp_test_XXXXXXXX"
    },
    "sellerOrders": [
      {
        "sellerOrderId": "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d",
        "sellerOrderNumber": "SO-2026-000012-A",
        "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
        "sellerName": "Priya Textiles",
        "fulfilmentType": "SELLER_FULFILLED",
        "status": "CREATED",
        "totalPaise": 262395
      }
    ]
  },
  "meta": { "correlationId": "..." }
}
```

Send the same `Idempotency-Key` to retry safely. A replay returns the stored response.

The stored `201` is kept for 24 hours. The scope is the customer and `POST /api/v1/checkout`.
So the same key from a different customer does not collide.

A replay returns the **original snapshot**, not the current order. The first `201` says
`status: "PAYMENT_PENDING"`. A replay still says `PAYMENT_PENDING`, even after the order moves
to `CONFIRMED`. Do not read the current status from a replay.

```ts
const replay = await checkout(payload, sameKey);
// replay.data.status is still "PAYMENT_PENDING".
// Read the live status here:
const live = await http.get(`/api/v1/orders/${replay.data.orderId}`);
```

Use `replay.data.orderId`, `replay.data.payment.paymentId`, and `replay.data.payment.gatewayOrderId`
if a retry loses the first response. Use `GET /api/v1/orders/{orderId}` for the live status.

Failed attempts are stored too. If a checkout fails after the order is written (for example
the payment step returns 503), the saga cancels the order and the failure is stored under
the key. A retry with the same key and the same body returns the same error and creates
no second order. To try again after fixing the cause (for example payment credentials),
send a **new** `Idempotency-Key`. The same key with a different body returns `409 CONFLICT`:
"Idempotency key was already used with a different request".

Statuses: `201`, `401`, `403`, `409`, `422`, `503` (catalog/seller/address/payment down),
`500` (downstream contract failure).

This flow is verified live end to end: checkout `201 PAYMENT_PENDING` → payment verify
`200 CAPTURED` → order `CONFIRMED`. A duplicate checkout with the same key creates no
second order. See file 08 for the payment step.

**Note:** the inventory reservation contract accepts this order's UUID request and addresses
each line by a UUID reservation id.

### Confirmed flow (live)

1. Register/login → customer token.
2. `POST /api/v1/checkout` with `Idempotency-Key` → `201`, `data.status = "PAYMENT_PENDING"`.
   Read `data.orderId` and `data.payment` (`paymentId`, `gatewayOrderId`, `checkoutKey`,
   `amountPaise`, `currency`).
3. Open the gateway checkout.
4. `POST /api/v1/payments/{paymentId}/verify` → `200`, `status = "CAPTURED"`.
5. Poll `GET /api/v1/orders/{orderId}` until `status = "CONFIRMED"`. Do not poll the
   checkout replay for this status (see the snapshot note above).
6. If the checkout call times out and you lose the response, retry the same body with the
   same `Idempotency-Key`. You get the original `201` snapshot back and no second order.

### Reservation timeout and compensation

The order service calls inventory with a 1 s connect timeout and a 5 s read timeout. Each
checkout step can fail in three ways: a clear error, a timeout, or a body it cannot read. The
order handles all three the same way.

1. On a clear error, the saga stops and compensates. It releases the order's inventory and
   cancels the order.
2. On a timeout or an unreadable reserve response, the reserve may have committed without the
   order knowing the reservation ids. The order therefore calls
   `POST /internal/v1/inventory/reservations/by-order/{orderId}/release` with reason
   `CHECKOUT_RESERVE_AMBIGUOUS`, then compensates and cancels the order.
3. On later-step failure (payment, for example), compensation releases inventory by the same
   order-level call with reason `CHECKOUT_COMPENSATION`, not by stored reservation ids.

Release-by-order is idempotent and covers reservations the order never saw. If that call also
fails, the order logs the failure and the inventory expiry sweeper releases the lines at
`expiresAt`.

What the frontend sees: a failed checkout returns an error, not a `201`. The order is cancelled
and its pending seller orders are cancelled with it. The failure is stored under the
`Idempotency-Key`, so a retry with the same key returns the same error and creates no second
order. Read the order status, fix the cause, then retry with a new key.

For a successful retry, remember the snapshot rule: the replay returns the first `201` body.
Its `status` stays `PAYMENT_PENDING` even when the live order is `CONFIRMED`.

## Order statuses

`OrderStatus` ∈ `PENDING`, `INVENTORY_RESERVED`, `PAYMENT_PENDING`, `CONFIRMED`,
`PARTIALLY_FULFILLED`, `COMPLETED`, `CANCELLED`, `REFUND_PENDING`, `REFUNDED`.

`SellerOrderStatus` ∈ `CREATED`, `CONFIRMED`, `PROCESSING`, `PACKED`, `SHIPPED`,
`OUT_FOR_DELIVERY`, `DELIVERED`, `CANCELLED`, `RETURN_REQUESTED`, `RETURNED`,
`REFUND_PENDING`, `REFUNDED`.

## 2. Customer order list

`GET /api/v1/orders?status=CONFIRMED&page=0&size=20`

**Response shape: raw Spring `Page`, no envelope.**

```json
{
  "content": [
    {
      "orderId": "3c9a...",
      "orderNumber": "ORD-2026-3C9A8B7D2E1F",
      "status": "CONFIRMED",
      "grandTotalPaise": 262395,
      "currency": "INR",
      "placedAt": "2026-12-10T09:00:00Z"
    }
  ],
  "pageable": { "pageNumber": 0, "pageSize": 20 },
  "totalElements": 1,
  "totalPages": 1,
  "number": 0,
  "size": 20,
  "first": true,
  "last": true,
  "empty": false
}
```

`size` is clamped to 100. Statuses: `200`, `401`, `403`.

## 3. Customer order detail

`GET /api/v1/orders/{orderId}` → `200`:

```json
{
  "data": {
    "orderId": "3c9a...",
    "orderNumber": "ORD-2026-3C9A8B7D2E1F",
    "status": "CONFIRMED",
    "placedAt": "2026-12-10T09:00:00Z",
    "confirmedAt": "2026-12-10T09:02:00Z",
    "currency": "INR",
    "amounts": {
      "subtotalPaise": 249900,
      "discountPaise": 0,
      "taxPaise": 12495,
      "shippingPaise": 0,
      "grandTotalPaise": 262395
    },
    "shippingAddress": {
      "addressId": "aa11...", "recipientName": "Priya Sharma", "line1": "12 MG Road",
      "city": "Bengaluru", "state": "Karnataka", "postalCode": "560001", "countryCode": "IN"
    },
    "sellerOrders": [
      {
        "sellerOrderId": "1a2b...",
        "sellerName": "Priya Textiles",
        "status": "SHIPPED",
        "fulfilmentType": "SELLER_FULFILLED",
        "shipment": null,
        "items": [
          {
            "orderItemId": "77aa...",
            "sku": "PRIYA-SAREE-INDIGO-01",
            "productName": "Indigo Handloom Saree",
            "variantName": "Indigo / Free Size",
            "quantity": 1,
            "unitPricePaise": 249900,
            "status": "ORDERED"
          }
        ],
        "totalPaise": 262395
      }
    ]
  },
  "meta": { "correlationId": "..." }
}
```

`shippingAddress` and `shipment` are stored JSON snapshots. Treat them as read-only objects and
guard against nulls. Statuses: `200`, `401`, `404` (not your order).

## 4. Cancel order

`POST /api/v1/orders/{orderId}/cancel`

```json
{
  "scope": "SELLER_ORDER",
  "sellerOrderId": "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d",
  "reasonCode": "CHANGED_MIND",
  "reason": "Ordered the wrong size"
}
```

`scope` ∈ `ORDER`, `SELLER_ORDER`, `ITEM`. For `SELLER_ORDER`, `sellerOrderId` is required.
Only seller orders in `CREATED`, `CONFIRMED` or `PROCESSING` can be cancelled.

Response `202`:

```json
{
  "data": {
    "cancellationRequestId": "bb22...",
    "status": "APPROVED",
    "cancelledSellerOrderId": "1a2b...",
    "refundAmountPaise": 262395,
    "refundStatus": "INITIATED"
  },
  "meta": { "correlationId": "..." }
}
```

Statuses: `202`, `401`, `404`, `409`, `422`.

## 5. Request a return

`POST /api/v1/orders/{orderId}/returns`

```json
{
  "orderItemId": "77aa...",
  "quantity": 1,
  "reasonCode": "DAMAGED",
  "reason": "Fabric torn"
}
```

The item must belong to the order, must be delivered, quantity cannot exceed the ordered
quantity, and no open return may exist.

Response `201`:

```json
{
  "data": {
    "returnRequestId": "cc33...",
    "orderId": "3c9a...",
    "sellerOrderId": "1a2b...",
    "orderItemId": "77aa...",
    "quantity": 1,
    "status": "REQUESTED",
    "refundAmountPaise": null,
    "createdAt": "2026-12-10T12:00:00Z"
  }
}
```

`ReturnStatus` ∈ `REQUESTED`, `APPROVED`, `REJECTED`, `PICKUP_SCHEDULED`, `RECEIVED`,
`COMPLETED`. Statuses: `201`, `404`, `409`, `422`.

## 6–9. Seller orders

`GET /api/v1/seller-orders?status=CONFIRMED&page=0&size=20` → **raw `Page<SellerOrderResponse>`**.

The seller id is resolved from the authenticated user through the seller service. The JWT has no
`sellerId` claim.

`SellerOrderResponse`:

```json
{
  "sellerOrderId": "1a2b...",
  "sellerOrderNumber": "SO-2026-000012-A",
  "orderId": "3c9a...",
  "sellerId": "7b3e...",
  "sellerName": "Priya Textiles",
  "fulfilmentType": "SELLER_FULFILLED",
  "status": "PROCESSING",
  "subtotalPaise": 249900,
  "discountPaise": 0,
  "taxPaise": 12495,
  "shippingPaise": 0,
  "totalPaise": 262395,
  "createdAt": "2026-12-10T09:00:00Z",
  "items": [
    {
      "orderItemId": "77aa...",
      "sku": "PRIYA-SAREE-INDIGO-01",
      "productName": "Indigo Handloom Saree",
      "variantName": "Indigo / Free Size",
      "quantity": 1,
      "unitPricePaise": 249900,
      "status": "ORDERED"
    }
  ]
}
```

`GET /{sellerOrderId}` returns `{ data: SellerOrderResponse, meta }`.

`PATCH /{sellerOrderId}/status`:

```json
{ "status": "PACKED", "note": "Packed for pickup" }
```

Allowed transitions: `CONFIRMED→PROCESSING`, `PROCESSING→PACKED`, `PACKED→SHIPPED`,
`SHIPPED→OUT_FOR_DELIVERY`, `SHIPPED|OUT_FOR_DELIVERY→DELIVERED`. Anything else returns `409`.

`POST /{sellerOrderId}/cancel` → `202` with no body. Allowed from `CONFIRMED` or `PROCESSING`.

Statuses: `200/202`, `401`, `403`, `404`, `409`, `422`.

## 10–15. Admin order management

`GET /api/v1/admin/orders?status=&page=0&size=20` → **raw `Page<OrderSummaryResponse>`**.
`GET /api/v1/admin/orders/{orderId}` → envelope with `OrderDetailResponse`.

`GET /api/v1/admin/cancellation-requests?status=REQUESTED&page=0&size=20` → **raw `Page`**:

```json
{
  "content": [
    {
      "cancellationRequestId": "bb22...",
      "orderId": "3c9a...",
      "sellerOrderId": null,
      "requestedByAuthUserId": "3c9a...",
      "requesterRole": "CUSTOMER",
      "scope": "ORDER",
      "reasonCode": "CHANGED_MIND",
      "reason": "...",
      "status": "REQUESTED",
      "refundAmountPaise": 262395,
      "createdAt": "2026-12-10T12:00:00Z",
      "decidedAt": null
    }
  ],
  "totalElements": 1
}
```

`POST /api/v1/admin/cancellation-requests/{requestId}/decide`:

```json
{ "decision": "APPROVE", "decisionNote": "Approved by support" }
```

`decision` ∈ `APPROVE`, `REJECT`. → `200` with envelope.

`GET /api/v1/admin/return-requests?status=REQUESTED&page=0&size=20` → **raw `Page`**.
`POST /api/v1/admin/return-requests/{requestId}/decide` body same decision object → `200`.

Statuses: `200`, `401`, `403`, `404`, `409`, `422`.

## Event flow

Order writes an outbox row in the same transaction and publishes `slicko.order.order.v1`
events (`ORDER_CREATED`, `ORDER_CONFIRMED`, `ORDER_CANCELLED`, `SELLER_ORDER_CONFIRMED`,
`SELLER_ORDER_STATUS_CHANGED`). Payment consumes order events; shipping and commission consume
order/seller-order events.
