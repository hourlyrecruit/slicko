# 10 – Shipping APIs (`slicko-shipping`)

Gateway routes:

| Pattern | Service |
|---|---|
| `/api/v1/shipments/**` | `lb://slicko-shipping` |
| `/api/v1/orders/*/tracking` | `lb://slicko-shipping` |
| `/api/v1/admin/shipments/**`, `/api/v1/admin/serviceable-pincodes/**` | `lb://slicko-shipping` |

List endpoints return `PagedResponse`:

```json
{ "data": [ ... ], "meta": { "correlationId": "...", "page": 0, "size": 20,
                              "totalElements": 1, "totalPages": 1 } }
```

Single-resource endpoints return the shared envelope `{ data, meta }`.

## Endpoints

| # | Method | Path | Auth | Notes |
|---|---|---|---|---|
| 1 | GET | `/api/v1/shipments` | SELLER | Own shipments |
| 2 | GET | `/api/v1/shipments/{shipmentId}` | SELLER / ADMIN / SUPER_ADMIN | Owner or admin |
| 3 | POST | `/api/v1/shipments` | SELLER | Create → 201 |
| 4 | PATCH | `/api/v1/shipments/{shipmentId}` | SELLER / ADMIN / SUPER_ADMIN | Carrier update |
| 5 | POST | `/api/v1/shipments/{shipmentId}/dispatch` | SELLER / ADMIN / SUPER_ADMIN | Mark picked up |
| 6 | POST | `/api/v1/shipments/{shipmentId}/tracking` | SELLER / ADMIN / SUPER_ADMIN | Add event |
| 7 | GET | `/api/v1/orders/{orderId}/tracking` | CUSTOMER / SUPPORT / ADMIN / SUPER_ADMIN | Timeline |
| 8 | GET | `/api/v1/admin/shipments` | `order.read.all` | Search |
| 9 | POST | `/api/v1/admin/shipments` | `order.cancel.any` | Platform-arranged |
| 10 | POST | `/api/v1/admin/shipments/{shipmentId}/status` | `order.cancel.any` | Admin transition |
| 11 | POST | `/api/v1/admin/shipments/{shipmentId}/tracking` | `order.cancel.any` | Admin event |
| 12 | GET | `/api/v1/admin/serviceable-pincodes` | `order.read.all` | List |
| 13 | PUT | `/api/v1/admin/serviceable-pincodes/{postalCode}` | `order.cancel.any` | Upsert |

The seller id comes from the seller service using the authenticated user.

## Shipment response

```json
{
  "shipmentId": "ee55...",
  "shipmentNumber": "SHP-2026-000042",
  "orderId": "3c9a...",
  "sellerOrderId": "1a2b...",
  "sellerId": "7b3e...",
  "fulfilmentType": "SELLER_FULFILLED",
  "status": "IN_TRANSIT",
  "carrierName": "BlueDart",
  "carrierCode": "BD",
  "trackingNumber": "BD12345678",
  "trackingUrl": "https://track.bluedart.com/BD12345678",
  "estimatedDeliveryDate": "2026-12-14",
  "shippedAt": "2026-12-11T08:00:00Z",
  "deliveredAt": null,
  "createdAt": "2026-12-10T12:00:00Z"
}
```

`status` ∈ `CREATED`, `PICKED_UP`, `IN_TRANSIT`, `OUT_FOR_DELIVERY`, `DELIVERED`,
`FAILED_DELIVERY`, `RETURN_TO_ORIGIN`, `CANCELLED`.
Null fields are omitted (`@JsonInclude(NON_NULL)`).

Summary row (lists):

```json
{ "shipmentId": "ee55...", "shipmentNumber": "SHP-2026-000042", "orderId": "3c9a...",
  "sellerOrderId": "1a2b...", "sellerId": "7b3e...", "fulfilmentType": "SELLER_FULFILLED",
  "status": "CREATED", "carrierName": "BlueDart", "trackingNumber": "BD12345678",
  "createdAt": "2026-12-10T12:00:00Z" }
```

## 1. Seller shipment list

`GET /api/v1/shipments?status=IN_TRANSIT&page=0&size=20` → `PagedResponse<ShipmentSummaryResponse>`.
Statuses: `200`, `401`, `403`, `422` (size > 100).

## 2. Get shipment

`GET /api/v1/shipments/{shipmentId}` → `200` `{ data: ShipmentResponse, meta }`.
Statuses: `200`, `403` (not the owner), `404`.

## 3. Create shipment

`POST /api/v1/shipments`

```json
{
  "sellerOrderId": "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d",
  "carrierName": "BlueDart",
  "carrierCode": "BD",
  "trackingNumber": "BD12345678",
  "trackingUrl": "https://track.bluedart.com/BD12345678",
  "estimatedDeliveryDate": "2026-12-14"
}
```

| Field | Required | Rules |
|---|---|---|
| sellerOrderId | yes | order must belong to the seller |
| carrierName | yes | 2–80 |
| carrierCode | no | max 40 |
| trackingNumber | no | `^[A-Za-z0-9-]{4,64}$` |
| trackingUrl | no | `^https?://\S+$`, max 512 |
| estimatedDeliveryDate | no | `YYYY-MM-DD` |

Response `201` with the shipment envelope.
Statuses: `201`, `403` (seller not eligible / not owner), `404`, `409`, `422`.

## 4. Update carrier data

`PATCH /api/v1/shipments/{shipmentId}`

```json
{ "carrierName": "Delhivery", "trackingNumber": "DL99887766", "estimatedDeliveryDate": "2026-12-15" }
```

All fields optional; only supplied fields change. A `DELIVERED` or `CANCELLED` shipment cannot
be edited. Response `200` with the envelope. Statuses: `200`, `403`, `404`, `409`, `422`.

## 5. Dispatch

`POST /api/v1/shipments/{shipmentId}/dispatch`

Body optional:

```json
{ "carrierTimestamp": "2026-12-11T08:00:00Z", "location": "Bengaluru Hub" }
```

Response `200`:

```json
{
  "data": {
    "shipmentId": "ee55...",
    "status": "PICKED_UP",
    "event": {
      "eventCode": "PICKED_UP",
      "description": "Shipment picked up",
      "location": "Bengaluru Hub",
      "carrierTimestamp": "2026-12-11T08:00:00Z"
    }
  }
}
```

Statuses: `200`, `403`, `404`, `409`, `422`.

## 6. Add tracking event

`POST /api/v1/shipments/{shipmentId}/tracking`
Header `Idempotency-Key` optional (recommended).

```json
{
  "eventCode": "IN_TRANSIT",
  "description": "Reached Chennai hub",
  "location": "Chennai",
  "carrierTimestamp": "2026-12-12T04:30:00Z"
}
```

`eventCode` ∈ `PICKED_UP`, `IN_TRANSIT`, `OUT_FOR_DELIVERY`, `DELIVERED`, `FAILED_DELIVERY`,
`RETURN_TO_ORIGIN`. `carrierTimestamp` required.

Returns `201` for a new event, `200` when an identical event already exists (idempotent).
Body = `TrackingResultResponse` as above. Statuses: `200/201`, `403`, `404`, `409`, `422`.

## 7. Customer tracking

`GET /api/v1/orders/{orderId}/tracking` → `200`:

```json
{
  "data": {
    "orderId": "3c9a...",
    "shipments": [
      {
        "sellerOrderId": "1a2b...",
        "sellerName": "Priya Textiles",
        "shipmentNumber": "SHP-2026-000042",
        "status": "IN_TRANSIT",
        "carrierName": "BlueDart",
        "trackingNumber": "BD12345678",
        "trackingUrl": "https://track.bluedart.com/BD12345678",
        "estimatedDeliveryDate": "2026-12-14",
        "events": [
          { "eventCode": "IN_TRANSIT", "description": "Reached Chennai hub",
            "location": "Chennai", "occurredAt": "2026-12-12T04:30:00Z" }
        ]
      }
    ],
    "messageKey": null
  }
}
```

Events are newest first. When no shipment exists the service returns `messageKey`
(e.g. `shipping.notCreated`) and an empty list. The customer can read only their own order;
SUPPORT/ADMIN can read any.

Statuses: `200`, `403`, `404`.

## 8–11. Admin shipments

`GET /api/v1/admin/shipments?status=&sellerId=&orderId=&page=0&size=20` → `PagedResponse`.

`POST /api/v1/admin/shipments` body is the same as create-shipment. Creates a
`PLATFORM_ARRANGED` shipment; the fulfilment type is never accepted from the caller. → `201`.

`POST /api/v1/admin/shipments/{shipmentId}/status`

```json
{ "status": "DELIVERED", "carrierTimestamp": "2026-12-14T16:00:00Z",
  "note": "Delivered to recipient", "location": "Bengaluru" }
```

`status` is any `ShipmentStatus`. → `200` `TrackingResultResponse`.
`POST /api/v1/admin/shipments/{shipmentId}/tracking` body is the tracking-event object.

## 12–13. Serviceable pincodes

`GET /api/v1/admin/serviceable-pincodes?serviceable=true&state=Karnataka&page=0&size=20`
→ `PagedResponse<ServiceabilityResponse>`:

```json
{
  "postalCode": "560001",
  "region": "Bengaluru South",
  "state": "Karnataka",
  "serviceable": true,
  "expectedMinDays": 2,
  "expectedMaxDays": 4,
  "updatedAt": "2026-12-10T09:00:00Z"
}
```

`PUT /api/v1/admin/serviceable-pincodes/{postalCode}` body:

```json
{ "region": "Bengaluru South", "state": "Karnataka", "serviceable": true,
  "expectedMinDays": 2, "expectedMaxDays": 4 }
```

`postalCode` in the path. `expectedMinDays`/`expectedMaxDays` 0–30.
Returns `201` when created, `200` when updated.
