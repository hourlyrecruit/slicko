# API Contracts and Standards

**Purpose:** one place that defines how every Slicko API looks — routing, versioning, envelopes, headers, pagination, errors, idempotency and inter-service calls — so eleven services behave as one product.

**Related:** [api-gateway.md](../01-ARCHITECTURE/api-gateway.md) · [kafka-events.md](kafka-events.md) · [database-overview.md](../03-DATABASE-DESIGN/database-overview.md)

## Table of contents

1. [Gateway contract](#1-gateway-contract)
2. [Versioning](#2-versioning)
3. [Resource naming](#3-resource-naming)
4. [Request and response standards](#4-request-and-response-standards)
5. [Headers](#5-headers)
6. [Authentication and authorisation](#6-authentication-and-authorisation)
7. [Idempotency](#7-idempotency)
8. [Pagination, filtering and sorting](#8-pagination-filtering-and-sorting)
9. [Error model](#9-error-model)
10. [Status codes](#10-status-codes)
11. [Money, time and identifiers in payloads](#11-money-time-and-identifiers-in-payloads)
12. [Inter-service REST](#12-inter-service-rest)
13. [Rate limits and size limits](#13-rate-limits-and-size-limits)
14. [Documentation and change management](#14-documentation-and-change-management)

---

## 1. Gateway contract

| Aspect | Rule |
|---|---|
| Public base URL | `https://<environment-host>/api/v1` |
| Single entry point | All portal traffic goes through the gateway; services are not exposed publicly |
| Internal base path | `/internal/v1/**`, reachable only inside the service network |
| Blocked paths | `/internal/**`, `/actuator/**`, unversioned `/api/**` return `404` |
| TLS | Required at the edge |
| Content type | `application/json; charset=UTF-8` for all bodies except the webhook raw body handling |

Route ownership is listed in [api-gateway.md](../01-ARCHITECTURE/api-gateway.md#3-route-table). This document defines the shape of what travels over those routes.

## 2. Versioning

| Rule | Detail |
|---|---|
| URL version | `/api/v1`; a breaking change introduces `/api/v2` |
| What is breaking | Removing or renaming a field, changing a type, changing validation to reject previously valid input, changing an error code's meaning |
| What is not breaking | Adding an optional field, adding a new error code for a new condition, adding an endpoint, adding an optional query parameter |
| Deprecation | Announced in the OpenAPI description and the service document; kept for at least one release cycle `Proposed` |
| Events | Separate versioning through the topic suffix and the envelope `version` field |

## 3. Resource naming

| Rule | Example |
|---|---|
| Plural nouns | `/orders`, `/products`, `/shipments` |
| Lower kebab-case for multi-word segments | `/seller-orders`, `/notification-templates` |
| Public identifiers in paths | `/orders/{orderId}` where the value is a UUID or business number |
| Actions as sub-resources, not verbs | `POST /orders/{orderId}/cancel`, `POST /products/{productId}/submit` |
| No verbs in collection paths | `GET /orders`, not `GET /getOrders` |
| Ownership implied by `/me` | `/users/me`, `/commissions/me`, `/notification-preferences` |
| Internal mirror | `/internal/v1/<same-resource-shape>` |

Naming must not leak internal numeric IDs. `{id}` in a path always refers to a `public_id`, an order number, a shipment number or a settlement number.

## 4. Request and response standards

### 4.1 Success envelope

Every successful response with a body uses:

```json
{
  "data": {},
  "meta": { "correlationId": "3f1c9a52-8d1e-4a44-9a4e-8f0b0c7d2a11" }
}
```

| Field | Rule |
|---|---|
| `data` | The resource, an array of resources, or a resource-specific object. `null` only when the operation genuinely produces no resource |
| `meta.correlationId` | Always present |
| `meta.page`, `meta.size`, `meta.totalElements`, `meta.totalPages` | Present on list endpoints |
| No wrapper duplication | Do not nest another `data` inside `data` |

### 4.2 Requests

| Rule | Detail |
|---|---|
| Field naming | `camelCase` in JSON |
| Unknown fields | Ignored rather than rejected, except where a field is security-sensitive (roles, seller IDs, prices), which are never read from the body at all |
| Empty body | Allowed only for actions with no input; a required body absent returns `400` |
| Null vs absent | Treat both as "not provided" for PATCH; for PUT, an absent required field is a validation error |
| Partial update | `PATCH` merges provided fields; `PUT` replaces the addressed representation |
| Bulk operations | Explicit limits per endpoint; no unbounded arrays |

### 4.3 Responses

| Rule | Detail |
|---|---|
| Status semantics | See §10 |
| Created resources | `201` with the full resource in `data` and, where useful, a `Location` header |
| No content | `204` with no body for deletes and idempotent no-ops |
| Errors | Standard error body, never the success envelope |
| Sensitive fields | Never returned: password hashes, tokens, gateway secrets, internal numeric IDs |
| Null fields | Optional absent values are omitted rather than sent as `null`, except where `null` is meaningful (for example `sellerStatus: null` for a non-seller) |

## 5. Headers

| Header | Direction | Required | Purpose |
|---|---|---|---|
| `Authorization: Bearer <jwt>` | Request | All except public endpoints | Identity |
| `X-Correlation-Id` | Both | Request optional, response always | Trace across gateway, services and events |
| `Idempotency-Key` | Request | Checkout, payment creation, refund creation, resend | Prevent duplicate side effects |
| `Content-Type` | Request | When a body is present | `application/json` |
| `Accept` | Request | Optional | `application/json` |
| `X-Caller-Service` | Request (internal only) | Internal calls | Caller allowlist enforcement |
| `X-Razorpay-Signature` | Request (webhook) | Razorpay webhook | Raw-body signature verification |
| `Retry-After` | Response | `429`, `503` | When to retry |
| `Location` | Response | `201` where a resource URL exists | Created resource |

Header rules:

- The gateway accepts a client correlation ID only if it matches `^[A-Za-z0-9-]{8,64}$`; otherwise it generates one.
- Services always return `X-Correlation-Id`, including on errors.
- `Idempotency-Key` is 8–128 characters; the service defines its scope.

## 6. Authentication and authorisation

| Rule | Detail |
|---|---|
| Token type | JWT access token, RS256, 15-minute lifetime `Proposed` |
| Claims | `iss`, `aud`, `sub`, `jti`, `iat`, `exp`, `roles`, optional `perms`, `token_type` |
| Subject | `sub` is the user's public UUID; it is the only trusted identity |
| Validation | Gateway and every service validate signature, expiry, issuer, audience, token type |
| Roles | `SUPER_ADMIN`, `ADMIN`, `SUPPORT`, `CUSTOMER`, `SELLER` |
| Coarse authorisation | Gateway path/role matrix |
| Fine authorisation | Service layer: ownership, resource state, permission strings |
| Seller identity | Resolved from the token through Seller Service; never read from a request body |
| Admin rights | Permission strings such as `seller.approve`, `product.moderate`, `refund.approve` |
| Service identity | Internal calls carry the user token plus `X-Caller-Service`; scheduled jobs use a service token |

Authorisation outcomes:

| Situation | Response |
|---|---|
| No or invalid token | `401` |
| Valid token, insufficient role or permission | `403` |
| Valid token, resource owned by someone else | `404` (never `403`, to avoid leaking existence) |
| Valid token, resource in a state that forbids the action | `409` or `422` depending on cause |

## 7. Idempotency

| Endpoint | Key scope | Behaviour on replay |
|---|---|---|
| `POST /api/v1/checkout` | `(customerId, endpoint, key)` | Same body → original `201` and order; different body → `409 IDEMPOTENCY_KEY_REUSED` |
| `POST /internal/v1/payments` | `(orderId, key)` | Same body → original `201` and payment; different → `409` |
| `POST /internal/v1/payments/{id}/refunds` | `(paymentId, key)` | Same body → original refund; different → `409` |
| `POST /internal/v1/inventory/reservations` | `orderId:sku` reservation key | Same key → existing reservation; no double hold |
| `POST /internal/v1/auth/users/{id}/roles/grant` | `eventId` | Repeat is a no-op |
| `POST /admin/notifications/{id}/resend` | Request key | Repeat returns the created resend |

Implementation rules:

1. The key is stored with a hash of the canonical request body and the response, in the same transaction as the effect.
2. A replay returns the stored status and body, including the original `correlationId` inside `meta` but a new response-header correlation ID for the new request.
3. Keys are retained for 24 hours `Proposed`; the retention value is configuration.
4. Idempotency never replaces business-level uniqueness (unique order number, unique reservation key, unique commission per seller order); both exist.

## 8. Pagination, filtering and sorting

### 8.1 Pagination

| Parameter | Default | Maximum | Rule |
|---|---|---|---|
| `page` | `0` | — | Zero-based |
| `size` | `20` | `100` | Values above the maximum are rejected with `400`, not silently clamped |

```text
GET /api/v1/orders?page=0&size=20
```

Response metadata:

```json
{
  "data": [],
  "meta": {
    "correlationId": "...",
    "page": 0,
    "size": 20,
    "totalElements": 137,
    "totalPages": 7
  }
}
```

### 8.2 Filtering

- Filters are explicit query parameters documented per endpoint, for example `status`, `categoryId`, `placedFrom`, `placedTo`.
- Filters are ANDed. Repeated values for list filters are comma-separated and ORed within the field.
- Unknown filter parameters are ignored; a malformed value returns `400 VALIDATION_ERROR`.
- Date filters use ISO-8601; ranges are inclusive of the start and exclusive of the end `Proposed`.

### 8.3 Sorting

- Format: `sort=<field>,<asc|desc>`, repeatable for secondary ordering.
- Each endpoint publishes an allowlist. An unlisted field returns `400 INVALID_SORT_FIELD`.
- Default sort is documented per endpoint; most lists default to newest first.

| Service | Example allowlist |
|---|---|
| Catalog browse | `relevance`, `price_asc`, `price_desc`, `newest`, `name_asc` |
| Orders | `placedAt`, `grandTotalPaise`, `status` |
| Seller orders | `placedAt`, `status` |
| Inventory | `availableQuantity`, `updatedAt`, `sku` |
| Settlements | `createdAt`, `netPayablePaise`, `status` |
| Notifications | `createdAt`, `status` |

## 9. Error model

Every error, from the gateway or a service, has this shape:

```json
{
  "timestamp": "2026-12-08T10:00:00Z",
  "status": 400,
  "code": "VALIDATION_ERROR",
  "message": "Request validation failed",
  "path": "/api/v1/example",
  "correlationId": "example-correlation-id",
  "fieldErrors": [
    { "field": "quantity", "code": "OUT_OF_RANGE", "message": "must be between 1 and 10" }
  ]
}
```

| Field | Rule |
|---|---|
| `timestamp` | UTC ISO-8601 at the moment of failure |
| `status` | Same as the HTTP status |
| `code` | Stable machine-readable code; never localised |
| `message` | Short English explanation safe for end users |
| `path` | Request path without query string |
| `correlationId` | Present always |
| `fieldErrors` | Empty array when the error is not field-specific |

Rules:

1. `code` is the contract; `message` may change.
2. No stack trace, SQL fragment, table name or internal class name ever appears.
3. A dependency failure is reported as `503 DEPENDENCY_UNAVAILABLE` with the failing dependency named in `message`, not in `code`.
4. Business conflicts use `409`; semantic rule violations use `422`.

## 10. Status codes

| Code | Use | Example code |
|---|---|---|
| 200 | Successful read or update | — |
| 201 | Resource created | — |
| 202 | Accepted for asynchronous completion | `CANCELLATION_ACCEPTED` |
| 204 | Success with no body | — |
| 400 | Malformed request or validation failure | `VALIDATION_ERROR`, `INVALID_SORT_FIELD` |
| 401 | Not authenticated or token invalid | `UNAUTHENTICATED`, `TOKEN_EXPIRED`, `INVALID_CREDENTIALS` |
| 403 | Authenticated but not permitted | `FORBIDDEN`, `SELLER_NOT_ELIGIBLE`, `SELF_APPROVAL_FORBIDDEN` |
| 404 | Resource absent or not visible to the caller | `ORDER_NOT_FOUND`, `SKU_NOT_FOUND` |
| 409 | Business conflict with current state | `INSUFFICIENT_STOCK`, `INVALID_STATE_TRANSITION`, `IDEMPOTENCY_KEY_REUSED` |
| 413 | Body too large | `PAYLOAD_TOO_LARGE` |
| 422 | Semantically invalid request or rule failure | `REFUND_EXCEEDS_BALANCE`, `INVALID_PRICE`, `PRODUCT_INCOMPLETE` |
| 423 | Account locked | `ACCOUNT_LOCKED` |
| 429 | Rate limited | `RATE_LIMIT_EXCEEDED` |
| 503 | Dependency unavailable | `DEPENDENCY_UNAVAILABLE`, `GATEWAY_UNAVAILABLE` |
| 504 | Dependency timed out | `UPSTREAM_TIMEOUT` |

Note on `403` versus `404`: authorisation failures on a path or role produce `403`; a resource that exists but belongs to another user produces `404`.

## 11. Money, time and identifiers in payloads

| Concept | JSON representation |
|---|---|
| Money | Integer paise in a `*Paise` field plus a sibling `currency` |
| Percentages and rates | Integer basis points in a `*Bps` field |
| Timestamps | ISO-8601 UTC with `Z` |
| Business dates | `YYYY-MM-DD` |
| Identifiers | UUID strings for resources; strings for business numbers |
| Enumerations | Upper snake case strings, exactly as documented |
| Enum evolution | Clients must ignore unknown enum values rather than crash `Proposed` |

Example:

```json
{
  "unitPricePaise": 249900,
  "currency": "INR",
  "taxRateBps": 500,
  "confirmedAt": "2026-12-08T10:01:12Z",
  "estimatedDeliveryDate": "2026-12-12"
}
```

## 12. Inter-service REST

| Rule | Detail |
|---|---|
| Path | `/internal/v1/**` |
| Exposure | Never routed by the gateway |
| Caller identity | `X-Caller-Service` validated against an allowlist per endpoint |
| Token | The end user's token is forwarded when acting for a user; a service token is used for scheduled work |
| Correlation | `X-Correlation-Id` mandatory |
| Idempotency | Required on state-creating internal POSTs |
| Contract ownership | The callee owns the contract; changes are announced to consumers |
| Timeouts | Connect 1 s; read 3 s for validation, 5 s for inventory, 8 s for payment |
| Retries | Only idempotent reads and idempotent writes; never a blind retry of a non-idempotent write |
| Response shape | Same envelope and error model as public APIs, minus pagination where not applicable |
| Data returned | Only what the caller needs; no full entity dumps of personal data |

Internal endpoint inventory by callee:

| Service | Internal endpoints |
|---|---|
| Auth | Identity lookup, role grant, role revoke |
| User | Profile projection, address for checkout |
| Seller | Eligibility by ID, by auth user, bulk |
| Catalog | Checkout validation, variant lookup by SKUs, variant by SKU |
| Inventory | Availability, reserve, commit, release |
| Order | Payment context, seller-order detail, order summary |
| Payment | Create payment, payment projection, payment by order, create refund |
| Shipping | Shipment by seller order |
| Commission | Commission by seller order |

Cart and Notification expose no internal endpoints in the MVP.

## 13. Rate limits and size limits

| Limit | Value `Proposed` |
|---|---|
| Anonymous requests | 100 per minute per IP |
| Authenticated requests | 300 per minute per user |
| Auth endpoints | 10 per minute per IP and identifier |
| Checkout | 10 per minute per user |
| JSON body | 1 MB |
| Headers | 16 KB |
| Multipart uploads | Not proxied; media uses object storage directly |
| Response page | 100 items |

## 14. Documentation and change management

| Rule | Detail |
|---|---|
| OpenAPI | Each service publishes an OpenAPI 3 document; the gateway may aggregate them |
| Source of truth | The service document in this package plus the generated OpenAPI must agree; a mismatch is a defect |
| Review | API changes are reviewed by the owning service owner and the consuming frontend or service owner |
| Announcement | Consumers are notified before a breaking change; the old version remains until migration completes |
| Contract tests | Consumers test against the producer's OpenAPI; event consumers test against the documented payload |
| Version log | Breaking changes are recorded in the service document's history and the master document |

Checklist before publishing a new endpoint:

1. Path and verb follow §3.
2. Request and response use the envelope and error model.
3. Authentication and authorisation are stated.
4. Validation rules and limits are stated.
5. Pagination, filtering and sorting are defined if it is a list.
6. Status codes cover success, validation, authorisation, conflict and dependency failure.
7. Idempotency is defined if the endpoint creates money, stock or orders.
8. The service document and OpenAPI are updated together.
