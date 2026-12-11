# 01 – Auth APIs (`slicko-auth`)

Base: `/api/v1/auth`. Gateway route: `Path=/api/v1/auth/**` → `lb://slicko-auth`.
Admin role routes: `/api/v1/admin/roles/**`, `/api/v1/admin/permissions/**` → `lb://slicko-auth`.

## Endpoints

| # | Method | Path | Auth | Notes |
|---|---|---|---|---|
| 1 | POST | `/register` | Public | Creates a CUSTOMER in PENDING status |
| 2 | POST | `/login` | Public | Returns token pair |
| 3 | POST | `/refresh` | Public | Rotates refresh token |
| 4 | POST | `/logout` | Bearer | Revokes the supplied refresh token |
| 5 | POST | `/logout-all` | Bearer | Revokes all refresh tokens |
| 6 | GET | `/me` | Bearer | Current identity |
| 7 | POST | `/password/forgot` | Public | Always 202 |
| 8 | POST | `/password/reset` | Public | Consumes reset token |
| 9 | POST | `/password/change` | Bearer | Current + new password |
| 10 | POST | `/verify/email` | Public | Consumes verification token |
| 11 | POST | `/verify/email/resend` | Bearer | New verification link |
| 12 | GET | `/admin/roles` | SUPER_ADMIN | List roles |
| 13 | POST | `/admin/roles` | SUPER_ADMIN | Create role |
| 14 | PUT | `/admin/users/{userId}/roles` | SUPER_ADMIN | Replace user roles |

---

## 1. Register

`POST /api/v1/auth/register` — public.

Request:

```json
{
  "email": "priya@example.com",
  "password": "ChangeMe-12345",
  "firstName": "Priya",
  "lastName": "Sharma"
}
```

| Field | Type | Required | Rules |
|---|---|---|---|
| email | string | yes | valid email, max 320 |
| password | string | yes | 10–72 characters |
| firstName | string | yes | 1–60 |
| lastName | string | yes | 1–60 |

Response `201`:

```json
{
  "data": {
    "userId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "email": "priya@example.com",
    "status": "PENDING",
    "emailVerified": false,
    "roles": ["CUSTOMER"],
    "accessToken": "eyJraWQiOi...",
    "refreshToken": "n0e8...",
    "expiresIn": 900
  },
  "meta": { "correlationId": "..." }
}
```

Statuses: `201`, `409` (email exists), `422`.

Frontend notes: store both tokens. The user can browse immediately but email verification
and seller features need the verified/approved state.

## 2. Login

`POST /api/v1/auth/login` — public.

```json
{ "email": "priya@example.com", "password": "ChangeMe-12345" }
```

Response `200`: same `TokenResponse` as register.

Statuses: `200`, `401` (bad credentials), `423` is **not** used — locked accounts return `401`,
`422`.

## 3. Refresh

`POST /api/v1/auth/refresh` — public.

```json
{ "refreshToken": "n0e8..." }
```

`refreshToken` must be 32–512 characters. Response `200`: a new `TokenResponse`.
The old refresh token is invalid after rotation. Statuses: `200`, `401`, `422`.

## 4. Logout

`POST /api/v1/auth/logout` — Bearer.

Body is optional:

```json
{ "refreshToken": "n0e8..." }
```

Response `204`. If the body is missing the access token is not revoked (it expires in 15 minutes).

## 5. Logout all sessions

`POST /api/v1/auth/logout-all` — Bearer. Response `204`.

## 6. Current user

`GET /api/v1/auth/me` — Bearer.

Response `200`:

```json
{
  "data": {
    "userId": "3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
    "email": "priya@example.com",
    "status": "ACTIVE",
    "emailVerified": true,
    "roles": ["CUSTOMER"],
    "permissions": ["product:read"],
    "sellerStatus": null
  }
}
```

`sellerStatus` is currently always `null`; read the seller profile instead (file 03).
`roles` values: `SUPER_ADMIN`, `ADMIN`, `SUPPORT`, `CUSTOMER`, `SELLER`.

## 7–9. Passwords

`POST /password/forgot` body `{ "email": "..." }` → `202`, always, even for unknown emails.

`POST /password/reset` body:

```json
{ "token": "reset-token", "newPassword": "NewPass-12345" }
```

→ `204`. Statuses: `204`, `422` (weak password), `400/422` (bad or expired token).

`POST /password/change` (Bearer):

```json
{ "currentPassword": "old", "newPassword": "NewPass-12345" }
```

→ `204`. Statuses: `204`, `401` (wrong current password is reported as 401 by the service),
`422`.

## 10–11. Email verification

`POST /verify/email` public body `{ "token": "..." }` → `200`:

```json
{ "data": "verified", "meta": { "correlationId": "..." } }
```

`POST /verify/email/resend` Bearer → `204`.

## 12–14. Roles (SUPER_ADMIN)

`GET /api/v1/admin/roles` → `200` with a list of:

```json
{ "id": 5, "code": "SELLER", "name": "SELLER", "description": null }
```

`POST /api/v1/admin/roles` body:

```json
{ "code": "OPS_MANAGER", "name": "Operations Manager", "description": "Optional" }
```

`code` must match `^[A-Z][A-Z0-9_]{2,39}$`. → `201` with a `RoleResponse`.

`PUT /api/v1/admin/users/{userId}/roles` body:

```json
{ "roles": ["CUSTOMER", "SELLER"], "reason": "Approved seller" }
```

`roles` must not be empty. → `200` with no body.

Statuses: `200/201`, `401`, `403`, `409` (duplicate role code), `422`.

## JWT claims

```json
{
  "iss": "slicko-auth",
  "aud": ["slicko"],
  "sub": "<user UUID>",
  "roles": ["CUSTOMER"],
  "permissions": ["product:read"],
  "token_type": "access",
  "exp": 1765000000,
  "jti": "..."
}
```

No `sellerId`. The seller portal must call `GET /api/v1/sellers/me` to get the seller id.
