# API Gateway

**Type:** infrastructure component, not a business microservice.

**Purpose:** the single public entry point for all three Angular portals. It routes, authenticates at the edge, applies coarse authorisation, enforces CORS and rate limits, attaches correlation identifiers and normalises upstream failures.

**Related:** [system-architecture.md](system-architecture.md) · [../04-INTEGRATION/api-contracts.md](../04-INTEGRATION/api-contracts.md) · [../02-SERVICE-DOCUMENTATION/auth-service.md](../02-SERVICE-DOCUMENTATION/auth-service.md)

## Table of contents

1. [Responsibilities](#1-responsibilities)
2. [Non-responsibilities](#2-non-responsibilities)
3. [Route table](#3-route-table)
4. [Filter chain](#4-filter-chain)
5. [Authentication and authorisation at the edge](#5-authentication-and-authorisation-at-the-edge)
6. [Rate limiting](#6-rate-limiting)
7. [Correlation IDs](#7-correlation-ids)
8. [Error normalisation](#8-error-normalisation)
9. [CORS, size limits and timeouts](#9-cors-size-limits-and-timeouts)
10. [Configuration model](#10-configuration-model)
11. [Observability](#11-observability)
12. [Testing](#12-testing)
13. [Explicitly blocked paths](#13-explicitly-blocked-paths)

---

## 1. Responsibilities

| Responsibility | Detail |
|---|---|
| Routing | Map `/api/v1/**` to the owning service by path prefix |
| Edge authentication | Validate JWT signature, expiry, issuer, audience and token type |
| Coarse authorisation | Reject obviously unauthorised role/path combinations before forwarding |
| CORS | Allow only the configured portal origins |
| Rate limiting | Per-IP for anonymous traffic, per-user for authenticated traffic |
| Correlation | Accept or generate `X-Correlation-Id`; propagate to the chosen service |
| Request size limits | Reject oversized bodies and header blocks |
| Error normalisation | Convert gateway-level failures into the standard error body |
| Upstream protection | Timeouts, connection limits, optional circuit breaking |
| API documentation surface | Optionally aggregate service OpenAPI documents `Proposed` |

## 2. Non-responsibilities

| Not done at the gateway | Where it belongs |
|---|---|
| Business validation (price, stock, eligibility) | The owning service |
| Ownership checks ("is this order mine?") | Order Service service layer |
| Data aggregation across services | The owning service or the client |
| Response caching of prices or stock | Nowhere; would create stale money/stock data |
| Database access | No data store is attached to the gateway |
| Event publishing or consumption | Producing services |
| Serving static assets | The Angular hosting layer, not the API gateway |

## 3. Route table

All public routes are versioned under `/api/v1`. Route order matters: the most specific predicate wins.

| Route id | Path predicate | Target service | Auth | Coarse roles |
|---|---|---|---|---|
| `auth-public` | `/api/v1/auth/register`, `/api/v1/auth/login`, `/api/v1/auth/refresh`, `/api/v1/auth/logout`, `/api/v1/auth/password/**`, `/api/v1/auth/verify/**` | auth-service | Mixed (see §5) | anonymous or any |
| `auth-admin` | `/api/v1/admin/roles/**`, `/api/v1/admin/permissions/**` | auth-service | JWT | `SUPER_ADMIN` |
| `auth` | `/api/v1/auth/**` | auth-service | JWT | any authenticated |
| `users` | `/api/v1/users/**` | user-service | JWT | `CUSTOMER`, `SELLER`, admin read scope |
| `sellers-admin` | `/api/v1/admin/sellers/**` | seller-service | JWT | `ADMIN`, `SUPER_ADMIN`, `SUPPORT` (read) |
| `sellers` | `/api/v1/sellers/**` | seller-service | JWT | any authenticated; seller actions require `SELLER` |
| `catalog-admin` | `/api/v1/admin/products/**`, `/api/v1/admin/categories/**`, `/api/v1/admin/brands/**` | catalog-service | JWT | `ADMIN`, `SUPER_ADMIN` |
| `catalog-seller` | `/api/v1/seller/products/**` | catalog-service | JWT | `SELLER` |
| `catalog-public` | `/api/v1/products/**`, `/api/v1/categories/**`, `/api/v1/brands/**` | catalog-service | Optional | anonymous allowed for GET; mutations require role |
| `inventory-seller` | `/api/v1/inventory/**` | inventory-service | JWT | `SELLER`, `ADMIN` |
| `cart` | `/api/v1/cart/**`, `/api/v1/wishlist/**` | cart-service | JWT | `CUSTOMER` (and any authenticated buyer) |
| `checkout` | `/api/v1/checkout` | order-service | JWT | `CUSTOMER` |
| `orders` | `/api/v1/orders/**` | order-service | JWT | owner or admin scope |
| `seller-orders` | `/api/v1/seller-orders/**` | order-service | JWT | `SELLER` |
| `payments-webhook` | `/api/v1/webhooks/razorpay` | payment-service | None (signature-verified) | anonymous |
| `payments` | `/api/v1/payments/**` | payment-service | JWT | owner or `ADMIN` |
| `commissions` | `/api/v1/commissions/**` | commission-service | JWT | `SELLER` own, `ADMIN` all |
| `settlements` | `/api/v1/settlements/**` | commission-service | JWT | `ADMIN`, `SUPER_ADMIN`; `SELLER` read own |
| `shipping` | `/api/v1/shipments/**` | shipping-service | JWT | `SELLER` own, `ADMIN`, `SUPPORT` read |
| `tracking` | `/api/v1/orders/{orderId}/tracking` | shipping-service | JWT | order owner, admin scope |
| `notifications` | `/api/v1/notifications/**` | notification-service | JWT | own notifications; `ADMIN` all |

Path variables are matched by the gateway as-is; the gateway does not resolve IDs or check ownership.

## 4. Filter chain

```mermaid
flowchart LR
    A["Request"] --> B["1. CorrelationIdFilter<br/>read or generate X-Correlation-Id"]
    B --> C["2. CorsFilter<br/>origin allowlist"]
    C --> D["3. RequestSizeFilter<br/>body and header limits"]
    D --> E["4. RateLimitFilter<br/>Redis token bucket"]
    E --> F["5. JwtAuthenticationFilter<br/>signature, exp, iss, aud"]
    F --> G["6. CoarseAuthorizationFilter<br/>path + role matrix"]
    G --> H["7. RouteFilter<br/>choose upstream"]
    H --> I["8. UpstreamTimeoutFilter"]
    I --> J["Upstream service"]
    J --> K["9. ErrorNormalizer<br/>on failure"]
```

Order is fixed. Rate limiting runs before token parsing so unauthenticated floods are cheap to reject; authentication runs before authorisation; correlation is first so every later failure can be traced.

## 5. Authentication and authorisation at the edge

### 5.1 Public endpoints

| Endpoint | Why public |
|---|---|
| `POST /api/v1/auth/register` | New user has no token |
| `POST /api/v1/auth/login` | Issues the token |
| `POST /api/v1/auth/refresh` | Uses the refresh token in the body, not a bearer access token |
| `POST /api/v1/auth/password/forgot`, `POST /api/v1/auth/password/reset` | User has no session |
| `POST /api/v1/auth/verify/email` | Verification link from email |
| `GET /api/v1/products/**`, `/categories/**`, `/brands/**` | Public browsing |
| `POST /api/v1/webhooks/razorpay` | Verified by signature, not by user token |

Everything else requires a valid access token.

### 5.2 Edge checks

| Check | Failure |
|---|---|
| Signature valid against the auth service's public key | `401 UNAUTHENTICATED` |
| `exp` in the future, with small clock skew | `401 TOKEN_EXPIRED` |
| `iss` equals the configured issuer | `401 INVALID_TOKEN` |
| `aud` contains the API audience | `401 INVALID_TOKEN` |
| `token_type` equals `access` | `401 INVALID_TOKEN` |
| Role/path matrix satisfied | `403 FORBIDDEN` |

The gateway performs **coarse** checks only. Fine-grained ownership (this customer's order, this seller's product) is always checked again in the service.

### 5.3 Token propagation

The gateway forwards the original `Authorization` header unchanged. It does not mint service tokens for user requests. Services re-validate the same token.

## 6. Rate limiting

| Traffic class | Key | Limit `Proposed` | Burst |
|---|---|---|---|
| Anonymous, general | Client IP | 100 requests/minute | 20 |
| Authenticated, general | `sub` | 300 requests/minute | 50 |
| Auth endpoints (`login`, `register`, `password/forgot`) | Client IP + username hash | 10 requests/minute | 3 |
| Webhook endpoint | Client IP + gateway event signature presence | 600 requests/minute | 100 |
| Checkout | `sub` | 10 requests/minute | 2 |

Implementation `Proposed`: Redis token bucket with a fixed key prefix per class. Exceeding a limit returns `429 RATE_LIMIT_EXCEEDED` with `Retry-After`. Values are configuration and remain `Pending Decision` PD-38.

## 7. Correlation IDs

- If the client supplies `X-Correlation-Id` and it is a valid UUID (or 8–64 safe characters), keep it.
- Otherwise generate a UUIDv4.
- Always return `X-Correlation-Id` on the response, including errors.
- Forward to the service and to Kafka via the event envelope's `correlationId`.
- The gateway logs one line per request: method, path, status, duration, correlation ID, user ID (if known). It never logs tokens, bodies or query strings containing sensitive values.

## 8. Error normalisation

Gateway-originated errors use the same body as services:

```json
{
  "timestamp": "2026-12-08T10:00:00Z",
  "status": 429,
  "code": "RATE_LIMIT_EXCEEDED",
  "message": "Too many requests",
  "path": "/api/v1/auth/login",
  "correlationId": "3f1c9a52-8d1e-4a44-9a4e-8f0b0c7d2a11",
  "fieldErrors": []
}
```

| Condition | Status | Code |
|---|---|---|
| Missing/invalid token | 401 | `UNAUTHENTICATED` |
| Expired token | 401 | `TOKEN_EXPIRED` |
| Insufficient role for path | 403 | `FORBIDDEN` |
| Unknown public path | 404 | `NOT_FOUND` |
| Rate limit exceeded | 429 | `RATE_LIMIT_EXCEEDED` |
| Body too large | 413 | `PAYLOAD_TOO_LARGE` |
| Upstream timeout | 504 | `UPSTREAM_TIMEOUT` |
| Upstream unreachable / circuit open | 503 | `SERVICE_UNAVAILABLE` |
| Upstream returned its own error | Passed through unchanged | Service-defined |

Pass-through rule: a well-formed service error body is returned untouched, with `X-Correlation-Id` added if missing. The gateway never rewrites a service's business error into a generic one.

## 9. CORS, size limits and timeouts

| Setting | Value `Proposed` |
|---|---|
| Allowed origins | Configured list of portal origins (customer, seller, admin) per environment; no wildcard with credentials |
| Allowed methods | `GET, POST, PUT, PATCH, DELETE, OPTIONS` |
| Allowed headers | `Authorization, Content-Type, X-Correlation-Id, Idempotency-Key, Accept` |
| Exposed headers | `X-Correlation-Id`, `Retry-After` |
| Credentials | Allowed only for the exact configured origins |
| Preflight cache | 600 s |
| Max request body | 1 MB for JSON; media uploads do not pass through the gateway |
| Max header size | 16 KB |
| Connect timeout | 1 s |
| Response timeout | 10 s (8 s for payment creation, 5 s for internal-heavy checkout calls) |
| Max concurrent connections per route | Configured pool; no unbounded growth |

## 10. Configuration model

```yaml
# Illustrative - values are configuration, not contract
spring:
  cloud:
    gateway:
      default-filters:
        - AddRequestHeader=X-Gateway, slicko-api-gateway
      routes:
        - id: checkout
          uri: ${services.order.url}
          predicates:
            - Path=/api/v1/checkout
        # ... one entry per route id in the route table
slicko:
  cors:
    allowed-origins: ${PORTAL_ORIGINS}
  jwt:
    issuer: ${JWT_ISSUER}
    audience: ${JWT_AUDIENCE}
    public-key-location: ${JWT_PUBLIC_KEY}
  rate-limit:
    anonymous-per-minute: 100
    authenticated-per-minute: 300
    auth-per-minute: 10
```

Service discovery uses Netflix Eureka (`slicko-eureka`). Gateway routes use `lb://SERVICE-ID` (confirmed; supersedes PD-34).

## 11. Observability

| Signal | Detail |
|---|---|
| Access log | One structured line per request: timestamp, method, path, status, duration, correlation ID, user ID, route id |
| Metrics | Request count, latency histogram, 4xx/5xx counts, rate-limit rejections, upstream failures per route `Proposed` |
| Health | `/actuator/health` on the management port; not exposed publicly |
| Trace context | Correlation ID propagation only; no tracing backend selected (PD-39) |

## 12. Testing

| Test | Expectation |
|---|---|
| Route tests | Each route id reaches the intended service with path preserved |
| Public path tests | Anonymous access allowed only for the public list in §5.1 |
| Token tests | Missing, malformed, expired, wrong issuer, wrong audience, wrong token type all return `401` |
| Authorisation tests | A `CUSTOMER` token on `/api/v1/admin/**` returns `403` |
| Internal path tests | `/internal/v1/**` returns `404` from the public listener |
| CORS tests | Allowed origin gets headers; unknown origin does not |
| Rate-limit tests | Exceeding a bucket returns `429` with `Retry-After` |
| Upstream failure tests | Timeout → `504`; refused connection → `503`; both use the standard body |
| Correlation tests | Supplied ID preserved; absent ID generated; response always carries one |
| Size-limit tests | Oversized body → `413` |

## 13. Explicitly blocked paths

| Path pattern | Result | Reason |
|---|---|---|
| `/internal/**` | 404 | Internal service APIs must not be reachable publicly |
| `/actuator/**` | 404 | Management endpoints are operational, not public |
| `/api/v1/**/actuator/**` | 404 | Same |
| Any `/api/v0/**` or unversioned `/api/**` | 404 | Versioning is mandatory |
| `/api/v1/webhooks/**` except the configured provider path | 404 | Only the registered webhook route is exposed |

A blocked path returns the standard error body with `404 NOT_FOUND` and does not reveal whether the underlying service exists.
