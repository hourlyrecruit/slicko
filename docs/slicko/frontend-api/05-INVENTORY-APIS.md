# 05 – Inventory APIs (`slicko-inventory`)

Gateway route: `Path=/api/v1/inventory/**` → `lb://slicko-inventory`.
Gateway access: `ROLE_SELLER` or `ROLE_ADMIN`. Customers cannot call these endpoints.

The public `/api/v1/inventory/**` paths require authentication and return **raw DTOs**, not the
shared envelope (except errors, which use the shared error body).

The internal `/internal/v1/inventory/**` paths return the shared `{ data, meta }` envelope.
The gateway does not route them, so the frontend never calls them. They are documented below
because they drive checkout.

## Important data-type note

`sellerId` and `productId` are UUIDs. `productId` is the catalog product UUID (the `productId`
field the catalog product API returns). Reservations use the documented UUID contract: UUID
order id, UUID seller id, SKU lines and a UUID public reservation id. Seller stock create and
lookup by catalog product work (see sections 1, 3 and 4).

## Endpoints

| # | Method | Path | Auth | Notes |
|---|---|---|---|---|
| 1 | POST | `/api/v1/inventory` | Bearer (SELLER/ADMIN) | Create stock |
| 2 | GET | `/api/v1/inventory/{inventoryId}` | Bearer | By id |
| 3 | GET | `/api/v1/inventory/product/{productId}/seller/{sellerId}` | Bearer | By product + seller |
| 4 | GET | `/api/v1/inventory/availability?productId=&sellerId=&quantity=` | Bearer | Availability check |
| 5 | POST | `/api/v1/inventory/adjustments` | Bearer | Add/reduce stock |
| 6 | GET | `/api/v1/inventory/movements/inventory/{inventoryId}` | Bearer | Movement ledger |
| 7 | GET | `/api/v1/inventory/movements/reference/{referenceId}` | Bearer | Movements by reference |

Internal (not routed by the gateway, do not call from the frontend):

| Method | Path |
|---|---|
| GET | `/internal/v1/inventory/availability` |
| POST | `/internal/v1/inventory/reservations` (header `Idempotency-Key`) |
| POST | `/internal/v1/inventory/reservations/{reservationId}/commit` |
| POST | `/internal/v1/inventory/reservations/{reservationId}/release` |
| POST | `/internal/v1/inventory/reservations/by-order/{orderId}/release` |
| GET | `/internal/v1/inventory/reservations/{reservationId}` |

---

## Stock response

```json
{
  "id": 17,
  "productId": "8a2f1c4e-5b6d-4e7f-9a0b-1c2d3e4f5a6b",
  "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
  "sku": "PRIYA-SAREE-INDIGO-01",
  "totalQuantity": 25,
  "reservedQuantity": 3,
  "availableQuantity": 22,
  "lowStockThreshold": 5,
  "lowStock": false,
  "active": true,
  "createdAt": "2026-12-10T09:00:00",
  "updatedAt": "2026-12-10T09:05:00"
}
```

Timestamps are local date-time without a zone (`LocalDateTime`). Treat them as UTC.

## 1. Create stock

`POST /api/v1/inventory`

```json
{
  "productId": "8a2f1c4e-5b6d-4e7f-9a0b-1c2d3e4f5a6b",
  "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
  "sku": "PRIYA-SAREE-INDIGO-01",
  "initialQuantity": 25,
  "lowStockThreshold": 5
}
```

All fields required. `productId` is the catalog product UUID; `sellerId` is a UUID.
`initialQuantity`, `lowStockThreshold` ≥ 0.
Response `201` with `StockResponse`. Statuses: `201`, `400` (duplicate), `401`, `403`, `422`.

## 2–3. Read stock

`GET /api/v1/inventory/{inventoryId}` → `200` `StockResponse`.
`GET /api/v1/inventory/product/{productId}/seller/{sellerId}` → `200` `StockResponse`.

Statuses: `200`, `401`, `404`.

## 4. Availability

`GET /api/v1/inventory/availability?productId=<UUID>&sellerId=<UUID>&quantity=2` → `200`:

```json
{
  "productId": "8a2f1c4e-5b6d-4e7f-9a0b-1c2d3e4f5a6b",
  "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
  "sku": "PRIYA-SAREE-INDIGO-01",
  "requestedQuantity": 2,
  "availableQuantity": 22,
  "available": true
}
```

All three query parameters required. `productId` and `sellerId` are UUIDs, `quantity` ≥ 1.
Statuses: `200`, `401`, `404`, `422`.

## 5. Adjust stock

`POST /api/v1/inventory/adjustments`

```json
{
  "inventoryId": 17,
  "movementType": "ADJUSTMENT_IN",
  "quantity": 10,
  "reasonCode": "PURCHASE_RESTOCK",
  "description": "Restocked 10 units"
}
```

`movementType` ∈ `STOCK_IN`, `STOCK_OUT`, `RESERVED`, `RELEASED`, `ADJUSTMENT_IN`,
`ADJUSTMENT_OUT`, `RETURN_IN`, `WRITE_OFF`.
`reasonCode` ∈ `INITIAL_STOCK`, `PURCHASE_RESTOCK`, `MANUAL_CORRECTION`, `DAMAGED_STOCK`,
`LOST_STOCK`, `EXPIRED_STOCK`, `CUSTOMER_RETURN`, `SUPPLIER_RETURN`, `QUALITY_CHECK`,
`STOCK_TAKE`, `FRAUD_OR_THEFT`, `OTHER`.
`quantity` > 0, `description` required max 500.

Response `200` with `StockResponse`. Statuses: `200`, `400`, `401`, `404`, `409`, `422`.

## 6–7. Movements

`GET /api/v1/inventory/movements/inventory/{inventoryId}` → `200` raw array:

```json
[
  {
    "id": 118,
    "inventoryId": 17,
    "productId": "8a2f1c4e-5b6d-4e7f-9a0b-1c2d3e4f5a6b",
    "sellerId": "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
    "sku": "PRIYA-SAREE-INDIGO-01",
    "movementType": "ADJUSTMENT_IN",
    "quantity": 10,
    "referenceId": "manual-001",
    "reasonCode": "PURCHASE_RESTOCK",
    "description": "Restocked 10 units",
    "createdBy": 9,
    "createdAt": "2026-12-10T09:05:00"
  }
]
```

`GET /api/v1/inventory/movements/reference/{referenceId}` → same shape filtered by reference.

Statuses: `200`, `401`, `422`.

## Internal reservation contract (final)

The order service sends this request. Inventory accepts it exactly.

```json
{
  "orderId": "<UUID>",
  "ttlMinutes": 15,
  "lines": [ { "sellerId": "<UUID>", "sku": "SKU", "quantity": 1 } ]
}
```

`Idempotency-Key` is a header. The order service sends the checkout saga id. Response `201`,
wrapped in the shared envelope:

```json
{
  "data": {
    "orderId": "<UUID>",
    "status": "RESERVED",
    "expiresAt": "2026-12-10T10:15:00Z",
    "reservations": [
      { "reservationId": "<UUID>", "sku": "SKU", "quantity": 1, "status": "RESERVED" }
    ]
  },
  "meta": { "correlationId": "..." }
}
```

`expiresAt` is an ISO-8601 instant. `ttlMinutes` is 1–1440. `reservations[]` has one entry per
request line, each with its own UUID `reservationId`. A line `status` ∈ `RESERVED`, `COMMITTED`,
`RELEASED`, `EXPIRED`. The top-level `status` is the shared line status, or `MIXED` when the
lines differ.

### Idempotency and conflict rules

| Case | Result |
|---|---|
| Retry with the same `Idempotency-Key` for the same order | `201` with the original lines |
| Same order, different `Idempotency-Key` | `409` `CONFLICT` |
| Key already used for a different order | `422` `VALIDATION_FAILED` |
| No `Idempotency-Key` | A key is generated, so a retry is **not** idempotent |
| SKU or seller has no stock row | `404` `NOT_FOUND` |
| Not enough available quantity | `409` `INSUFFICIENT_STOCK` |

A reserve request is all or nothing. If one line fails, no line is reserved.

### Commit and release one line

- `POST /internal/v1/inventory/reservations/{reservationId}/commit` → `200` envelope with the
  line in `COMMITTED`. Inventory decreases `totalQuantity` and `reservedQuantity`.
- `POST /internal/v1/inventory/reservations/{reservationId}/release` with
  `{ "reason": "..." }` → `200` envelope with the line in `RELEASED`. Inventory moves the
  quantity back to available.

Both calls are safe to repeat for the same final state: a committed line committed again, or a
released line released again, returns the current line. A line that is expired or in the other
final state returns `409` `INVALID_STATE_TRANSITION`.

### Release every line of an order (compensation)

`POST /internal/v1/inventory/reservations/by-order/{orderId}/release`

```json
{ "reason": "CHECKOUT_COMPENSATION" }
```

This releases every `RESERVED` line of the order, including lines the caller does not know.
The order service uses it when the reserve response was lost or could not be read. The call is
idempotent. When the order has no active line, it returns `200` with an empty list:

```json
{
  "data": {
    "orderId": "<UUID>",
    "status": "NONE",
    "expiresAt": null,
    "reservations": []
  },
  "meta": { "correlationId": "..." }
}
```

A `200` with `status: "NONE"` is a success, not an error. Committed lines are not released; the
order must refund those through the payment service.

### Expiry

A `RESERVED` line that passes `expiresAt` is released by a scheduled sweeper. A commit after
`expiresAt` returns `409` `INVALID_STATE_TRANSITION`. The order must not rely on the sweeper for
fast compensation; it calls release-by-order first.

See `slicko-inventory/src/test/java/com/slicko/inventory/service/ReservationServiceTest.java`.

Verified live in stub checkout (2026-12-11): reserve, commit, and stock counts after
confirmation were observed against the running order and inventory services.

## Remaining id gap

Seller stock create and lookup use the catalog product UUID (`productId` in `POST
/api/v1/inventory`, `GET /api/v1/inventory/product/{productId}/seller/{sellerId}` and the
availability endpoints). There is still no seller stock list endpoint, so screens read stock by
`inventoryId` or by product + seller. Cart validation also expects a different availability
response shape than the service returns.
