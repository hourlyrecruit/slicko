# Shipping & Delivery Service

**Service:** `shipping-service` · **Database:** `shipping_db` · **Port (local):** 8090

**Purpose:** turn a confirmed seller order into a physical shipment, record who is carrying it and where it is, and publish delivery outcomes that the order and commission services depend on.

**Related:** [order-service](order-service.md) · [seller-service](seller-service.md) · [seller portal](../05-FRONTEND/seller-portal.md) · [customer portal](../05-FRONTEND/customer-portal.md)

## Table of contents

1. [Service overview](#1-service-overview)
2. [Functional requirements](#2-functional-requirements)
3. [Internal module structure](#3-internal-module-structure)
4. [Database design](#4-database-design)
5. [Entity relationship diagram](#5-entity-relationship-diagram)
6. [API documentation](#6-api-documentation)
7. [Kafka events](#7-kafka-events)
8. [Service communication](#8-service-communication)
9. [Security](#9-security)
10. [Business workflows and state transitions](#10-business-workflows-and-state-transitions)
11. [Testing strategy](#11-testing-strategy)

---

## 1. Service overview

### 1.1 Business purpose

Support the hybrid fulfilment model: some sellers ship their own orders, the platform arranges others. Either way, the customer sees a tracking status per seller order, and the order and commission services learn when goods actually left and arrived.

### 1.2 Responsibilities

| Responsibility | Detail |
|---|---|
| Shipment creation | One shipment per seller order per dispatch, with a fulfilment type |
| Hybrid operations | Seller-fulfilled entry by the owning seller; platform-arranged entry by operations |
| Carrier data | Carrier name, code, tracking number, tracking URL |
| Tracking | Append-only tracking events with duplicate suppression |
| Status history | Every shipment transition recorded |
| Serviceability | Reference data of serviceable pincodes |
| Outcome events | Shipment created, shipped, delivered, delivery failed |

### 1.3 Scope

Included: shipments, tracking, delivery history, serviceability reference data, customer tracking view.

Excluded: carrier API integration (`Not in MVP Scope`; PD-17), label generation, rate shopping, returns pickup logistics (`Pending Decision` PD-12), warehouse inventory (`Not in MVP Scope`).

### 1.4 Dependencies

| Direction | Service | Why |
|---|---|---|
| Depends on | Order | Seller-order state and snapshot data for the shipment |
| Depends on | Seller | Fulfilment permission and seller identity |
| Depended on by | Order | Shipment and delivery events update seller-order status |
| Depended on by | Commission | Delivery drives earnings eligibility |
| Depended on by | Notification | Shipping update emails |

## 2. Functional requirements

### F-SHP-01 — Create a shipment

| Aspect | Detail |
|---|---|
| Description | Create a shipment for a confirmed seller order with the correct fulfilment type |
| Actors | `SELLER` (own, seller-fulfilled), `ADMIN` (platform-arranged) |
| Preconditions | Seller order `CONFIRMED`, `PROCESSING` or `PACKED`; no open shipment for it unless split shipment is used |
| Main workflow | Fetch seller order from Order → verify fulfilment type matches the actor's permitted mode → insert `shipments` (`CREATED`) → history row → outbox `SHIPMENT_CREATED` |
| Validation | Fulfilment type must equal the seller order's `fulfilment_type`; a seller may only create for their own order and only when it is `SELLER_FULFILLED`; carrier name 2–80; tracking number optional at creation |
| Outcome | `201` with shipment ID and number |
| Failures | Wrong mode → `403 FULFILMENT_MODE_NOT_PERMITTED`; seller order not confirmed → `409 SELLER_ORDER_NOT_CONFIRMED`; duplicate shipment when not allowed → `409 SHIPMENT_ALREADY_EXISTS`; not owner → `404` |
| Business rules | The fulfilment type is copied from the order, never chosen by the seller. A platform-arranged order cannot be shipped by the seller |

### F-SHP-02 — Set carrier and tracking

| Aspect | Detail |
|---|---|
| Description | Record or correct carrier name, tracking number and tracking URL |
| Actors | `SELLER` (own seller-fulfilled), `ADMIN` |
| Preconditions | Shipment exists and is not `DELIVERED`/`CANCELLED` |
| Workflow | Update fields → history note if status unchanged → no status change |
| Validation | Tracking number 4–64 alphanumeric with dashes; URL must be http(s) `Proposed` |
| Outcome | `200` |
| Failures | Closed shipment → `409 SHIPMENT_CLOSED` |
| Business rules | Tracking may be added before dispatch; the customer sees "awaiting pickup" until then |

### F-SHP-03 — Dispatch

| Aspect | Detail |
|---|---|
| Description | Mark a shipment as picked up / shipped |
| Actors | `SELLER` (own seller-fulfilled), `ADMIN` |
| Preconditions | Shipment `CREATED`; tracking number present |
| Workflow | Status `PICKED_UP` → then `IN_TRANSIT` on the first carrier scan → add a tracking event → outbox `ORDER_SHIPPED` when it becomes `IN_TRANSIT` `Proposed`: publish on the first `PICKED_UP` |
| Validation | Tracking number required before dispatch |
| Outcome | `200` |
| Failures | Missing tracking → `422 TRACKING_REQUIRED`; invalid transition → `409 INVALID_STATE_TRANSITION` |
| Business rules | The order's seller order moves to `SHIPPED` when Shipping publishes `ORDER_SHIPPED`. Shipping does not write order state |

### F-SHP-04 — Record tracking event

| Aspect | Detail |
|---|---|
| Description | Append a tracking event and advance the shipment status when the event implies one |
| Actors | `SELLER`, `ADMIN`; carrier webhook later (PD-17) |
| Workflow | Compute a dedupe key (`shipmentId + eventCode + carrierTimestamp` or a supplied key) → insert if new → derive status if the code maps to one → history row when status changes → outbox when the derived status is `SHIPPED` or `DELIVERED` |
| Validation | Event code from an allowlist (`PICKED_UP`, `IN_TRANSIT`, `OUT_FOR_DELIVERY`, `DELIVERED`, `FAILED_DELIVERY`, `RETURN_TO_ORIGIN`); timestamp required |
| Outcome | `201` with the event and current status |
| Failures | Duplicate event → `200` with the existing event; status regression → `409 INVALID_STATE_TRANSITION` |
| Business rules | Status never moves backwards. A duplicate carrier scan is ignored, not appended twice |

### F-SHP-05 — Delivery

| Aspect | Detail |
|---|---|
| Description | Mark a shipment delivered, or record a failed attempt |
| Actors | `SELLER` (own seller-fulfilled), `ADMIN` |
| Preconditions | Shipment `OUT_FOR_DELIVERY` or `IN_TRANSIT` |
| Workflow | Status `DELIVERED` with `delivered_at` → tracking event → outbox `ORDER_DELIVERED` |
| Validation | Delivery is terminal; no edits afterwards except an administrative correction with a note `Proposed` |
| Outcome | `200` |
| Failures | Already delivered → `200` idempotent; from `CREATED` → `409 INVALID_STATE_TRANSITION` |
| Business rules | Delivery is Shipping's authority; Order reflects it and Commission uses it for eligibility |

### F-SHP-06 — Customer tracking view

| Aspect | Detail |
|---|---|
| Description | Show per-seller shipment status and the tracking timeline for an order |
| Actors | `CUSTOMER` (owner), `SUPPORT`/`ADMIN` |
| Preconditions | The order belongs to the caller |
| Outcome | `200` with shipments grouped by seller order, each with status, carrier, tracking number and events newest first |
| Failures | Order not owned → `404`; order with no shipment yet → `200` with empty shipments and a message key |
| Business rules | One parent order may show several shipments. The view is read-only |

### F-SHP-07 — Serviceability reference data

| Aspect | Detail |
|---|---|
| Description | Maintain which pincodes are serviceable and expected delivery windows |
| Actors | `ADMIN` |
| Workflow | Upsert by pincode; list with filters |
| Validation | Pincode 4–10 digits; expected days 0–30; `expectedMaxDays >= expectedMinDays` |
| Outcome | `200`/`201` |
| Business rules | Serviceability enforcement at checkout is `Pending Decision` PD-07. Until decided, the data is maintained and exposed but does not block checkout |

### F-SHP-08 — Shipment creation on confirmation

| Aspect | Detail |
|---|---|
| Description | Optionally pre-create a shipment when a seller order is confirmed, for platform-arranged orders |
| Actors | System (`SELLER_ORDER_CONFIRMED`) |
| Business rules | Automatic creation is `Proposed` and configurable. Seller-fulfilled orders are never auto-created; the seller creates them |

## 3. Internal module structure

```text
src/main/java/com/slicko/shipping/
├── ShippingServiceApplication.java
├── config/        (SecurityConfig, KafkaConfig, ClientsConfig, OpenApiConfig)
├── controller/
│   ├── SellerShipmentController.java
│   ├── ShipmentTrackingController.java
│   ├── CustomerTrackingController.java
│   ├── admin/ShipmentAdminController.java
│   ├── admin/ServiceabilityAdminController.java
│   └── internal/InternalShipmentController.java
├── dto/
│   ├── request/  (CreateShipmentRequest, CarrierUpdateRequest, TrackingEventRequest, StatusRequest, PincodeRequest)
│   └── response/ (ShipmentResponse, TrackingTimelineResponse, ShipmentSummaryResponse, PincodeResponse)
├── entity/       (Shipment, ShipmentTracking, DeliveryStatusHistory, ServiceablePincode)
├── enums/        (ShipmentStatus, FulfilmentType, TrackingEventCode, ShipmentSource)
├── exception/    (GlobalExceptionHandler, ShipmentStateException, ErrorCode)
├── mapper/       (ShipmentMapper, TrackingMapper)
├── repository/   (ShipmentRepository, TrackingRepository, DeliveryHistoryRepository, PincodeRepository)
├── service/
│   ├── ShipmentService.java
│   ├── ShipmentStateMachine.java
│   ├── TrackingService.java
│   ├── TrackingDeduplicator.java
│   ├── ServiceabilityService.java
│   └── ShipmentQueryService.java
├── client/       (OrderClient, SellerClient)
├── messaging/
│   ├── outbox/   (OutboxEvent, OutboxRepository, OutboxRelay)
│   ├── producer/ShippingEventPublisher.java
│   └── consumer/SellerOrderConfirmedListener.java
└── util/         (TrackingNumberValidator, DedupeKeyFactory)
```

## 4. Database design

Database: `shipping_db`. Four domain tables plus standard technical tables.

### 4.1 `shipments`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public ID |
| shipment_number | VARCHAR(32) | — | — | No | — | `UNIQUE` | e.g. `SHP-2026-000123` |
| order_id | UUID | — | — | No | — | indexed, no FK | Parent order |
| seller_order_id | UUID | — | — | No | — | indexed, no FK | Seller order |
| seller_id | UUID | — | — | No | — | indexed | Seller |
| fulfilment_type | VARCHAR(20) | — | — | No | — | `CHECK (fulfilment_type IN ('SELLER_FULFILLED','PLATFORM_ARRANGED'))` | Hybrid mode |
| carrier_name | VARCHAR(80) | — | — | Yes | NULL | — | Carrier |
| carrier_code | VARCHAR(40) | — | — | Yes | NULL | — | Internal carrier code |
| tracking_number | VARCHAR(64) | — | — | Yes | NULL | — | Carrier tracking ID |
| tracking_url | VARCHAR(512) | — | — | Yes | NULL | — | Customer tracking link |
| status | VARCHAR(20) | — | — | No | `'CREATED'` | `CHECK (status IN ('CREATED','PICKED_UP','IN_TRANSIT','OUT_FOR_DELIVERY','DELIVERED','FAILED_DELIVERY','RETURN_TO_ORIGIN','CANCELLED'))` | Shipment state |
| shipped_at | TIMESTAMPTZ | — | — | Yes | NULL | — | First dispatch |
| estimated_delivery_date | DATE | — | — | Yes | NULL | — | Estimate |
| delivered_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Delivery |
| created_by | UUID | — | — | Yes | NULL | — | Seller or admin |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |
| version | BIGINT | — | — | No | `0` | Optimistic lock | Concurrency |

Indexes: `uq_shipments_public_id`, `uq_shipments_number`, `ix_shipments_seller_order (seller_order_id)`, `ix_shipments_order (order_id)`, `ix_shipments_seller_status (seller_id, status, created_at DESC)`, `ix_shipments_tracking (tracking_number)`.

Partial unique for one open shipment per seller order unless split shipment is enabled:

```sql
CREATE UNIQUE INDEX uq_shipments_one_open_per_seller_order
  ON shipments (seller_order_id)
  WHERE status NOT IN ('CANCELLED','RETURN_TO_ORIGIN');
```

This is the MVP default. Split shipment (PD-18) requires dropping this index in a later migration and is documented as schema-ready.

### 4.2 `shipment_tracking`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| shipment_id | BIGINT | — | `shipments.id` | No | — | `ON DELETE CASCADE` | Shipment |
| tracking_event_code | VARCHAR(32) | — | — | No | — | `CHECK (tracking_event_code IN ('PICKED_UP','IN_TRANSIT','OUT_FOR_DELIVERY','DELIVERED','FAILED_DELIVERY','RETURN_TO_ORIGIN'))` | Event |
| status_after | VARCHAR(20) | — | — | Yes | NULL | — | Status implied by the event |
| description | VARCHAR(255) | — | — | Yes | NULL | — | Human message |
| location | VARCHAR(160) | — | — | Yes | NULL | — | Scan location |
| carrier_timestamp | TIMESTAMPTZ | — | — | No | — | — | When the carrier recorded it |
| source | VARCHAR(12) | — | — | No | `'SELLER'` | `CHECK (source IN ('SELLER','ADMIN','CARRIER','CUSTOMER'))` | Origin |
| dedupe_key | VARCHAR(140) | — | — | No | — | `UNIQUE` | Duplicate suppression |
| raw_payload | JSONB | — | — | Yes | NULL | — | Carrier payload when integrated |
| recorded_by | UUID | — | — | Yes | NULL | — | Actor |
| recorded_at | TIMESTAMPTZ | — | — | No | `now()` | — | Insert time |

Index: `ix_shipment_tracking_shipment (shipment_id, carrier_timestamp DESC)`.

Dedupe key `Proposed`: `sha256(shipmentId + ':' + eventCode + ':' + carrierTimestamp)` when no carrier event ID exists.

### 4.3 `delivery_status_history`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| shipment_id | BIGINT | — | `shipments.id` | No | — | `ON DELETE CASCADE` | Shipment |
| from_status | VARCHAR(20) | — | — | Yes | NULL | — | Previous |
| to_status | VARCHAR(20) | — | — | No | — | — | New |
| actor_auth_user_id | UUID | — | — | Yes | NULL | — | Actor |
| actor_role | VARCHAR(20) | — | — | Yes | NULL | — | Role |
| note | VARCHAR(255) | — | — | Yes | NULL | — | Reason or note |
| occurred_at | TIMESTAMPTZ | — | — | No | `now()` | — | When |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Row creation |

Index: `ix_delivery_history_shipment (shipment_id, occurred_at)`.

### 4.4 `serviceable_pincodes`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| postal_code | VARCHAR(10) | — | — | No | — | `UNIQUE`, `CHECK (postal_code ~ '^[0-9]{4,10}$')` | PIN code |
| region | VARCHAR(80) | — | — | Yes | NULL | — | Zone |
| state | VARCHAR(80) | — | — | Yes | NULL | — | State |
| is_serviceable | BOOLEAN | — | — | No | `true` | — | Deliverable |
| expected_min_days | INT | — | — | No | `3` | `CHECK (expected_min_days >= 0)` | Lower bound |
| expected_max_days | INT | — | — | No | `7` | `CHECK (expected_max_days >= expected_min_days)` | Upper bound |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Update |

Note: there is deliberately no cash-on-delivery column; COD does not exist in this system.

### 4.5 Business validations

1. A seller order has at most one open shipment in the MVP.
2. Fulfilment type is copied from the order and never freely chosen.
3. Status never regresses.
4. Tracking events are unique by dedupe key.
5. Delivery requires a prior dispatch state.
6. `DELIVERED` sets `delivered_at` and cannot be overwritten without an administrative note.

## 5. Entity relationship diagram

```mermaid
erDiagram
    SHIPMENTS ||--o{ SHIPMENT_TRACKING : "tracked by"
    SHIPMENTS ||--o{ DELIVERY_STATUS_HISTORY : "records"

    SHIPMENTS {
        bigint id PK
        uuid public_id UK
        varchar shipment_number UK
        uuid order_id
        uuid seller_order_id
        varchar fulfilment_type
        varchar carrier_name
        varchar tracking_number
        varchar status
    }
    SHIPMENT_TRACKING {
        bigint id PK
        bigint shipment_id FK
        varchar tracking_event_code
        varchar status_after
        varchar dedupe_key UK
        timestamptz carrier_timestamp
    }
    DELIVERY_STATUS_HISTORY {
        bigint id PK
        bigint shipment_id FK
        varchar from_status
        varchar to_status
        uuid actor_auth_user_id
    }
    SERVICEABLE_PINCODES {
        bigint id PK
        varchar postal_code UK
        boolean is_serviceable
        int expected_min_days
        int expected_max_days
    }
```

## 6. API documentation

Base path `/api/v1`. Endpoint count: **14** (6 seller, 6 admin, 1 customer, 1 internal).

### 6.1 Endpoint summary

| # | Method | Endpoint | Description | Auth | Authorization |
|---|---|---|---|---|---|
| 1 | GET | `/shipments` | Seller shipment list | Yes | `SELLER` own |
| 2 | GET | `/shipments/{shipmentId}` | Shipment detail | Yes | Owner seller, `ADMIN` |
| 3 | POST | `/shipments` | Create shipment for own seller order | Yes | `SELLER` (seller-fulfilled) |
| 4 | PATCH | `/shipments/{shipmentId}` | Update carrier/tracking | Yes | Owner seller, `ADMIN` |
| 5 | POST | `/shipments/{shipmentId}/dispatch` | Mark picked up/dispatched | Yes | Owner seller, `ADMIN` |
| 6 | POST | `/shipments/{shipmentId}/tracking` | Add tracking event | Yes | Owner seller, `ADMIN` |
| 7 | GET | `/admin/shipments` | Platform shipment search | Yes | `order.read.all` |
| 8 | POST | `/admin/shipments` | Create platform-arranged shipment | Yes | `order.cancel.any` (operations) |
| 9 | POST | `/admin/shipments/{shipmentId}/status` | Admin status transition | Yes | `order.cancel.any` |
| 10 | POST | `/admin/shipments/{shipmentId}/tracking` | Admin tracking event | Yes | `order.cancel.any` |
| 11 | GET | `/admin/serviceable-pincodes` | List pincodes | Yes | `order.read.all` |
| 12 | PUT | `/admin/serviceable-pincodes/{postalCode}` | Upsert pincode | Yes | `order.cancel.any` |
| 13 | GET | `/orders/{orderId}/tracking` | Customer tracking timeline | Yes | Order owner |
| 14 | GET | `/internal/v1/shipments/by-seller-order/{sellerOrderId}` | Shipment for a seller order | Yes | Order Service |

### 6.2 Create shipment

`POST /api/v1/shipments`

```json
{
  "sellerOrderId": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
  "carrierName": "Delhivery",
  "carrierCode": "DELHIVERY",
  "trackingNumber": "DL123456789",
  "estimatedDeliveryDate": "2026-12-12"
}
```

`201 Created`

```json
{
  "data": {
    "shipmentId": "f1e2d3c4-b5a6-4978-8a1b-2c3d4e5f6a7b",
    "shipmentNumber": "SHP-2026-000123",
    "sellerOrderId": "a1b2c3d4-...",
    "fulfilmentType": "SELLER_FULFILLED",
    "status": "CREATED",
    "carrierName": "Delhivery",
    "trackingNumber": "DL123456789",
    "createdAt": "2026-12-08T15:00:00Z"
  },
  "meta": { "correlationId": "..." }
}
```

Errors: `403 FULFILMENT_MODE_NOT_PERMITTED`, `409 SELLER_ORDER_NOT_CONFIRMED`, `409 SHIPMENT_ALREADY_EXISTS`, `404 SELLER_ORDER_NOT_FOUND`.

### 6.3 Dispatch

`POST /api/v1/shipments/{shipmentId}/dispatch`

```json
{ "carrierTimestamp": "2026-12-09T08:15:00Z", "location": "Bengaluru Hub" }
```

`200 OK` with `status: PICKED_UP` and a tracking event.

### 6.4 Tracking event

`POST /api/v1/shipments/{shipmentId}/tracking`

```json
{
  "eventCode": "IN_TRANSIT",
  "description": "Shipment reached Bengaluru sorting centre",
  "location": "Bengaluru",
  "carrierTimestamp": "2026-12-09T14:40:00Z"
}
```

`201 Created`

```json
{
  "data": {
    "shipmentId": "f1e2d3c4-...",
    "status": "IN_TRANSIT",
    "event": {
      "eventCode": "IN_TRANSIT",
      "description": "Shipment reached Bengaluru sorting centre",
      "carrierTimestamp": "2026-12-09T14:40:00Z"
    }
  }
}
```

Duplicate delivery of the same event returns `200` with the existing event and no new row.

### 6.5 Delivery

`POST /api/v1/admin/shipments/{shipmentId}/status`

```json
{ "status": "DELIVERED", "carrierTimestamp": "2026-12-11T11:05:00Z", "note": "Received by customer" }
```

`200 OK`; publishes `ORDER_DELIVERED`.

### 6.6 Customer tracking

`GET /api/v1/orders/{orderId}/tracking`

```json
{
  "data": {
    "orderId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "shipments": [
      {
        "sellerOrderId": "a1b2c3d4-...",
        "sellerName": "Priya Handlooms",
        "shipmentNumber": "SHP-2026-000123",
        "status": "IN_TRANSIT",
        "carrierName": "Delhivery",
        "trackingNumber": "DL123456789",
        "estimatedDeliveryDate": "2026-12-12",
        "events": [
          { "eventCode": "IN_TRANSIT", "description": "Reached sorting centre", "occurredAt": "2026-12-09T14:40:00Z" },
          { "eventCode": "PICKED_UP", "description": "Picked up", "occurredAt": "2026-12-09T08:15:00Z" }
        ]
      }
    ]
  }
}
```

If the order has no shipment yet, `shipments` is empty and the client shows "preparing for dispatch".

### 6.7 Validation rules

| Field | Rule |
|---|---|
| `carrierName` | 2–80 characters |
| `trackingNumber` | 4–64, `^[A-Za-z0-9-]+$` |
| `trackingUrl` | `http`/`https` only |
| `eventCode` | Allowlist in §4.2 |
| `carrierTimestamp` | Required; may not be in the future by more than 5 minutes `Proposed` |
| `postalCode` | 4–10 digits |
| Pagination | Zero-based; `size ≤ 100` |

## 7. Kafka events

### 7.1 Produced

Topic `slicko.shipping.shipment.v1`, key = `sellerOrderId`.

| Event | Trigger | Payload | Consumers |
|---|---|---|---|
| `SHIPMENT_CREATED` | Shipment row created | `shipmentId, orderId, sellerOrderId, sellerId, fulfilmentType, carrierName, trackingNumber` | Order, Notification |
| `ORDER_SHIPPED` | First dispatch | `shipmentId, orderId, sellerOrderId, shippedAt, carrierName, trackingNumber` | Order, Notification, Commission |
| `ORDER_DELIVERED` | Delivery recorded | `shipmentId, orderId, sellerOrderId, deliveredAt` | Order, Commission, Notification |
| `SHIPMENT_DELIVERY_FAILED` | Failed attempt | `shipmentId, orderId, sellerOrderId, attemptAt, reason` | Order, Notification |

`RETURN_TO_ORIGIN` and `CANCELLED` are recorded as status history; they publish `SHIPMENT_DELIVERY_FAILED` with a reason when they represent a delivery failure `Proposed`.

### 7.2 Consumed

Topic `slicko.order.order.v1`, group `shipping-service`.

| Event | Effect |
|---|---|
| `SELLER_ORDER_CONFIRMED` | For platform-arranged seller orders, optionally pre-create a shipment (`Proposed`, configurable) |
| `ORDER_CANCELLED` | Cancel an undispatched shipment for that seller order |
| `SELLER_ORDER_STATUS_CHANGED` | No action; informational |

Idempotency: `processed_events`; shipment creation checks the one-open-per-seller-order constraint.

## 8. Service communication

| Direction | Counterpart | Mechanism | Purpose | Failure |
|---|---|---|---|---|
| Outbound | Order | `GET /internal/v1/orders/seller-orders/{id}` | Fulfilment type and snapshot for the shipment | Reject creation |
| Outbound | Seller | Eligibility | Confirm a suspended seller cannot create/advance shipments | Reject action |
| Inbound | Order | `GET /internal/v1/shipments/by-seller-order/{id}` | Tracking summary on order detail | Order shows tracking unavailable |
| Inbound | Customer portal | Tracking endpoint | Customer view | UI error |
| Outbound | Order, Commission, Notification | Events | Progress and eligibility | Retry then DLT |

## 9. Security

| Concern | Rule |
|---|---|
| Seller isolation | Shipment rows filtered by the token's seller; foreign IDs return `404` |
| Mode enforcement | A seller can only act on `SELLER_FULFILLED` shipments |
| Admin operations | Platform-arranged creation and any status change require an operations permission |
| Customer privacy | Tracking is visible only to the order owner; address details are not included in tracking responses |
| Input safety | Tracking URL is validated for scheme to prevent script URLs |
| Audit | Every status change has an actor and timestamp |

## 10. Business workflows and state transitions

### 10.1 Shipment state model

```mermaid
stateDiagram-v2
    [*] --> CREATED: shipment created
    CREATED --> PICKED_UP: dispatch
    CREATED --> CANCELLED: order cancelled before dispatch
    PICKED_UP --> IN_TRANSIT: first carrier scan
    IN_TRANSIT --> OUT_FOR_DELIVERY: carrier scan
    OUT_FOR_DELIVERY --> DELIVERED: delivery
    IN_TRANSIT --> FAILED_DELIVERY: attempt failed
    OUT_FOR_DELIVERY --> FAILED_DELIVERY: attempt failed
    FAILED_DELIVERY --> OUT_FOR_DELIVERY: re-attempt (Proposed)
    FAILED_DELIVERY --> RETURN_TO_ORIGIN: returned
    DELIVERED --> [*]
    RETURN_TO_ORIGIN --> [*]
    CANCELLED --> [*]
```

### 10.2 Hybrid fulfilment

```mermaid
flowchart TD
    A["Seller order CONFIRMED"] --> B{"fulfilment_type"}
    B -- SELLER_FULFILLED --> C["Seller creates shipment"]
    C --> D["Seller adds carrier + tracking"]
    D --> E["Seller dispatches"]
    B -- PLATFORM_ARRANGED --> F["Operations creates shipment"]
    F --> G["Operations assigns carrier + tracking"]
    G --> E
    E --> H["ORDER_SHIPPED -> order SHIPPED"]
    H --> I["Tracking events until DELIVERED"]
    I --> J["ORDER_DELIVERED -> order DELIVERED"]
```

### 10.3 Failure and recovery

| Scenario | Handling |
|---|---|
| Carrier scan duplicated | Dedupe key rejects the second insert; status unchanged |
| Delivery event arrives before dispatch | Rejected as an invalid transition; operations corrects the data |
| Order cancelled after dispatch | Shipment stays in transit; the return-to-origin flow applies |
| Seller suspended with an undispatched shipment | New shipment actions blocked; existing orders may still ship per PD-20 |
| Tracking never updated | The order stays `SHIPPED`; the SLA breach is reported (PD-16) |

## 11. Testing strategy

| Level | Cases |
|---|---|
| Unit | Status transition table; dedupe key; tracking validation; pincode rules |
| Service | Create → dispatch → track → deliver; duplicate tracking event; delivery from `CREATED` rejected; cancellation before dispatch |
| Controller | All 14 endpoints; seller isolation; mode enforcement; admin permissions; customer ownership |
| Repository | One open shipment per seller order; unique dedupe key; history ordering |
| Integration | Flyway from empty; order client stub returns fulfilment type; outbox with status change |
| Kafka | `SELLER_ORDER_CONFIRMED` pre-creates for platform-arranged only; duplicate delivery creates once |
| Security | Seller B cannot see or advance seller A's shipment; customer cannot read another order's tracking |
| Negative | Dispatch without tracking; regression from `DELIVERED`; invalid event code; future timestamp |
