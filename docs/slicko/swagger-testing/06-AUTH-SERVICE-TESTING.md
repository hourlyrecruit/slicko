# 06 — Auth Service Testing

## Service overview

The auth service owns accounts, login, JWT issuing, refresh tokens, passwords, email
verification and roles/permissions. Every other service trusts its tokens (validated through
the JWKS endpoint). Registration creates `CUSTOMER` users only.

- **Port:** 8081. **Base URL (direct):** `http://localhost:8081`
- **Swagger UI:** `http://localhost:8081/swagger-ui/index.html`
- **OpenAPI JSON:** `http://localhost:8081/v3/api-docs`
- **Gateway base:** `http://localhost:8080` (routes `/api/v1/auth/**` and `/api/v1/admin/roles/**`, `/api/v1/admin/permissions/**`)

## Dependencies

- Postgres (auth database): tables `users`, `roles`, `permissions`, `role_permissions`, `user_roles`, `refresh_tokens`, `password_reset_tokens`, `verification_tokens`, `outbox_events`, `processed_events`. Migrations: `V1__init.sql`, `V2__seller_role_and_processed_events.sql`, `V3__canonical_permission_codes.sql`.
- Eureka registration (port 8761). Other services read `GET /.well-known/jwks.json`.
- Mail settings for forgot/verify emails (local SMTP). Without mail, forgot returns 202 but no email arrives.
- Redis is configured but JWT validation does not depend on it.

## Authentication requirements

Public (no token): register, login, refresh, forgot password, reset password, verify email, JWKS.
Authenticated (any role): me, logout, logout-all, change password, resend verification.
`SUPER_ADMIN` only: role admin endpoints (`hasAuthority('SUPER_ADMIN') or hasRole('SUPER_ADMIN')`).

Access token TTL: 900 seconds. Refresh tokens rotate on every refresh.

## Roles and permissions

Roles: `SUPER_ADMIN`, `ADMIN`, `SUPPORT`, `CUSTOMER`, `SELLER`.
User statuses: `PENDING`, `ACTIVE`, `LOCKED`.
Role admin endpoints require `SUPER_ADMIN`.

## Test accounts needed

Customer A, Customer B, and a SUPER_ADMIN (seeded). See [05-TEST-DATA-PREPARATION](05-TEST-DATA-PREPARATION.md).

## Required test data

- One unused email for register-positive tests.
- The existing customer email + password for login tests.
- A verification token and a password-reset token: these arrive by email. On a local stack without
  mail delivery, read the token from the database (`verification_tokens`, `password_reset_tokens`)
  instead of the inbox. Never use production tokens.

## Common request/response shapes

Success envelope: `{"data": {...}, "meta": {"correlationId": "..."}}`. Error envelope: see [03-SWAGGER-UI-ACCESS](03-SWAGGER-UI-ACCESS.md).

Token pair response (`TokenResponse`): `userId`, `email`, `status`, `emailVerified`, `roles[]`, `accessToken`, `refreshToken`, `expiresInSeconds`.

---

## AUTH-API-001 — Register a customer

- **Method / endpoint:** `POST /api/v1/auth/register`
- **Role / permission:** Public.
- **Headers:** `Content-Type: application/json`
- **Request body** (`RegisterRequest`: email `@Email @Size(max=320)`, password `@Size(10..72)`, firstName/lastName `@Size(1..60)`):

```json
{ "email": "customer.a@test.local", "password": "<strong-local-password>", "firstName": "Asha", "lastName": "Test" }
```

- **Preconditions:** Email not used before.
- **Steps:** 1) Open auth Swagger. 2) Expand Register, Try it out. 3) Send the body. 4) Read the response.
- **Expected status:** 201 (200 if your build returns 200; record the actual code).
- **Expected response:** `data.roles` contains `CUSTOMER`; `data.accessToken` and `data.refreshToken` present; `data.expiresInSeconds` = 900.
- **Database verification:** `select id, email, status from users where email = 'customer.a@test.local';` → one row; `user_roles` has the CUSTOMER role; one `refresh_tokens` row exists.
- **Business outcome:** New CUSTOMER account exists and can call authenticated APIs.

Negative: invalid email → 422 `VALIDATION_FAILED` with `errors[email]`. Short password (under 10 chars) → 422. Weak password → 422. Duplicate email → 409 or 422 (record actual `code`).
Authorization: no token needed; a random customer token in the header does not change the result.
Cleanup: delete the test user rows (`refresh_tokens`, `user_roles`, `users`) on local stacks only.

## AUTH-API-002 — Login

- **Method / endpoint:** `POST /api/v1/auth/login`
- **Role / permission:** Public.
- **Headers:** `Content-Type: application/json`
- **Request body** (`LoginRequest`: email, password, both `@NotBlank`):

```json
{ "email": "customer.a@test.local", "password": "<strong-local-password>" }
```

- **Preconditions:** AUTH-API-001 passed.
- **Steps:** Send the body in Swagger (no Authorize needed). Copy `accessToken`.
- **Expected status:** 200.
- **Expected response:** token pair as in AUTH-API-001; `emailVerified` reflects account state.
- **Database verification:** a new `refresh_tokens` row for the user.
- **Business outcome:** Access token valid for 900 seconds.

Negative: wrong password → 401. Unknown email → 401 (same message; do not leak which one failed). Empty password → 422.
Duplicate/login-twice: each login creates a new refresh token; old access tokens stay valid until expiry.

## AUTH-API-003 — Current user (me)

- **Method / endpoint:** `GET /api/v1/auth/me`
- **Role / permission:** Authenticated (any role).
- **Headers:** `Authorization: Bearer <accessToken>`
- **Preconditions:** Logged in (AUTH-API-002).
- **Steps:** Authorize in Swagger with the customer token, execute Me.
- **Expected status:** 200.
- **Expected response** (`MeResponse`): `userId`, `email`, `status`, `emailVerified`, `roles[]`, `permissions[]`, `sellerStatus`.
- **Database verification:** values match the `users` row.
- **Business outcome:** Token identity confirmed; use this to verify roles/permissions before role-gated tests.

Negative: no token → 401. Expired token (wait 15 min or use a token from a restarted auth service) → 401. Tampered token → 401.
Authorization: a second customer's token returns that second customer's identity only.

## AUTH-API-004 — Refresh token (rotation)

- **Method / endpoint:** `POST /api/v1/auth/refresh`
- **Role / permission:** Public (refresh token in body).
- **Headers:** `Content-Type: application/json`
- **Request body** (`RefreshRequest`: refreshToken `@NotBlank @Size(32..512)`):

```json
{ "refreshToken": "<refresh-token-from-login>" }
```

- **Preconditions:** Logged in; keep the current refresh token.
- **Steps:** Send the body. Save the new pair. Send the OLD refresh token again.
- **Expected status:** 200 first call; 401 second call with the old token.
- **Expected response:** new `accessToken` + new `refreshToken`.
- **Database verification:** old `refresh_tokens` row revoked/rotated; new row present.
- **Business outcome:** Session continues; stolen old refresh token is useless.

Negative: empty token → 422. After `logout` (AUTH-API-005) the same refresh token → 401.

## AUTH-API-005 — Logout

- **Method / endpoint:** `POST /api/v1/auth/logout`
- **Role / permission:** Authenticated.
- **Headers:** `Authorization: Bearer <accessToken>`, `Content-Type: application/json`
- **Request body** (`LogoutRequest`: refreshToken, optional):

```json
{ "refreshToken": "<refresh-token-from-login>" }
```

- **Preconditions:** Logged in.
- **Steps:** Authorize, send the body, then try AUTH-API-004 with the same refresh token.
- **Expected status:** 200 or 204 (record actual).
- **Expected response:** empty or standard envelope.
- **Database verification:** the `refresh_tokens` row is revoked.
- **Business outcome:** That refresh token can no longer create access tokens. The access token itself stays valid until its 900s expiry (stateless JWT).

## AUTH-API-006 — Logout all sessions

- **Method / endpoint:** `POST /api/v1/auth/logout-all`
- **Role / permission:** Authenticated.
- **Headers:** `Authorization: Bearer <accessToken>`
- **Preconditions:** Logged in twice (two refresh tokens exist).
- **Steps:** Call logout-all, then refresh with either old token.
- **Expected status:** 200 or 204 (record actual). Refresh afterwards → 401 for both tokens.
- **Database verification:** all `refresh_tokens` rows for the user are revoked.
- **Business outcome:** All sessions end.

## AUTH-API-007 — Forgot password

- **Method / endpoint:** `POST /api/v1/auth/password/forgot`
- **Role / permission:** Public.
- **Headers:** `Content-Type: application/json`
- **Request body** (`ForgotPasswordRequest`: email `@Email`):

```json
{ "email": "customer.a@test.local" }
```

- **Preconditions:** Account exists. Mail may be local-only.
- **Steps:** Send the body. Check the response. Read the reset token from mail or DB.
- **Expected status:** 202 always (even for unknown emails).
- **Expected response:** accepted message; never reveals whether the email exists.
- **Database verification:** `password_reset_tokens` row created for a known email.
- **Business outcome:** Reset flow can continue with AUTH-API-008.

Negative: malformed email → 422. Unknown email → still 202, no token row.

## AUTH-API-008 — Reset password

- **Method / endpoint:** `POST /api/v1/auth/password/reset`
- **Role / permission:** Public, needs a valid reset token.
- **Headers:** `Content-Type: application/json`
- **Request body** (`ResetPasswordRequest`: token `@NotBlank`, newPassword `@Size(10..72)`):

```json
{ "token": "<reset-token>", "newPassword": "<new-strong-local-password>" }
```

- **Preconditions:** AUTH-API-007 done; token copied from mail/DB.
- **Steps:** Send the body. Log in with the new password. Reuse the same token once more.
- **Expected status:** 200 first call. Login with new password → 200. Token reuse → 400/401/422 (record actual `code`).
- **Database verification:** `password_reset_tokens` row consumed; login works with the new password only.
- **Business outcome:** Password changed; reset token is single-use.

Cleanup: reset the password back or delete the local test account.

## AUTH-API-009 — Change password

- **Method / endpoint:** `POST /api/v1/auth/password/change`
- **Role / permission:** Authenticated.
- **Headers:** `Authorization: Bearer <accessToken>`, `Content-Type: application/json`
- **Request body** (`ChangePasswordRequest`: currentPassword `@NotBlank`, newPassword `@Size(10..72)`):

```json
{ "currentPassword": "<current>", "newPassword": "<new-strong-local-password>" }
```

- **Preconditions:** Logged in.
- **Steps:** Authorize, send the body, log in with the new password.
- **Expected status:** 200.
- **Expected response:** success envelope.
- **Database verification:** login with the old password now fails (401), new password works.
- **Business outcome:** Password rotated for the logged-in user only.

Negative: wrong current password → 401/400 (record actual). Short new password → 422. No token → 401.

## AUTH-API-010 — Verify email

- **Method / endpoint:** `POST /api/v1/auth/verify/email`
- **Role / permission:** Public, needs a valid verification token.
- **Headers:** `Content-Type: application/json`
- **Request body** (`VerifyEmailRequest`: token `@NotBlank`):

```json
{ "token": "<verification-token>" }
```

- **Preconditions:** Fresh registration; token from the verification mail. `verification_tokens` stores only the SHA-256 hash of the token, so the raw value cannot be read from the table or the logs. Without a configured mail sender this case cannot be completed locally.
- **Steps:** Send the body, then `GET /api/v1/auth/me`.
- **Expected status:** 200.
- **Expected response:** `emailVerified` becomes `true` on `/me`.
- **Database verification:** `users.email_verified` true; `verification_tokens` row consumed.
- **Business outcome:** Account marked verified.

Duplicate: sending the same token again → error (400/409/422; record actual).

## AUTH-API-011 — Resend verification

- **Method / endpoint:** `POST /api/v1/auth/verify/email/resend`
- **Role / permission:** Authenticated.
- **Headers:** `Authorization: Bearer <accessToken>`
- **Preconditions:** Logged in as an unverified user.
- **Steps:** Authorize, execute.
- **Expected status:** 204 No Content (actual).
- **Expected response:** empty body; a new `verification_tokens` row appears (check DB).
- **Business outcome:** New verification link issued.

Negative: no token → 401. Already verified user → success or 409 (record actual behavior).

## AUTH-API-012 — List roles (admin)

- **Method / endpoint:** `GET /api/v1/admin/roles`
- **Role / permission:** `SUPER_ADMIN` (`hasAuthority('SUPER_ADMIN') or hasRole('SUPER_ADMIN')`).
- **Headers:** `Authorization: Bearer <super-admin-token>`
- **Preconditions:** SUPER_ADMIN account exists.
- **Expected status:** 200 as SUPER_ADMIN. Response: list of `RoleResponse` (`id`, `code`, `name`, `description`) including `SUPER_ADMIN`, `ADMIN`, `SUPPORT`, `CUSTOMER`, `SELLER`.
- **Database verification:** rows match the `roles` table.
- **Business outcome:** Role catalog confirmed before role tests.

Authorization: CUSTOMER token → 403. No token → 401. Through the gateway this path also needs the gateway admin rule.

## AUTH-API-013 — Create role (admin)

- **Method / endpoint:** `POST /api/v1/admin/roles`
- **Role / permission:** `SUPER_ADMIN`.
- **Headers:** `Authorization: Bearer <super-admin-token>`, `Content-Type: application/json`
- **Request body** (`CreateRoleRequest`: code `@Pattern ^[A-Z][A-Z0-9_]{2,39}$`, name `@Size(1..80)`, description `@Size(max=255)`):

```json
{ "code": "QA_TESTER", "name": "QA Tester", "description": "Local test role" }
```

- **Preconditions:** SUPER_ADMIN logged in; code not used before.
- **Expected status:** 201 (record actual).
- **Expected response:** `RoleResponse` with the new code.
- **Database verification:** new `roles` row.
- **Business outcome:** New role exists for assignment tests. Clean up by deleting the local role row after tests (no delete API exists).

Negative: lowercase code → 422. Duplicate code → 409 (record actual). CUSTOMER token → 403.

## AUTH-API-014 — Assign roles to a user (admin)

- **Method / endpoint:** `PUT /api/v1/admin/users/{userId}/roles`
- **Role / permission:** `SUPER_ADMIN`. Replaces the user's roles.
- **Headers:** `Authorization: Bearer <super-admin-token>`, `Content-Type: application/json`
- **Path variables:** `userId` (UUID of the target user).
- **Request body** (`AssignRolesRequest`: roles `@NotEmpty List<String>`, reason optional):

```json
{ "roles": ["CUSTOMER", "ADMIN"], "reason": "local test setup" }
```

- **Preconditions:** Target user exists (Customer B). SUPER_ADMIN logged in.
- **Steps:** Send the body. Log in as the target user. Call `GET /api/v1/auth/me`.
- **Expected status:** 200.
- **Expected response:** `/me` now shows the new `roles[]` and `permissions[]`.
- **Database verification:** `user_roles` rows replaced (old roles gone).
- **Business outcome:** Test account gains admin access for admin endpoint tests.

Authorization: CUSTOMER token → 403. Unknown role code → 400/422 (record actual). Restore Customer B roles after tests.

## AUTH-API-015 — JWKS document

- **Method / endpoint:** `GET /.well-known/jwks.json`
- **Role / permission:** Public.
- **Headers:** none.
- **Preconditions:** Auth service running.
- **Expected status:** 200.
- **Expected response:** JSON Web Key Set with the current signing public key (`keys[]` with `kty`, `n`, `e`, `kid`).
- **Business outcome:** Other services and the gateway can validate JWTs. If this fails, every protected API fails.

## Internal endpoints (not customer APIs)

These exist for service-to-service calls only. Test them only to prove closure:

- `GET /internal/v1/auth/users/{userId}` — identity lookup.
- `POST /internal/v1/auth/users/{userId}/roles/grant` — role grant used by seller approval.

Negative test: call either with a customer JWT and no `X-Internal-Service-Token` header → expect 401.
Through the gateway expect 404 or 403 (gateway denies `/internal/**`). Never use them from a frontend.

## Known limitations

- Access tokens are stateless: logout does not kill an access token before its 900s expiry.
- Auth signing keys are generated per process (`JwtKeyHolder`). After an auth restart, old access tokens fail (401) and clients must log in again.
- ProductVariantController health stub and ProductImageController health stub in catalog are placeholders; auth has no such stubs.
- There is no phone/OAuth login, no MFA, and no user delete API in the auth service (**NOT IMPLEMENTED**).
