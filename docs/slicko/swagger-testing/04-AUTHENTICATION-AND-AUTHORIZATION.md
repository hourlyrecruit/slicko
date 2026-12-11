# 04 — Authentication and Authorization

All Slicko APIs use JWT bearer tokens issued by the auth service (port 8081).
This file explains how tokens work, which roles exist, and how to get each test account.

## How login and tokens work

1. Call `POST /api/v1/auth/login` with `email` and `password` on the auth service
   (direct `http://localhost:8081/api/v1/auth/login` or through the gateway `http://localhost:8080/api/v1/auth/login`).
2. The response `data` contains `userId`, `email`, `status`, `emailVerified`, `roles[]`,
   `accessToken`, `refreshToken` and `expiresInSeconds` (900).
3. Send the access token on every protected call: header `Authorization: Bearer <accessToken>`.
4. The access token lives **900 seconds (15 minutes)**. After that, calls return 401.
   Get a new pair with `POST /api/v1/auth/refresh` and body `{"refreshToken": "..."}`.
   Refresh rotates the refresh token: the old refresh token stops working.
5. `POST /api/v1/auth/logout` revokes the supplied refresh token.
   `POST /api/v1/auth/logout-all` revokes all refresh tokens for the user.

Registration (`POST /api/v1/auth/register`) creates a `CUSTOMER` account in `PENDING` status
and returns a token pair. User status values in code: `PENDING`, `ACTIVE`, `LOCKED`.

## Password rules (from DTO validation)

- Minimum 10 characters, maximum 72 characters (`@Size(min=10, max=72)` on register, reset and change).
- The auth service also rejects weak passwords. A password like a short common word fails
  with 422. Use a strong local test password, for example at least 12 characters with mixed types.
  Never use a real password in tests.

## Roles

Roles in code (`RoleCode` + DB seeds): `SUPER_ADMIN`, `ADMIN`, `SUPPORT`, `CUSTOMER`, `SELLER`.
There are no other roles.

- Registration grants `CUSTOMER` only.
- A seller becomes `SELLER` through the seller approval flow (see [08-SELLER-SERVICE-TESTING](08-SELLER-SERVICE-TESTING.md)).
- Admin and support access come from role grants. A `SUPER_ADMIN` manages roles through
  `PUT /api/v1/admin/users/{userId}/roles` and `POST /api/v1/admin/roles` (SUPER_ADMIN only).

The JWT carries `roles[]` and `permissions[]`. Services map roles to `ROLE_<name>` and
permissions to the raw string. `@PreAuthorize("hasAuthority('x.y')")` checks permissions.
`hasRole('SELLER')` checks the `ROLE_SELLER` authority.

## Permissions used in code

| Permission | Used by |
|---|---|
| `customer.read` | Admin customer search/detail (user service) |
| `seller.review`, `seller.approve` | Admin seller list/detail/history/documents; approve/reject/suspend/reinstate/deactivate and document review need `seller.approve` |
| `order.read.all` | Admin order reads, admin payment list, admin shipment list, serviceability list, admin notification list |
| `order.cancel.any` | Admin order decisions, refunds create/list gate, shipment admin create/status/tracking, serviceability update |
| `refund.approve` | Admin refund list and refund create |
| `commission.manage` | Commission rules create/update/deactivate, commission adjustments |
| `commission.read` | Admin commission list/detail (named `Access.COMMISSION_READ` in code) |
| `settlement.manage` | All admin settlement endpoints |

How to confirm a test account has a permission: call `GET /api/v1/auth/me`. The response lists
`roles[]` and `permissions[]` for the token owner. If a needed permission is missing, a
`SUPER_ADMIN` grants it through role assignment, or you use a seeded admin account. Do not edit the database to bypass this; use the admin APIs or a proper seed.

## Gateway rules (from the gateway permission matrix)

| Path | Rule |
|---|---|
| `OPTIONS /**` | permit all |
| `/actuator/health/**`, `/actuator/info`, `/actuator/prometheus`, `/fallback` | permit all |
| GET `/api/v1/products/**`, `/api/v1/categories/**`, `/api/v1/brands/**` | permit all |
| POST `/api/v1/auth/register`, `/login`, `/refresh`, `/password/**`, `/verify/**` | permit all |
| POST `/api/v1/webhooks/razorpay` | permit all |
| `/api/v1/admin/**` | `SUPER_ADMIN`, `ADMIN`, `SUPPORT` |
| `/api/v1/seller/**` | `SELLER` |
| `/api/v1/inventory/**` | `SELLER`, `ADMIN` |
| `/internal/**` | deny all at the gateway |
| everything else | authenticated |

Direct service calls still enforce the service rules (for example order requires `CUSTOMER`
role on checkout). A gateway pass never replaces the service check.

## Service-to-service calls and the internal token

Services call each other on `/internal/v1/**` with two headers:

- `X-Internal-Service-Token`: the shared secret from `INTERNAL_SERVICE_TOKEN` (32+ characters, same value everywhere).
- `X-Caller-Service`: the calling service name, for example `slicko-order`.

The shared filter (`InternalServiceAuthenticationFilter` in slicko-common) checks the token
first (constant-time compare, fail-closed when missing or short), then checks the caller against
an allowlist. The token alone gives no business permission and never replaces the customer JWT,
permission or ownership checks. The gateway strips both headers (and `X-User-Id`) from client
requests, so a client cannot fake an internal call through the gateway.

For Swagger testing: you normally do not call `/internal/**` endpoints. If you must prove one
is closed, call it with a customer JWT and no internal token and expect 401. See each service
file for its internal endpoints.

## Ownership and authorization test pattern

Most customer endpoints act only on the token owner's data (`resource.userId == jwt.sub`).
To test this, always use two customer accounts (A and B):

1. Create data as Customer A and copy the ID.
2. Call the same endpoint as Customer B.
3. Expected result: 403 or 404 (never Customer A's data). The exact code is stated per endpoint in the service file.

## Settlement four-eyes rule

A settlement can be created and submitted by one admin, but the creator cannot approve it. The API returns 403 with the message "The creator of a settlement cannot approve it". Create or reuse a second admin account with the `SUPER_ADMIN` role for the approve step. The four-eyes rule already exists in code; it applies to approve only (the creator may still cancel a draft).

## Expired token test

1. Log in and copy the access token.
2. Either wait 15 minutes, or use a token from a restarted auth service (auth keys are generated
   per process, so tokens from a previous auth process are invalid after restart).
3. Call `GET /api/v1/auth/me` with the old token. Expected: 401.
4. Log in again and repeat. Expected: 200.

## Test accounts summary

| Account | How to get it | Token gives |
|---|---|---|
| Customer | `POST /api/v1/auth/register` | `CUSTOMER` role |
| Seller | Register, apply as seller, admin approves (adds `SELLER` role) | `SELLER` role + permissions from the role |
| Admin | Seeded admin, or CUSTOMER promoted by SUPER_ADMIN via `PUT /api/v1/admin/users/{userId}/roles` | `ADMIN` role + its permissions |
| Super admin | Seeded `SUPER_ADMIN` | All roles and permissions |
| Support | Role grant by SUPER_ADMIN | `SUPPORT` role (admin reads at the gateway) |

Full step order is in [05-TEST-DATA-PREPARATION](05-TEST-DATA-PREPARATION.md).
Per-endpoint role and permission needs are in the service files 06–16 and in
[`../frontend-api/13-ROLE-PERMISSION-MATRIX.md`](../frontend-api/13-ROLE-PERMISSION-MATRIX.md).
