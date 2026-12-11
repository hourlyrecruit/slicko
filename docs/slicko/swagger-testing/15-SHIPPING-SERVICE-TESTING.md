# 15 — Shipping Service Testing

## Service overview

The shipping service owns shipments, carrier assignment, tracking events, delivery status
history and serviceable pincodes. Fulfilment is seller-arranged only (`SELLER_FULFILLED`):
the seller creates the shipment, assigns a carrier and adds tracking events. Platform-arranged
shipping is **NOT IMPLEMENTED**.

- **Port:** 8090. **Base URL (direct):** `http://localhost:8090`
- **Swagger UI:** `http://localhost:8090/swagger-ui/index.html`
- **OpenAPI JSON:** `http://localhost:8090/v3/api-docs`
- **Gateway base:** `http://localhost:8080` (routes `/api/v1/shipments/**`, `/api/v1/orders/*/tracking`, `/api/v1/admin/shipments/**`, `/api/v1/admin/serviceable-pincodes/**`)

## Dependencies

- Postgres (shipping database): `shipments`, `shipment_tracking`, `delivery_status_history`, `serviceable_pincodes`, `processed_events`, `outbox_events`. Migrations: `V1__init.sql`, `V2__align_schema_with_service_document.sql`.
- Order service internal: seller-order lookup (`GET /internal/v1/shipments/by-seller-order/{id}` is shipping-side; shipping reads order context internally).
- Seller order must be `CONFIRMED` (error `SELLER_ORDER_NOT_CONFIRMED` otherwise).

## Authentication and roles

- Seller shipment endpoints: `hasRole('SELLER')` for create/list; read/update/dispatch allow SELLER, ADMIN, SUPER_ADMIN.
- Tracking create: SELLER, ADMIN, SUPER_ADMIN.
- Customer tracking: CUSTOMER, SUPPORT, ADMIN, SUPER_ADMIN (owner check in service).
- Admin shipments: list `order.read.all`; create/status/tracking `order.cancel.any`.
- Serviceability list: `order.read.all`; upsert: `order.cancel.any`.

## Statuses (from code)

`ShipmentStatus`: `CREATED`, `PICKED_UP`, `IN_TRANSIT`, `OUT_FOR_DELIVERY`, `DELIVERED`, `FAILED_DELIVERY`, `RETURN_TO_ORIGIN`, `CANCELLED`.
`TrackingEventCode`: `PICKED_UP`, `IN_TRANSIT`, `OUT_FOR_DELIVERY`, `DELIVERED`, `FAILED_DELIVERY`, `RETURN_TO_ORIGIN`.
Error codes (shipping-specific): `FULFILMENT_MODE_NOT_PERMITTED`, `SELLER_ORDER_NOT_CONFIRMED`, `SHIPMENT_ALREADY_EXISTS`, `SELLER_ORDER_NOT_FOUND`, `SHIPMENT_CLOSED`, `TRACKING_REQUIRED`, `INVALID_STATE_TRANSITION`, `VERSION_CONFLICT`, `NOT_FOUND`, `FORBIDDEN`, `UPSTREAM_UNAVAILABLE`, `VALIDATION_FAILED`.

## Test data needed

Confirmed seller order (full chain). Admin token for admin endpoints. Customer token (order owner).

---

## SHIPPING-API-001 — Create shipment (seller)

- **Method / endpoint:** `POST /api/v1/shipments`
- **Role / permission:** `SELLER` (owner of the seller order).
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body** (`CreateShipmentRequest`): sellerOrderId required UUID; carrierName required 2–80; carrierCode max 40; trackingNumber pattern `^[A-Za-z0-9-]{4,64}$`; trackingUrl pattern `^https?://\S+$` max 512; estimatedDeliveryDate optional date:

```json
{
  "sellerOrderId": "<seller-order-uuid>",
  "carrierName": "TestPack Logistics",
  "carrierCode": "TPL",
  "trackingNumber": "TPL-123456",
  "trackingUrl": "https://track.testpack.example/TPL-123456",
  "estimatedDeliveryDate": "2026-12-15"
}
```

- **Preconditions:** Seller order CONFIRMED and owned by this seller; no shipment yet for it.
- **Expected status:** 201 or 200 (record actual).
- **Expected response** (`ShipmentResponse`): `shipmentId`, `shipmentNumber`, `orderId`, `sellerOrderId`, `sellerId`, `fulfilmentType: SELLER_FULFILLED`, `status: CREATED`, carrier fields, `createdAt`.
- **Database verification:** `shipments` row CREATED; `delivery_status_history` CREATED row.
- **Business outcome:** Shipment exists and awaits dispatch.

Negative: unconfirmed seller order → 409 `SELLER_ORDER_NOT_CONFIRMED`. Second shipment for same seller order → 409 `SHIPMENT_ALREADY_EXISTS`. CUSTOMER token → 403. Bad trackingNumber → 422.

## SHIPPING-API-002 — List my shipments (seller)

- **Method / endpoint:** `GET /api/v1/shipments`
- **Role / permission:** `SELLER`.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Expected status:** 200; `PagedResponse` (`data[]` of `ShipmentSummaryResponse`, `meta` with correlationId/page/size/totalElements/totalPages) containing SHIPPING-API-001. Other sellers' shipments invisible.

## SHIPPING-API-003 — Get shipment (seller/admin)

- **Method / endpoint:** `GET /api/v1/shipments/{shipmentId}`
- **Role / permission:** SELLER, ADMIN, SUPER_ADMIN.
- **Headers:** `Authorization: Bearer <seller-token>`
- **Expected status:** 200 with full `ShipmentResponse`. Other seller → 403/404 (record actual). Unknown UUID → 404.

## SHIPPING-API-004 — Update carrier details (seller/admin)

- **Method / endpoint:** `PATCH /api/v1/shipments/{shipmentId}`
- **Role / permission:** SELLER, ADMIN, SUPER_ADMIN.
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body** (`CarrierUpdateRequest`): all optional, same patterns as create:

```json
{ "carrierName": "TestPack Express", "trackingNumber": "TPL-987654" }
```

- **Preconditions:** Shipment CREATED (not delivered/cancelled).
- **Expected status:** 200 with updated `ShipmentResponse`.
- **Database verification:** carrier fields updated; status unchanged.
- **Business outcome:** Carrier correction before dispatch.

Negative: closed shipment (DELIVERED/CANCELLED) → 409 `SHIPMENT_CLOSED` (record actual). Bad tracking URL → 422.

## SHIPPING-API-005 — Dispatch shipment (seller)

- **Method / endpoint:** `POST /api/v1/shipments/{shipmentId}/dispatch`
- **Role / permission:** `SELLER` (owner).
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body** (`DispatchRequest`): carrierTimestamp optional instant; location max 160 optional:

```json
{ "carrierTimestamp": "2026-12-11T10:00:00Z", "location": "Pune Hub" }
```

- **Preconditions:** SHIPPING-API-001 done.
- **Expected status:** 200.
- **Expected response:** status moves to `PICKED_UP` (record actual) with `shippedAt` set.
- **Database verification:** `shipments.status` updated; history row added.
- **Business outcome:** Parcel handed to carrier. Dispatch twice → 409 (record actual).

## SHIPPING-API-006 — Add tracking event (seller/admin)

- **Method / endpoint:** `POST /api/v1/shipments/{shipmentId}/tracking`
- **Role / permission:** SELLER, ADMIN, SUPER_ADMIN.
- **Headers:** `Authorization: Bearer <seller-token>`, `Content-Type: application/json`
- **Request body** (`TrackingEventRequest`): eventCode required enum; description max 255; location max 160; carrierTimestamp required instant:

```json
{ "eventCode": "IN_TRANSIT", "description": "Departed Pune Hub", "location": "Pune", "carrierTimestamp": "2026-12-11T18:00:00Z" }
```

- **Preconditions:** SHIPPING-API-005 done.
- **Expected status:** 201 or 200 (record actual).
- **Expected response** (`TrackingResultResponse`): `shipmentId`, `status` (new shipment status), `event` (`TrackingEventResponse`).
- **Database verification:** `shipment_tracking` row; `shipments.status` = `IN_TRANSIT`; history row.
- **Business outcome:** Timeline advances. Add OUT_FOR_DELIVERY the same way.

Negative: event before dispatch → 409 (record actual). Out-of-order timestamp → 409/422 (record actual). Missing carrierTimestamp → 422.

## SHIPPING-API-007 — Deliver shipment (seller/admin)

- **Method / endpoint:** `POST /api/v1/shipments/{shipmentId}/tracking` with `eventCode: "DELIVERED"`.
- **Preconditions:** OUT_FOR_DELIVERY state.
- **Expected:** 200/201; status `DELIVERED`, `deliveredAt` set. Further tracking events → 409 `SHIPMENT_CLOSED`.
- **Business outcome:** Lifecycle completes. Commission delivery eligibility (COMMISSION-API-012 real path) keyes off this state — verify order/seller-order status also advanced.

Failure variant: `FAILED_DELIVERY` then `RETURN_TO_ORIGIN` events on a second shipment — record statuses and final state.

## SHIPPING-API-008 — Customer tracking timeline

- **Method / endpoint:** `GET /api/v1/orders/{orderId}/tracking`
- **Role / permission:** CUSTOMER, SUPPORT, ADMIN, SUPER_ADMIN (owner check for customers).
- **Headers:** `Authorization: Bearer <customer-A-token>`
- **Path variables:** `orderId` (parent order UUID).
- **Preconditions:** Order has a shipment (SHIPPING-API-001+).
- **Expected status:** 200.
- **Expected response** (`TrackingTimelineResponse`): `orderId`, `shipments[]` (`sellerOrderId`, `sellerName`, `shipmentNumber`, `status`, tracking events per schema), `messageKey`.
- **Business outcome:** Customer sees per-seller shipment timelines under one order.

Authorization: Customer B → 403/404. SELLER token → 403 (role list excludes SELLER).

## SHIPPING-API-009 — Admin list shipments

- **Method / endpoint:** `GET /api/v1/admin/shipments`
- **Role / permission:** `order.read.all`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Expected status:** 200 paged list across sellers/statuses (filters per schema).
- **Authorization:** CUSTOMER/SELLER → 403.

## SHIPPING-API-010 — Admin create shipment

- **Method / endpoint:** `POST /api/v1/admin/shipments`
- **Role / permission:** `order.cancel.any`.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body:** `CreateShipmentRequest` shape (admin variant per schema).
- **Preconditions:** Confirmed seller order without shipment, of `SELLER_FULFILLED` type.
- **Expected:** 403 `FULFILMENT_MODE_NOT_PERMITTED` ('Seller-fulfilled orders are shipped by the seller'). The seller must create the shipment (SHIPPING-API-001); an admin cannot create it. This matches the SELLER_FULFILLED-only rule in the Service overview; the old 201/200 expectation was wrong (verified 2026-12-11).
- **Business outcome:** The wrong party is refused. The API does not create a shipment.

## SHIPPING-API-011 — Admin set shipment status

- **Method / endpoint:** `POST /api/v1/admin/shipments/{shipmentId}/status`
- **Role / permission:** `order.cancel.any`.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Request body** (`AdminStatusRequest`): status required (`ShipmentStatus`); carrierTimestamp optional; note max 255; location max 160:

```json
{ "status": "IN_TRANSIT", "note": "Carrier delay at hub", "location": "Nagpur" }
```

- **Expected:** 200; status updated with history row. Invalid transition (DELIVERED → IN_TRANSIT) → 409 (record actual).

## SHIPPING-API-012 — Admin add tracking event

- **Method / endpoint:** `POST /api/v1/admin/shipments/{shipmentId}/tracking`
- **Role / permission:** `order.cancel.any`.
- **Request body:** `TrackingEventRequest` shape as SHIPPING-API-006.
- **Expected:** 200/201 (record actual); same state rules as seller tracking.

## SHIPPING-API-013 — List serviceable pincodes (admin)

- **Method / endpoint:** `GET /api/v1/admin/serviceable-pincodes`
- **Role / permission:** `order.read.all`.
- **Headers:** `Authorization: Bearer <admin-token>`
- **Query parameters:** `serviceable` boolean optional, `state` optional, `page`/`size` defaults 0/20.
- **Expected status:** 200 paged `ServiceabilityResponse` list (`postalCode`, `region`, `state`, `serviceable`, `expectedMinDays`, `expectedMaxDays`, `updatedAt`).

## SHIPPING-API-014 — Upsert serviceable pincode (admin)

- **Method / endpoint:** `PUT /api/v1/admin/serviceable-pincodes/{postalCode}`
- **Role / permission:** `order.cancel.any`.
- **Headers:** `Authorization: Bearer <admin-token>`, `Content-Type: application/json`
- **Path variables:** `postalCode` (for example `411001`).
- **Request body** (`ServiceabilityRequest`): region max 80; state max 80; serviceable boolean; expectedMinDays/expectedMaxDays 0–30:

```json
{ "region": "West", "state": "Maharashtra", "serviceable": true, "expectedMinDays": 2, "expectedMaxDays": 4 }
```

- **Expected status:** 200 with `ServiceabilityResponse` (create-or-update: call twice with different days and confirm one row).
- **Database verification:** `serviceable_pincodes` one row per postalCode, updated in place.
- **Business outcome:** Delivery coverage configured. Note: checkout does not currently gate on this table per known code — do not assume checkout blocks unserviceable pincodes; if you test that, record the actual behavior.

Negative: expectedMaxDays 31 → 422. CUSTOMER → 403.

## Internal endpoints (not customer APIs)

- `GET /internal/v1/shipments/by-seller-order/{sellerOrderId}` — used by order service.

Negative: customer JWT without internal token → 401.

## Cleanup

Cancel/close test shipments via status flow or delete local rows (`shipment_tracking`, `delivery_status_history`, `shipments`) in FK order. Remove test pincodes by upserting `serviceable: false` (no DELETE API).

## Known limitations

- Platform-arranged shipping and carrier rate/pincode-based carrier rules: **NOT IMPLEMENTED** (only `SELLER_FULFILLED`).
- No carrier webhook endpoint is exposed to customers in the tested controllers (a permit-all matcher for `/api/v1/shipments/carrier-webhook` exists in SecurityConfig, but no controller was found for it — mark carrier-webhook tests **NOT IMPLEMENTED** until a controller exists).
- No shipment cancel-by-seller endpoint in seller controller (**NOT IMPLEMENTED** as a dedicated API; admin status can cancel — record actual).
- One shipment per seller order (duplicate guard) — split shipments are not supported.
