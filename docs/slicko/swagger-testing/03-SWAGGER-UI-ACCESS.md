# 03 — Swagger UI Access

This file explains how to use Swagger UI. No screenshots are used. Follow the text steps.

## Open Swagger UI for a service

Each business service serves its own Swagger UI at:

```
http://localhost:<port>/swagger-ui/index.html
```

Example for catalog: `http://localhost:8084/swagger-ui/index.html`.
The raw OpenAPI JSON is at `http://localhost:<port>/v3/api-docs`.

- If the page does not load, the service is down or `SWAGGER_ENABLED=false` for that service.
- Order (8087) has Swagger **off by default**. Start it with `SWAGGER_ENABLED=true`.
- The gateway (8080) has **no Swagger UI** and no combined document. Do not look for one there.

## Find an API in Swagger UI

1. Open the service Swagger UI.
2. Use the search box (top right) or scan the grouped tags. Most services group operations by controller tag (for example `Authentication`, `Profile`, `Addresses`).
3. Click an operation to expand it. You will see the method, the path, parameters, the request body schema and the responses.

## Read the request schema before you execute

1. Click **Try it out**.
2. For a JSON body, open the **Request body** schema or the **Example Value** tab. Copy the example, then replace the sample values with your test values.
3. Check required fields. Validation runs on the server and returns `422 VALIDATION_FAILED` with one `errors[]` entry per wrong field. The field rules (length, pattern, minimum) are in the service test file.
4. For path and query parameters, Swagger shows them as inputs. Fill every required parameter.

## Authorize with a JWT

1. Log in first (see [04-AUTHENTICATION-AND-AUTHORIZATION](04-AUTHENTICATION-AND-AUTHORIZATION.md)) and copy the `accessToken` from the login response.
2. Click the **Authorize** button (padlock) at the top of the Swagger page.
3. Paste the token. Paste only the token value. Swagger adds `Authorization: Bearer <token>` for you.
4. Click **Authorize**, then **Close**. The padlock on each operation shows it will send the token.
5. To test as a different user, log in as that user, copy the new token, and authorize again. Repeat for every role.

If the service has no Authorize button, type the header manually: in operations with no header
inputs, you cannot add `Authorization` in the UI. In that case use `curl` or clear and re-open
Swagger after login. Most Slicko services expose a bearer scheme, so the button exists.

## Execute GET, POST, PUT, PATCH and DELETE

The flow is the same for every method:

1. Expand the operation, click **Try it out**.
2. Fill path parameters, query parameters and (for POST/PUT/PATCH) the JSON body.
3. Click **Execute**.
4. Read the result panel: response status code, response headers, response body.
5. Copy the IDs from the response body into the next test case. Do not guess IDs.

Notes per method:

- **GET** — no body. Check query filters, pagination (`page`, `size`) and sorting where the service file lists them.
- **POST** — creates data or triggers an action (login, approve, submit, verify). Check the returned status (commonly 200 or 201).
- **PUT** — full replace (profile, address, roles, preferences, templates). Send all fields, not only changed ones.
- **PATCH** — partial update (profile, seller-order status, shipment, image primary, variant default/deactivate). Send only the fields to change.
- **DELETE** — removes data (cart item, address, document, product attribute value). A second identical DELETE normally returns 404.

## Read the response

Success responses use one envelope everywhere:

```json
{
  "data": { "...": "endpoint payload" },
  "meta": { "correlationId": "...", "page": null, "size": null, "totalElements": null, "totalPages": null }
}
```

Paginated lists put page data in `meta` (`page`, `size`, `totalElements`, `totalPages`).
Shipping and notification use their own paged shape: `{"data": [...], "meta": {"correlationId": "...", "page": 0, "size": 20, "totalElements": 0, "totalPages": 0}}`.

Error responses use this shape. Read `status`, `code` and `message` first, then `errors[]`:

```json
{
  "timestamp": "2026-12-11T10:00:00Z",
  "status": 422,
  "code": "VALIDATION_FAILED",
  "message": "Request validation failed",
  "path": "/api/v1/cart/items",
  "correlationId": "...",
  "errors": [ { "field": "quantity", "message": "Minimum quantity is 1" } ]
}
```

Error codes in the code (`slicko-common` `ErrorCode`): `VALIDATION_FAILED` (422),
`UNAUTHENTICATED` (401), `FORBIDDEN` (403), `NOT_FOUND` (404), `CONFLICT` (409),
`VERSION_CONFLICT` (409), `INSUFFICIENT_STOCK` (409), `INVALID_STATE_TRANSITION` (409),
`PAYMENT_SIGNATURE_INVALID` (400), `RATE_LIMITED` (429), `UPSTREAM_UNAVAILABLE` (503),
`INTERNAL_ERROR` (500), `COUPON_INVALID` (422, defined but no coupon API exists).

Gateway circuit-breaker fallback returns 503 (`UPSTREAM_UNAVAILABLE`, "Service temporarily unavailable").
Rate limiting returns 429 (`RATE_LIMITED`) on the gateway.

## Test direct vs gateway

- **Direct test:** Swagger base URL `http://localhost:<service-port>`. This proves the service itself.
- **Gateway test:** same path on `http://localhost:8080`. This proves routing, gateway JWT checks,
  rate limits and header stripping (the gateway removes `X-Caller-Service`, `X-Internal-Service-Token` and `X-User-Id` from client requests).

A clean test run checks both. In the tracker, mark *Gateway Verified* only after the gateway call passes.

## Diagnose common status codes

| Status | Meaning here | What to check first |
|---|---|---|
| 401 | No token, expired token (access token lives 900 seconds = 15 minutes), or bad internal token | Log in again. For `/internal/**`, check `INTERNAL_SERVICE_TOKEN` (32+ chars, same everywhere). |
| 403 | Authenticated but not allowed (wrong role/permission, or another user's data) | Check the role and permission in the service file. Log in with the correct account. |
| 404 | Wrong path, wrong ID, or no gateway route for that path | Compare the path with the service file and the gateway route map in [02-ENVIRONMENT-AND-SERVICE-SETUP](02-ENVIRONMENT-AND-SERVICE-SETUP.md). |
| 409 | Conflict: duplicate data, wrong state transition, idempotency body mismatch, insufficient stock | Read `code` and `message`. Check current state with a GET first. |
| 422 | Validation failed | Read `errors[]`. Fix the field named there. |
| 429 | Rate limited by the gateway | Slow down. Wait and retry. |
| 503 | Downstream down, circuit breaker open, or Eureka lag after restart | Check the target service health in Eureka. Wait ~30s after restart and retry. |
