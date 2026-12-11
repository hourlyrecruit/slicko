# 10 — Inventory Service Testing

## Service overview

The inventory service owns stock rows, stock movements, adjustments and reservations.
Reservations are created by the order service during checkout (internal API), committed when
payment succeeds, and released on cancellation or expiry. Sellers manage their own stock
through the customer-facing APIs.

- **Port:** 8085. **Base URL (direct):** `http://localhost:8085`
- **Swagger UI:** `http://localhost:8085/swagger-ui/index.html`
- **OpenAPI JSON:** `http://localhost:8085/v3/api-docs`
- **Gateway base:** `http://localhost:8080` (route `/api/v1/inventory/**`; gateway allows SELLER, ADMIN)

## Dependencies

- Postgres (inventory database): `inventory`, `stock_movements`, `inventory_reservations`, `inventory_outbox_events`. Migrations: `V1__init.sql`, `V2__uuid_reservation_contract.sql`, `V3__uuid_product_id.sql`.
- Catalog service: product UUID and SKU must exist. Inventory `productId` is the **catalog UUID**.
- Seller service: seller must exist/be eligible for stock create (internal eligibility call).
- Kafka: reservation/stock events go to the outbox.

## Authentication requirements

Customer-facing stock APIs need a JWT; sellers manage only their own stock (sellerId from token
or ownership checks in service layer). Reservation create/commit/release are **internal**
(`X-Internal-Service-Token` + `X-Caller-Service`), used by the order service. Customers never
call them directly.

## Test accounts and data needed

- Approved seller + ACTIVE catalog product/variant (SKU) — see [05-TEST-DATA-PREPARATION](05-TEST-DATA-PREPARATION.md) Steps 6–7.
- Customer for checkout-driven reservation tests (order file).

### StockResponse shape

`id` (Long), `productId` (UUID), `sellerId` (UUID), `sku`, `totalQuantity`, `reservedQuantity`, `availableQuantity`, `lowStockThreshold`, `lowStock`, `active`, `createdAt`, `updatedAt`.
Invariant after every operation: `available + reserved <= total` for simple flows, and `availableQuantity = totalQuantity - reservedQuantity` for the row.

---

## INVENTORY-API-001 — Create stock (seller)

- **Method / endpoint:** `POST /api/v1/inventory`
- **Role / permission:** SELLER (gateway: SELLER or ADMIN).
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body** (`CreateStockRequest`): productId UUID required; sellerId UUID required; sku required; initialQuantity min 0 required; lowStockThreshold min 0 required:

```json
{ "productId": "<catalog-product-uuid>", "sellerId": "<seller-uuid>", "sku": "STUB-SKU-RED", "initialQuantity": 10, "lowStockThreshold": 2 }
```

- **Preconditions:** Product ACTIVE (or seller-owned variant), seller approved.
- **Expected status:** 201.
- **Expected response:** `StockResponse` with `totalQuantity: 10`, `reservedQuantity: 0`, `availableQuantity: 10`, `id` set. Save `id` (used in movement tests).
- **Database verification:** `inventory` row with the UUID `product_id`; `stock_movements` INITIAL_STOCK/STOCK_IN row.
- **Business outcome:** SKU becomes sellable for checkout up to 10 units.

Negative: duplicate productId+sellerId+sku → 409 (duplicate stock). Negative quantity → 422. Unknown seller → 400/404 (record actual). CUSTOMER token → 403.

## INVENTORY-API-002 — Get stock by inventory ID

- **Method / endpoint:** `GET /api/v1/inventory/{inventoryId}`
- **Role / permission:** Authenticated (seller owner for writes; read per service rules — check schema).
- **Headers:** `Authorization: Bearer <seller-token>`
- **Path variables:** `inventoryId` (Long from INVENTORY-API-001).
- **Expected status:** 200 with `StockResponse`. Unknown ID → 404.

## INVENTORY-API-003 — Get stock by product and seller

- **Method / endpoint:** `GET /api/v1/inventory/product/{productId}/seller/{sellerId}`
- **Role / permission:** Authenticated seller.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Path variables:** `productId` (UUID), `sellerId` (UUID).
- **Expected status:** 200 with the stock row from INVENTORY-API-001. Unknown pair → 404 with a message containing the UUIDs.
- **Business outcome:** Seller can find stock by catalog identity (the UUID contract).

## INVENTORY-API-004 — Public availability check

- **Method / endpoint:** `GET /api/v1/inventory/availability`
- **Role / permission:** Authenticated (also used with seller token in tests).
- **Headers:** `Authorization: Bearer <seller-token>` (or customer token per schema).
- **Query parameters:** `productId` (UUID, required), `sellerId` (UUID, required), `quantity` (min 1, required).
- **Expected status:** 200.
- **Expected response** (`AvailabilityResponse`): `productId`, `sellerId`, `sku`, `requestedQuantity`, `availableQuantity`, `available` (true when available >= requested).
- **Business outcome:** Pre-check before cart/checkout. `available: false` when stock is short — this is still HTTP 200.

Negative: quantity 0 → 422. Unknown product/seller → 404 or `available:false` (record actual).

## INVENTORY-API-005 — Adjust stock (seller)

- **Method / endpoint:** `POST /api/v1/inventory/adjustments`
- **Role / permission:** SELLER owner.
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body** (`AdjustStockRequest`): inventoryId positive required; movementType required (`AdjustmentReasonCode` values: `INITIAL_STOCK`, `PURCHASE_RESTOCK`, `MANUAL_CORRECTION`, `DAMAGED_STOCK`, `LOST_STOCK`, `EXPIRED_STOCK`, `CUSTOMER_RETURN`, `SUPPLIER_RETURN`, `QUALITY_CHECK`, `STOCK_TAKE`, `FRAUD_OR_THEFT` — note: the DTO field name/type per schema; direction is encoded by the reason/movement type in code); quantity positive required; description max 500 required:

```json
{ "inventoryId": 1, "movementType": "PURCHASE_RESTOCK", "quantity": 5, "description": "Restock received" }
```

- **Preconditions:** Stock row exists (INVENTORY-API-001).
- **Expected status:** 201 or 200 (record actual).
- **Expected response:** movement/stock shape per schema; follow with INVENTORY-API-002.
- **Database verification:** `availableQuantity`/`totalQuantity` moved by 5 in the expected direction; `stock_movements` row with the reason.
- **Business outcome:** Manual stock correction works. Overselling adjustments below reserved quantity are rejected (record actual).

Negative: quantity 0 → 422. Adjustment OUT beyond available → 409 `INSUFFICIENT_STOCK` (record actual code). Other seller's inventoryId → 403/404.

## INVENTORY-API-006 — List movements by inventory

- **Method / endpoint:** `GET /api/v1/inventory/movements/inventory/{inventoryId}`
- **Role / permission:** Authenticated seller owner.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Path variables:** `inventoryId` (min 1).
- **Expected status:** 200; `StockMovementResponse` list (`id`, `inventoryId`, `productId`, `sellerId`, `sku`, `quantity`, `referenceId`, `description`, `createdBy`, `createdAt`) includes the initial stock and adjustment movements in time order.
- **Business outcome:** Stock audit trail readable.

## INVENTORY-API-007 — List movements by reference

- **Method / endpoint:** `GET /api/v1/inventory/movements/reference/{referenceId}`
- **Role / permission:** Authenticated seller.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Path variables:** `referenceId` (string; use an order ID after a checkout reservation).
- **Expected status:** 200; movements for that reference. Unknown reference → empty list (record actual).

## Reservation lifecycle (internal — test through checkout, plus direct internal checks)

Reservations are created by order checkout, not by customers. Test the full cycle in
[12-ORDER-SERVICE-TESTING](12-ORDER-SERVICE-TESTING.md). The internal endpoints are:

- `POST /internal/v1/inventory/reservations` — body `ReserveRequest`: `orderId` UUID required, `ttlMinutes` 1–1440 required, `lines[]` (`sellerId`, `sku`, `quantity` positive).
- `POST /internal/v1/inventory/reservations/{reservationId}/commit`
- `POST /internal/v1/inventory/reservations/{reservationId}/release` — body `ReleaseReservationRequest`: `reason` max 500 required.
- `POST /internal/v1/inventory/reservations/by-order/{orderId}/release`
- `GET /internal/v1/inventory/reservations/{reservationId}`
- `GET /internal/v1/inventory/availability` (internal variant)

Reservation statuses (`ReservationStatus`): `RESERVED`, `COMMITTED`, `RELEASED`.
Duplicate reservation for the same order: the saga is idempotent — repeating checkout with the
same `Idempotency-Key` must not reserve twice (see order tests). Direct internal duplicate calls
may return the existing reservation or 409 — record actual behavior if you test them with the
internal token headers from a service-to-service context (for example Postman, not Swagger UI
customer tokens).

Negative (customer-facing proof): call any `/internal/v1/inventory/**` path with a customer JWT
and no internal token → 401. Through the gateway → denied (403/404).

## INVENTORY-API-008 — Insufficient stock at checkout (integration)

Covered end-to-end in order tests: checkout quantity above available → 409 `INSUFFICIENT_STOCK`,
no order row persisted (or FAILED saga compensation), stock unchanged (INVENTORY-API-002 before/after).

## Cleanup

- No stock DELETE API exists (**NOT IMPLEMENTED**). Local cleanup: delete `inventory_reservations`, `stock_movements`, `inventory` rows for the test SKU in the local database only.
- Uncommitted reservations expire by TTL or release on order cancellation (see order file).

## Known limitations

- No seller stock list endpoint (`GET /api/v1/inventory` list) — only by-ID, by-product/seller and availability reads (**NOT IMPLEMENTED**).
- No manual customer-facing reserve/commit/release APIs; reservations are order-driven only.
- The cart calls this internal availability endpoint with `productId`, `sellerId` and `quantity` (see file 11). It now matches the endpoint. A missing stock row is 404, and the cart shows UNKNOWN availability for that line.
- Movements reference product via `inventory_id`; there is no `product_id` column on `stock_movements`.
