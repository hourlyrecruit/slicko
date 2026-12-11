# 00 – API Guide

## 1. Base URL

| Environment | Base URL |
|---|---|
| Local (gateway) | `http://localhost:8080` |
| Direct service (debug only) | service port, e.g. `http://localhost:8081` for auth |

The gateway routes `lb://SERVICE-ID` through Eureka. The frontend only uses the gateway.

## 2. Ports and service ids

| Service | Eureka id | Port |
|---|---|---|
| Auth | `slicko-auth` | 8081 |
| User | `slicko-user` | 8082 |
| Seller | `slicko-seller` | 8083 |
| Catalog | `slicko-catalog` | 8084 |
| Inventory | `slicko-inventory` | 8085 |
| Cart | `slicko-cart` | 8086 |
| Order | `slicko-order` | 8087 |
| Payment | `slicko-payment` | 8088 |
| Commission | `slicko-commission` | 8089 |
| Shipping | `slicko-shipping` | 8090 |
| Notification | `slicko-notification` | 8091 |
| Gateway | `slicko-gateway` | 8080 |
| Eureka | `slicko-eureka` | 8761 |

## 3. Headers

| Header | When | Notes |
|---|---|---|
| `Authorization: Bearer <accessToken>` | Every protected call | JWT, RS256, 15-minute access token |
| `Content-Type: application/json` | Bodies | Always JSON |
| `Accept: application/json` | Recommended | |
| `X-Correlation-Id` | Optional | 8–64 chars, letters/digits/hyphen. The gateway generates one if absent and returns it in the response. |
| `Idempotency-Key` | `POST /api/v1/checkout` and admin refunds | 1–128 chars for checkout, 1–64 chars for payment/refund |

The gateway removes inbound `X-Caller-Service`, `X-User-Id` and `X-Internal-Token` headers.
The frontend never sends them.

## 4. Success envelope

Most JSON services return:

```json
{
  "data": { },
  "meta": {
    "correlationId": "4d2f1c0e-8a6b-4c1f-9a1b-2c3d4e5f6a7b",
    "page": 0,
    "size": 20,
    "totalElements": 128,
    "totalPages": 7
  }
}
```

- `meta` always has `correlationId`.
- Paging fields are present only when the service builds a paged meta.
- Endpoints that return `204 No Content` have no body.

Some endpoints return a raw payload or a Spring `Page`. Each file marks this with
**Response shape**. Do not assume the envelope everywhere.

## 5. Error envelope

```json
{
  "timestamp": "2026-12-10T10:00:05Z",
  "status": 422,
  "code": "VALIDATION_FAILED",
  "message": "Request validation failed",
  "path": "/api/v1/users/me",
  "correlationId": "4d2f1c0e-8a6b-4c1f-9a1b-2c3d4e5f6a7b",
  "errors": [
    { "field": "phone", "message": "size must be between 8 and 20" }
  ]
}
```

Gateway-originated errors use the same shape (`GatewayError`).

### Error codes

| Code | HTTP | Meaning |
|---|---|---|
| `VALIDATION_FAILED` | 422 | Bean validation or business validation failed |
| `UNAUTHENTICATED` | 401 | Missing, expired or invalid token |
| `FORBIDDEN` | 403 | Authenticated but not allowed, or not the owner |
| `NOT_FOUND` | 404 | Resource does not exist or is not visible |
| `CONFLICT` | 409 | Duplicate, idempotency reuse with a different body, active payment exists |
| `VERSION_CONFLICT` | 409 | Optimistic lock failure |
| `INSUFFICIENT_STOCK` | 409 | Reservation cannot be satisfied |
| `INVALID_STATE_TRANSITION` | 409 | Status change is not allowed |
| `COUPON_INVALID` | 422 | Coupon rejected |
| `PAYMENT_SIGNATURE_INVALID` | 400 | Razorpay signature failed |
| `RATE_LIMITED` | 429 | Gateway rate limiter |
| `UPSTREAM_UNAVAILABLE` | 503 | Service down or circuit breaker open |
| `INTERNAL_ERROR` | 500 | Unexpected error |

Malformed JSON, wrong types and bad query parameters also return 422 `VALIDATION_FAILED`
from the shared handler.

## 6. Pagination

- Pages are zero-based.
- Default size is 20 unless the endpoint says otherwise (admin payments: 25).
- Maximum size is 100. Larger values are clamped or rejected with 422.
- Sort syntax differs by service:
  - Catalog/order/user: `page`, `size`, optional `sort` handled by Spring (`sort=field,asc`).
  - Seller/commission: `sort` is a field name, optional `,asc|desc`.
  - Shipping/notification: `page`, `size` only.

## 7. Rate limits

The gateway uses a Redis token bucket keyed by client IP.

| Route | Replenish | Burst |
|---|---|---|
| Default | 1 req/s | 100 |
| `/api/v1/auth/**` | 1 req/s | 10 |
| `/api/v1/checkout` | 1 req/s | 10 |

On limit: `429` with `Retry-After`.

## 8. Authentication model

- Register and login return `accessToken` and `refreshToken`.
- Access token TTL: 900 seconds (15 minutes).
- Refresh token is rotated on every `/auth/refresh` call.
- Roles come from the `roles` claim, permissions from the `permissions` claim.
- The auth service issues `roles` and `permissions` only. There is **no `sellerId` claim**.
  Seller identity is resolved by the seller service from the authenticated user.

## 9. CORS

Allowed origins: `http://localhost:4200`, `http://localhost:4201`, `http://localhost:4202`
(override with `PORTAL_ORIGINS`). Allowed headers: `Authorization`, `Content-Type`,
`X-Correlation-Id`, `Idempotency-Key`, `Accept`. Exposed: `X-Correlation-Id`, `Retry-After`.
Credentials allowed.

## 10. Blocked paths

The gateway returns `404` for:

- `/internal/**`
- `/actuator/**`
- `/api/v0/**` and any `/api/` that is not `/api/v1/`
- `/api/v1/webhooks/*` except `/api/v1/webhooks/razorpay`

The frontend must never call internal or webhook endpoints.

## 11. Money and time

- Paise: integer, INR only. `125000` = ₹1,250.00.
- Percentages/rates: basis points (`rateBps`). `1200` = 12.00%.
- Dates: `Instant` (e.g. `2026-12-10T10:00:05Z`) or `OffsetDateTime` for profiles/addresses.
- Local dates (settlement periods, delivery estimates): `YYYY-MM-DD`.
