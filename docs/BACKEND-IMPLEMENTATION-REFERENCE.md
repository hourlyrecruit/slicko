# Slicko Backend Implementation Reference

This document is the single source of truth for frontend implementation.
It describes the backend services that are actually implemented.
It is written for an AI coding agent that will generate the frontend code.
Every endpoint, field, enum value and business rule below comes from the backend source code.
Do not assume anything that is not written here.

## 1. Common Conventions

### 1.1 Services and Ports

| Service | Port | Database / Store |
|---|---|---|
| slicko-eureka | 8761 | none |
| slicko-gateway | 8080 | Redis (rate limit) |
| slicko-auth | 8081 | auth_db (PostgreSQL) |
| slicko-user | 8082 | user_db (PostgreSQL) |
| slicko-seller | 8083 | seller_db (PostgreSQL) |
| slicko-kafka-ui | 8090 | Kafka UI |
| PostgreSQL | 5433 (host) | auth_db, user_db, seller_db |
| Redis | 6379 | rate limit counters |
| Kafka | 9092 | event bus |

Implemented services: auth, user, seller, gateway, common, eureka.
Skeleton services (no business endpoints): cart, catalog, commission, inventory, notification, order, payment, shipping.

### 1.2 Success Response Envelope

Every successful response uses this envelope:

    {"data": <payload>, "meta": {"correlationId": "...", "page": 0, "size": 20, "totalElements": 100, "totalPages": 5}}

- page, size, totalElements, totalPages appear only on paginated endpoints.
- correlationId is always present.

### 1.3 Error Response Format

    {"timestamp": "2026-...", "status": 400, "code": "VALIDATION_FAILED", "message": "...", "path": "/api/...", "correlationId": "...", "errors": [{"field": "email", "message": "..."}]}

Error codes: VALIDATION_FAILED (422), UNAUTHENTICATED (401), FORBIDDEN (403), NOT_FOUND (404), CONFLICT (409), VERSION_CONFLICT (409), INSUFFICIENT_STOCK (409), INVALID_STATE_TRANSITION (409), COUPON_INVALID (422), PAYMENT_SIGNATURE_INVALID (400), RATE_LIMITED (429), UPSTREAM_UNAVAILABLE (503), INTERNAL_ERROR (500).

Gateway-originated errors use the same shape with code UPSTREAM_UNAVAILABLE or UPSTREAM_TIMEOUT.

### 1.4 Authentication

- JWT RS256. Issuer slicko-auth. Audience slicko.
- Access token TTL: 900 seconds (15 minutes). Claim token_type=access.
- JWT claims: sub (user id UUID), roles (list of strings), perms (list of strings), iss, aud, iat, exp, jti.
- Refresh token: opaque string, 30 days, rotated on every refresh. Reuse of a revoked token revokes the whole token family.
- JWKS endpoint: GET /.well-known/jwks.json on auth service (port 8081). Not routed through the gateway.
- All services re-validate the JWT. Gateway is not trusted alone.

### 1.5 Roles and Permissions

Roles (auth): SUPER_ADMIN, ADMIN, SUPPORT, CUSTOMER, SELLER.
Permissions (auth, seeded): user:create-admin, role:manage, product:read, product:write, inventory:adjust, order:read-all, order:update-status, payment:read, refund:approve, coupon:write, review:moderate, report:read, audit:read, config:manage, ticket:handle.
- SUPER_ADMIN gets all permissions.
- ADMIN gets all except user:create-admin, role:manage, config:manage.
- SUPPORT gets product:read, order:read-all, order:update-status, payment:read, review:moderate, ticket:handle.
- CUSTOMER gets product:read.
- SELLER role is granted or revoked by auth based on seller lifecycle events. It carries no permissions in the seeded matrix.

### 1.6 Gateway

Base URL for frontend: http://localhost:8080 (gateway). All frontend calls should go through the gateway except JWKS.
- CORS allowed origins: http://localhost:4200, 4201, 4202 (configurable via PORTAL_ORIGINS).
- Allowed headers: Authorization, Content-Type, X-Correlation-Id, Idempotency-Key, Accept.
- Exposed headers: X-Correlation-Id, Retry-After.
- Rate limit: 1 request per second per IP, burst 100 (default filter); auth burst 10; checkout burst 10.
- Admin surface /api/v1/admin/** requires role SUPER_ADMIN, ADMIN or SUPPORT.
- Seller mutations /api/v1/seller/** require role SELLER.
- Internal endpoints /internal/** are denied (404/403).
- Fallback on upstream failure: 503 UPSTREAM_UNAVAILABLE.

MARKER_END_PART1

## 2. Auth Service (slicko-auth, port 8081)

### 2.1 Service Overview

Purpose: identity, authentication, authorization, JWT issuance, roles and permissions.
Responsibilities:
- Register and login users.
- Issue and rotate JWT access tokens and refresh tokens.
- Password reset and email verification.
- Role and permission management (admin).
- Publish identity events to Kafka.
- Expose JWKS for other services to validate tokens.
- React to seller lifecycle events to grant or revoke the SELLER role.

Supported functionalities:
- Register (email + password + first/last name).
- Login with lockout after 5 failures for 15 minutes.
- Refresh token rotation with reuse detection.
- Logout (single token) and logout-all.
- Current user info (/me).
- Forgot password (token printed to stdout in dev; no email sender implemented).
- Reset password (revokes all sessions).
- Change password (authenticated).
- Verify email (token).
- Resend verification email (authenticated).
- Admin role management.
- Internal identity lookup and role grant.

### 2.2 API Endpoints

Base path for public/auth endpoints: /api/v1/auth (through gateway) or http://localhost:8081/api/v1/auth (direct).

| Method | Path | Auth | Description |
|---|---|---|---|
| POST | /api/v1/auth/register | public | Register. Returns 201 with tokens. |
| POST | /api/v1/auth/login | public | Login. Returns 200 with tokens. |
| POST | /api/v1/auth/refresh | public | Rotate refresh token. Returns 200 with new tokens. |
| POST | /api/v1/auth/logout | authenticated | Revoke one refresh token. Body optional. 204. |
| POST | /api/v1/auth/logout-all | authenticated | Revoke all refresh tokens of the user. 204. |
| GET | /api/v1/auth/me | authenticated | Current user info. |
| POST | /api/v1/auth/password/forgot | public | Request password reset. Always 202 (no user enumeration). |
| POST | /api/v1/auth/password/reset | public | Reset password with token. 204. |
| POST | /api/v1/auth/password/change | authenticated | Change password. 204. |
| POST | /api/v1/auth/verify/email | public | Verify email with token. |
| POST | /api/v1/auth/verify/email/resend | authenticated | Resend verification email. 204. |

Admin endpoints (base /api/v1/admin, requires SUPER_ADMIN):

| Method | Path | Auth | Description |
|---|---|---|---|
| GET | /api/v1/admin/roles | SUPER_ADMIN | List roles. |
| POST | /api/v1/admin/roles | SUPER_ADMIN | Create role. 201. |
| PUT | /api/v1/admin/users/{userId}/roles | SUPER_ADMIN | Assign roles. |

Other (no /api prefix):

| Method | Path | Auth | Description |
|---|---|---|---|
| GET | /.well-known/jwks.json | public | JWKS (RSA public key). |

Internal (base /internal/v1/auth, requires X-Caller-Service allowlist: gateway, seller-service, order-service, catalog-service):

| Method | Path | Description |
|---|---|---|
| GET | /internal/v1/auth/users/{userId} | Identity lookup. |
| POST | /internal/v1/auth/users/{userId}/roles/grant | Grant a role. Body GrantRoleRequest. |

Note: AuthRoleClient (seller) calls POST /internal/v1/auth/users/{id}/roles/revoke, but no such endpoint exists. Revocation relies on Kafka events instead. This path is non-functional.

### 2.3 DTO Specifications

RegisterRequest (required unless noted):
- email: string, not blank, email, max 320
- password: string, not blank, size 10..72
- firstName: string, not blank, size 1..60
- lastName: string, not blank, size 1..60

LoginRequest:
- email: string, not blank
- password: string, not blank

RefreshRequest:
- refreshToken: string, not blank, size 32..512

LogoutRequest (all optional):
- refreshToken: string, size not specified beyond type

ForgotPasswordRequest:
- email: string, not blank, email

ResetPasswordRequest:
- token: string, not blank
- newPassword: string, not blank, size 10..72

ChangePasswordRequest:
- currentPassword: string, not blank
- newPassword: string, not blank, size 10..72

VerifyEmailRequest:
- token: string, not blank

CreateRoleRequest:
- code: string, not blank, pattern ^[A-Z][A-Z0-9_]{2,39}$
- name: string, not blank, size 1..80
- description: string, size max 255 (optional; not persisted)

GrantRoleRequest:
- roleCode: string, not blank
- reason: string (optional)

AssignRolesRequest:
- roles: list of strings, not empty
- reason: string (optional)

TokenResponse:
- userId: UUID
- email: string
- status: string (UserStatus)
- emailVerified: boolean
- roles: list of strings
- accessToken: string
- refreshToken: string
- expiresIn: long (900)

MeResponse:
- userId: UUID
- email: string
- status: string
- emailVerified: boolean
- roles: list of strings
- permissions: list of strings
- sellerStatus: string (always null in current implementation)

IdentityResponse:
- userId: UUID
- email: string
- status: string
- roles: list of strings
- permissions: list of strings
- emailVerified: boolean

RoleResponse:
- id: integer
- code: string (equals name in current implementation)
- name: string
- description: string (always null in current implementation)

Enums:
- UserStatus: PENDING, ACTIVE, LOCKED, DEACTIVATED
- RoleCode: SUPER_ADMIN, ADMIN, SUPPORT, CUSTOMER, SELLER
- VerificationPurpose: EMAIL, MOBILE

### 2.4 Authentication and Authorization Rules

- Public (no token): register, login, refresh, password/forgot, password/reset, verify/email, /.well-known/jwks.json, actuator health/info/prometheus, swagger.
- Authenticated: logout, logout-all, me, password/change, verify/email/resend.
- SUPER_ADMIN only: /api/v1/admin/roles*, /api/v1/admin/users/{userId}/roles.
- Internal: X-Caller-Service allowlist enforced.

Password policy (PasswordPolicy.isValid): minimum 10, maximum 72 characters. Other rules are in PasswordPolicy (not shown here; treat as backend-defined). Frontend should enforce min 10 max 72 at minimum.

Lockout: 5 failed logins locks account for 15 minutes. Status becomes LOCKED. Login throws UNAUTHENTICATED "Account locked" while locked.

### 2.5 Business Logic

Registration:
1. Normalize email (lowercase).
2. If email exists -> CONFLICT "Email already registered".
3. Validate password policy -> VALIDATION_FAILED "Weak password" if invalid.
4. Create user with status PENDING.
5. Assign CUSTOMER role.
6. Issue access token (roles=[CUSTOMER], perms=[product:read]) and refresh token.
7. Publish USER_REGISTERED event (consumed by user service to create profile, and by seller service to record event).
8. Return 201 TokenResponse.

Login:
1. Normalize email. Load user (null if not found).
2. Always verify password (timing protection). If user missing or password wrong -> record failed login, throw UNAUTHENTICATED "Invalid credentials".
3. If status LOCKED and lockedUntil in future -> throw UNAUTHENTICATED "Account locked". If lock expired -> set ACTIVE, reset failures.
4. If status DEACTIVATED -> throw FORBIDDEN "Account disabled".
5. On success: reset failures, set lastLoginAt, allow login even if PENDING.
6. Resolve roles from user_roles. If seller eligibility returns APPROVED, add SELLER role; otherwise remove SELLER.
7. Resolve permissions from role_permissions.
8. Issue tokens. Return TokenResponse.

Note: seller eligibility is fetched via HTTP from seller service without X-Caller-Service header. This call currently fails (403) in practice; SELLER role is granted or revoked via Kafka events instead. Login may not reflect the latest seller status until the next token refresh after an event.

Refresh:
1. Rotate refresh token (reuse detection revokes family).
2. Load user. Build identity (roles + permissions).
3. Issue new access token (TTL 900).
4. Return TokenResponse.

Forgot password:
1. Normalize email. If user not found, return (no enumeration).
2. Create PasswordResetToken (30 min expiry, hashed).
3. Print raw token to stdout (dev only). No email is sent.

Reset password:
1. Find token by hash. If missing, used, or expired -> VALIDATION_FAILED "Invalid reset token".
2. Validate password policy.
3. If new password equals current -> VALIDATION_FAILED "New password must differ".
4. Update password hash, increment tokenVersion, mark token used.
5. Revoke all refresh tokens.
6. Publish PASSWORD_RESET_COMPLETED.

Change password:
1. Verify current password (else UNAUTHENTICATED "Invalid credentials").
2. Validate new password policy.
3. If new password equals current -> VALIDATION_FAILED "New password must differ".
4. Update password hash, increment tokenVersion. (Note: does not revoke sessions.)

Email verification:
1. verify: find token by hash. If missing or already used -> CONFLICT "Token already used". If expired -> VALIDATION_FAILED "Token expired". Set user emailVerified=true; if PENDING -> ACTIVE. Mark token verified. Publish USER_EMAIL_VERIFIED.
2. resend: if already verified, return. Create new token (24h). Print raw token to stdout (dev only).

Role management:
- listRoles: returns all roles. code and name both equal the role name. description always null.
- createRole: code must be unique (else CONFLICT "Role exists"). id auto-incremented. description not persisted. Returns description from request.
- assignRoles: ensures CUSTOMER role is always included. Clears existing roles then grants requested. Publishes USER_ROLE_CHANGED with changeType GRANTED.
- grantRole (internal): idempotent. Publishes USER_ROLE_CHANGED.
- revokeRole: removes role if present. Publishes USER_ROLE_CHANGED with changeType REVOKED.

Seller lifecycle listener (consumer of slicko.seller.seller.v1):
- On SELLER_APPROVED or SELLER_REINSTATED: grant SELLER role.
- On SELLER_SUSPENDED, SELLER_REJECTED, SELLER_DEACTIVATED: revoke SELLER role.
- Deduplicates by eventId.

### 2.6 Data Relationships

User (users) has id UUID PK, email unique, status, emailVerified, tokenVersion, failedAttempts, lockedUntil.
UserRole links user to role (composite PK userId+roleId).
Role (roles) has id integer PK, name unique.
RolePermission links role to permission.
Permission (permissions) has id integer PK, code unique.
RefreshToken, PasswordResetToken, VerificationToken belong to user.
OutboxEvent, ProcessedEvent for messaging.

### 2.7 Error Handling

- Invalid body -> 422 VALIDATION_FAILED with field errors.
- Bad credentials -> 401 UNAUTHENTICATED.
- Locked account -> 401 UNAUTHENTICATED "Account locked".
- Deactivated account -> 403 FORBIDDEN "Account disabled".
- Duplicate email -> 409 CONFLICT "Email already registered".
- Duplicate role -> 409 CONFLICT "Role exists".
- Invalid/used/expired token -> 422 or 409 as noted.
- Missing user -> 404 NOT_FOUND.

### 2.8 Frontend Integration Requirements

- Auth pages: Register form (email, password, firstName, lastName), Login form (email, password), Forgot password form (email), Reset password form (token, newPassword), Change password form (currentPassword, newPassword), Email verification page (token input or link), Resend verification button.
- Token storage: store accessToken and refreshToken; attach Authorization: Bearer <accessToken> to all authenticated calls; refresh on 401 using /refresh; logout calls /logout.
- Lockout UX: show "Account locked" message.
- Admin UI: role list table, create role form, assign roles to user form.
- /me page: show email, status, emailVerified, roles, permissions. Note sellerStatus is null; do not rely on it. Use seller service for seller status.
- Auth error handling: map error codes to messages.

### 2.9 Inter-Service Communication

Auth publishes to slicko.auth.user.v1: USER_REGISTERED, USER_EMAIL_VERIFIED, PASSWORD_RESET_COMPLETED, ACCOUNT_LOCKED, USER_ROLE_CHANGED.
Auth consumes from slicko.seller.seller.v1: SELLER_APPROVED, SELLER_REINSTATED, SELLER_SUSPENDED, SELLER_REJECTED, SELLER_DEACTIVATED (to grant/revoke SELLER role).
Auth calls seller service HTTP: GET /internal/v1/sellers/by-user/{userId}/eligibility (without caller header; currently fails).
Seller calls auth HTTP: POST /internal/v1/auth/users/{userId}/roles/grant (with X-Caller-Service: seller-service). Revoke path is not implemented.

### 2.10 Implementation Status

Fully implemented: register, login, refresh, logout, logout-all, me, forgot/reset/change password, verify email, resend, admin roles, internal identity, JWKS, seller lifecycle listener.
Implemented: forgot password and resend verification send email via Spring Mail (SMTP). When MAIL_HOST is blank, the message is logged instead of sent (dev mode).
Not implemented: verify-otp, resend-otp (removed dead security rules), role revoke HTTP endpoint (only Kafka-driven revoke works via RoleService but no controller).
Known limitation: seller eligibility HTTP call lacks caller header; SELLER role sync relies on Kafka events.

## 3. User Service (slicko-user, port 8082)

### 3.1 Service Overview

Purpose: customer profiles and addresses.
Responsibilities:
- Create profile from auth USER_REGISTERED event.
- Mark email verified from auth USER_EMAIL_VERIFIED event.
- Provide own profile read/update (PUT/PATCH).
- Manage up to 10 addresses per customer, with default promotion.
- Admin customer search and detail.
- Internal profile/address lookup for other services.

Supported functionalities:
- Get own profile.
- Update own profile (full or partial).
- List/create/get/update/delete addresses.
- Set default address.
- Admin list/search customers.
- Admin customer detail with addresses.

### 3.2 API Endpoints

Base /api/v1/users (authenticated, no public endpoints):

| Method | Path | Description |
|---|---|---|
| GET | /api/v1/users/me | Own profile. |
| PUT | /api/v1/users/me | Replace profile fields (all optional; only provided fields applied). |
| PATCH | /api/v1/users/me | Partial update (same behavior as PUT). |

Base /api/v1/users/me/addresses:

| Method | Path | Description |
|---|---|---|
| GET | /api/v1/users/me/addresses | List addresses (paginated; default Spring Pageable). |
| POST | /api/v1/users/me/addresses | Create address. 201. |
| GET | /api/v1/users/me/addresses/{addressId} | Get one. |
| PUT | /api/v1/users/me/addresses/{addressId} | Update. |
| DELETE | /api/v1/users/me/addresses/{addressId} | Soft delete. 204. |
| PUT | /api/v1/users/me/addresses/{addressId}/default | Set default. |

Admin (base /api/v1/admin):

| Method | Path | Auth | Description |
|---|---|---|---|
| GET | /api/v1/admin/customers | customer.read | List/search customers (paginated). |
| GET | /api/v1/admin/customers/{customerId} | customer.read | Customer detail with addresses. |

Internal (base /internal/v1/users, no caller allowlist filter):

| Method | Path | Description |
|---|---|---|
| GET | /internal/v1/users/{authUserId} | Profile by auth user id. |
| GET | /internal/v1/users/{authUserId}/addresses/{addressId} | Address by auth user id and address public id. Requires Authentication matching authUserId; otherwise 404. |

### 3.3 DTO Specifications

UpdateProfileRequest (all optional, partial update):
- firstName: string, size 1..60
- lastName: string, size 1..60
- displayName: string, size 1..80
- phone: string, size 8..20
- avatarKey: string, max 512
- marketingOptIn: boolean

CreateAddressRequest:
- label: string, max 40 (optional)
- recipientName: string, not blank, size 1..80
- phone: string, not blank, size 1..20
- line1: string, not blank, size 5..200
- line2: string, max 200 (optional)
- landmark: string, max 120 (optional)
- city: string, not blank, size 1..80
- state: string, not blank, size 1..80
- postalCode: string, not blank, pattern ^[0-9]{4,10}$
- addressType: AddressType (HOME or OFFICE), optional, default HOME
- makeDefault: boolean (optional)

UpdateAddressRequest (all fields optional, same validation when present):
- label, recipientName, phone, line1, line2, landmark, city, state, postalCode, addressType, makeDefault.

ProfileResponse:
- customerId: UUID (public id)
- firstName: string (nullable)
- lastName: string (nullable)
- displayName: string (nullable)
- email: string
- emailVerified: boolean
- phone: string (nullable)
- avatarKey: string (nullable)
- marketingOptIn: boolean
- status: string (ProfileStatus: ACTIVE)
- createdAt: OffsetDateTime
- updatedAt: OffsetDateTime

AddressResponse:
- addressId: UUID (public id)
- label: string (nullable)
- recipientName: string
- phone: string
- line1, line2 (nullable), landmark (nullable)
- city, state, postalCode
- countryCode: string (default IN)
- addressType: AddressType
- isDefault: boolean
- createdAt: OffsetDateTime

CustomerSummaryResponse:
- customerId: UUID
- firstName, lastName: string (nullable)
- email: string
- phoneMasked: string (masked, last 4 digits, or null)
- status: string

CustomerDetailResponse:
- profile: ProfileResponse
- addresses: list of AddressResponse

InternalProfileResponse:
- customerId: UUID
- authUserId: UUID
- email: string
- firstName, lastName: string (nullable)
- phone: string (nullable)
- emailVerified: boolean
- status: string

InternalAddressResponse:
- addressId: UUID
- recipientName, phone, line1, line2 (nullable), landmark (nullable), city, state, postalCode, countryCode.

Enums:
- AddressType: HOME, OFFICE
- ProfileStatus: ACTIVE

### 3.4 Authentication and Authorization Rules

- All endpoints require authentication (JWT).
- Admin endpoints require authority customer.read.
- Internal endpoints: no caller allowlist filter; but address endpoint checks that the authenticated user equals authUserId (else 404).
- Ownership: service resolves customerId from authUserId via profile; users can only access their own addresses.

### 3.5 Business Logic

Profile:
- getOwn: load by authUserId; 404 PROFILE_NOT_FOUND if missing.
- updateOwn: applies only non-null fields (PUT and PATCH behave the same). Optimistic locking; on conflict -> 409 CONCURRENT_MODIFICATION.
- createFromRegistration (Kafka consumer): idempotent (returns existing if present). Sets email lowercased, status ACTIVE, publishes CUSTOMER_PROFILE_CREATED.
- markEmailVerified: sets emailVerified=true.

Addresses:
- Max 10 addresses per customer. Creating an 11th -> BusinessRuleException ADDRESS_LIMIT_REACHED.
- First address becomes default automatically. makeDefault=true clears other defaults.
- Update: partial (only non-null fields). makeDefault promotes.
- Delete: soft delete (deletedAt). If default deleted, promote most recently created remaining address.
- setDefault: clears previous default then sets.
- list: paginated, excludes soft-deleted.

Customer admin search:
- Optional query string filters by name (repository search).
- Pagination via Spring Pageable (page, size, sort).

### 3.6 Data Relationships

CustomerProfile (customer_profiles): id (Long PK), publicId (UUID), authUserId (UUID unique), firstName, lastName, displayName, email, emailVerified, phone, avatarKey, marketingOptIn, status, version, createdAt, updatedAt.
CustomerAddress (customer_addresses): id (Long PK), publicId (UUID), customerId (Long FK), label, recipientName, phone, line1, line2, landmark, city, state, postalCode, countryCode, addressType, isDefault, deletedAt, createdAt, updatedAt.

### 3.7 Error Handling

- Profile not found -> 404 NOT_FOUND "PROFILE_NOT_FOUND".
- Address not found -> 404 NOT_FOUND "ADDRESS_NOT_FOUND".
- Address limit reached -> 422/409 BusinessRuleException "ADDRESS_LIMIT_REACHED".
- Concurrent modification -> 409 CONFLICT "CONCURRENT_MODIFICATION".
- Invalid body -> 422 VALIDATION_FAILED.

### 3.8 Frontend Integration Requirements

- Profile page: view/edit profile (firstName, lastName, displayName, phone, avatarKey, marketingOptIn). Use PUT or PATCH /me.
- Address book: list (paginated), add form, edit form, delete, set default. Show default badge.
- Admin customers: search box, paginated table (firstName, lastName, email, masked phone, status), detail view with addresses.
- Address form validation: postal code 4-10 digits, required fields.

### 3.9 Inter-Service Communication

- Consumes slicko.auth.user.v1: USER_REGISTERED (creates profile), USER_EMAIL_VERIFIED (marks verified).
- Publishes slicko.user.profile.v1: CUSTOMER_PROFILE_CREATED.
- Internal endpoints used by other services (e.g. order/shipping) for profile/address lookup.

### 3.10 Implementation Status

Fully implemented: profile CRUD, addresses CRUD + default, admin search/detail, internal lookups, Kafka consumer/producer.
Not implemented: none known. (mobile verification not in this service; auth has mobile fields but no flow.)

## 4. Seller Service (slicko-seller, port 8083)

### 4.1 Service Overview

Purpose: seller onboarding, profile, documents, admin review, eligibility.
Responsibilities:
- Accept seller applications (with documents).
- Store seller profile and status.
- Document metadata management and review.
- Admin decisions: approve, reject, suspend, reinstate, deactivate.
- Eligibility checks for other services.
- Publish seller lifecycle events.
- React to user registration events (records only).

Supported functionalities:
- Apply to become a seller.
- Withdraw application.
- View/update own seller profile.
- Manage own documents (add/list/remove).
- Admin list/search sellers, detail, history, documents, signed URL.
- Admin approve/reject/suspend/reinstate/deactivate.
- Admin review documents.
- Internal eligibility lookup (single and bulk).

### 4.2 API Endpoints

Seller-facing (authenticated, no public endpoints):

Base /api/v1/sellers:
| Method | Path | Description |
|---|---|---|
| POST | /api/v1/sellers/apply | Submit application. 201. |
| POST | /api/v1/sellers/me/application/withdraw | Withdraw pending application. |

Base /api/v1/sellers/me:
| Method | Path | Description |
|---|---|---|
| GET | /api/v1/sellers/me | Own seller profile + latest application + documents. |
| PUT | /api/v1/sellers/me | Update own profile. |

Base /api/v1/sellers/me/documents:
| Method | Path | Description |
|---|---|---|
| POST | /api/v1/sellers/me/documents | Add document metadata. 201. |
| GET | /api/v1/sellers/me/documents | List own documents. |
| DELETE | /api/v1/sellers/me/documents/{documentId} | Remove a pending document. 204. |

Admin (base /api/v1/admin/sellers, requires seller.review or seller.approve; decisions require seller.approve):

| Method | Path | Description |
|---|---|---|
| GET | /api/v1/admin/sellers | List/search sellers (paginated). Query: status, query, page, size, sort. |
| GET | /api/v1/admin/sellers/{sellerId} | Detail. |
| GET | /api/v1/admin/sellers/{sellerId}/history | Status history. |
| GET | /api/v1/admin/sellers/{sellerId}/documents | Documents. |
| GET | /api/v1/admin/sellers/{sellerId}/documents/{documentId}/url | Signed read URL. |
| POST | /api/v1/admin/sellers/{sellerId}/approve | Approve. Body optional DecisionRequest. |
| POST | /api/v1/admin/sellers/{sellerId}/reject | Reject. Body RejectRequest. |
| POST | /api/v1/admin/sellers/{sellerId}/suspend | Suspend. Body SuspendRequest. |
| POST | /api/v1/admin/sellers/{sellerId}/reinstate | Reinstate. Body optional DecisionRequest. |
| POST | /api/v1/admin/sellers/{sellerId}/deactivate | Deactivate. Body DeactivateRequest. |
| PUT | /api/v1/admin/sellers/{sellerId}/documents/{documentId}/review | Review document. Body DocumentReviewRequest. |

Internal (base /internal/v1/sellers, requires X-Caller-Service allowlist):

| Method | Path | Description |
|---|---|---|
| GET | /internal/v1/sellers/{sellerId}/eligibility | By seller public id. |
| GET | /internal/v1/sellers/by-user/{authUserId}/eligibility | By auth user id. |
| POST | /internal/v1/sellers/eligibility/bulk | Bulk eligibility. Body BulkEligibilityRequest. |

### 4.3 DTO Specifications

SubmitApplicationRequest:
- businessName: string, not blank, size 2..120
- legalName: string, max 160 (optional)
- businessType: BusinessType, not null
- contactEmail: string, not blank, email, max 320
- contactPhone: string, not blank, pattern ^\+?[0-9]{8,15}$
- supportEmail: string, email, max 320 (optional)
- gstin: string (optional; validated if present)
- pan: string (optional; validated if present)
- address: AddressRequest (optional, validated if present)
- annualTurnoverPaise: long, positive or zero (optional)
- categoryFocus: string, max 200 (optional)
- documents: list of DocumentRequest (optional). At least one document of type GST_CERTIFICATE or PAN_CARD is required.

AddressRequest:
- line1: string, max 200 (optional)
- line2: string, max 200 (optional)
- city: string, max 80 (optional)
- state: string, max 80 (optional)
- postalCode: string, pattern ^[1-9][0-9]{5}$ (6-digit Indian PIN) (optional)
- countryCode: string, pattern ^[A-Z]{2}$ (optional)

DocumentRequest:
- documentType: DocumentType, not null
- storageKey: string, not blank, max 512
- fileName: string, not blank, max 200
- contentType: string, not blank, max 100 (must be application/pdf, image/jpeg or image/png)
- sizeBytes: long, not null, positive, max 10485760 (10 MB)

UpdateSellerRequest:
- businessName: string, not blank, size 2..120
- legalName: string, max 160 (optional)
- contactEmail: string, not blank, email, max 320
- contactPhone: string, not blank, pattern ^\+?[0-9]{8,15}$
- supportEmail: string, email, max 320 (optional)
- gstin: string (optional)
- pan: string (optional)
- address: AddressRequest (optional)
- fulfilmentType: FulfilmentType (optional)

DecisionRequest:
- note: string, max 500 (optional)

RejectRequest:
- reasonCode: RejectionReasonCode, not null
- reason: string, max 500 (optional; required min 5 chars if reasonCode is OTHER)

SuspendRequest:
- reasonCode: string, max 40 (optional)
- reason: string, not blank, max 500
- blockFulfilment: boolean (optional)

DeactivateRequest:
- reason: string, not blank, max 500

DocumentReviewRequest:
- status: DocumentStatus, not null (must be VERIFIED or REJECTED; PENDING rejected)
- rejectionReason: string, max 300 (required if status is REJECTED)

BulkEligibilityRequest:
- sellerIds: list of UUID, not empty, max 200

SubmitApplicationResponse:
- sellerId: UUID
- applicationId: UUID
- status: ApplicationStatus
- submittedAt: Instant
- documents: list of DocumentResponse

ApplicationResponse:
- applicationId: UUID
- sellerId: UUID
- businessType: BusinessType
- annualTurnoverPaise: long (nullable)
- categoryFocus: string (nullable)
- status: ApplicationStatus
- submittedAt: Instant
- reviewedAt: Instant (nullable)
- reviewedBy: UUID (nullable)
- rejectionReasonCode: RejectionReasonCode (nullable)
- rejectionReason: string (nullable)

SellerResponse:
- sellerId: UUID
- authUserId: UUID
- businessName: string
- legalName: string (nullable)
- businessType: BusinessType
- contactEmail: string
- contactPhone: string
- supportEmail: string (nullable)
- gstin: string (nullable)
- pan: string (nullable)
- address: AddressResponse (nullable)
- status: SellerStatus
- fulfilmentType: FulfilmentType
- approvedAt: Instant (nullable)
- approvedBy: UUID (nullable)
- suspendedAt: Instant (nullable)
- suspensionReasonCode: string (nullable)
- deactivatedAt: Instant (nullable)
- createdAt: Instant
- updatedAt: Instant
- latestApplication: ApplicationResponse (nullable)
- documents: list of DocumentResponse

AddressResponse (seller):
- line1, line2, city, state, postalCode, countryCode (all strings, nullable except countryCode)

DocumentResponse:
- documentId: UUID
- documentType: DocumentType
- fileName: string
- contentType: string
- sizeBytes: long
- status: DocumentStatus
- uploadedAt: Instant
- reviewedAt: Instant (nullable)
- rejectionReason: string (nullable)
Note: storageKey is never returned.

SellerStatusChangeResponse:
- sellerId: UUID
- status: SellerStatus
- approvedAt: Instant (nullable)
- approvedBy: UUID (nullable)
- changedAt: Instant

SignedUrlResponse:
- documentId: UUID
- url: URI
- expiresAt: Instant

StatusHistoryResponse:
- fromStatus: SellerStatus (nullable)
- toStatus: SellerStatus
- reasonCode: string (nullable)
- reason: string (nullable)
- actorAuthUserId: UUID (nullable)
- actorRole: string (nullable)
- correlationId: string (nullable)
- occurredAt: Instant

EligibilityResponse:
- sellerId: UUID (nullable; null when not found)
- status: string ("NONE" when not found)
- eligible: boolean
- fulfilmentType: FulfilmentType (nullable)
- reasons: list of strings

Enums:
- SellerStatus: PENDING_APPROVAL, APPROVED, SUSPENDED, REJECTED, DEACTIVATED
- ApplicationStatus: PENDING_APPROVAL, APPROVED, REJECTED, WITHDRAWN
- BusinessType: INDIVIDUAL, PROPRIETORSHIP, PARTNERSHIP, PRIVATE_LIMITED, LLP, OTHER
- DocumentType: GST_CERTIFICATE, PAN_CARD, BANK_PROOF, ADDRESS_PROOF, OTHER
- DocumentStatus: PENDING, VERIFIED, REJECTED
- FulfilmentType: SELLER_FULFILLED, PLATFORM_ARRANGED
- RejectionReasonCode: DOCUMENTS_INVALID, BUSINESS_NOT_ELIGIBLE, DUPLICATE_ACCOUNT, POLICY_VIOLATION, OTHER

### 4.4 Authentication and Authorization Rules

- All endpoints require authentication (JWT).
- Admin endpoints: base path requires seller.review or seller.approve. Decision endpoints require seller.approve.
- Gateway: /api/v1/admin/sellers/** is under /api/v1/admin/** (staff role). /api/v1/sellers/** requires SELLER role.
  Note: a customer applying has no SELLER role yet, but /api/v1/sellers/apply is still routed and the service accepts any authenticated user. The gateway rule /api/v1/seller/** (singular) requires SELLER; the route /api/v1/sellers/** (plural) is not covered by that gateway rule, so apply works for customers.
- Internal endpoints: X-Caller-Service allowlist (auth-service, catalog-service, inventory-service, order-service, shipping-service).

### 4.5 Business Logic

Apply:
1. Normalize gstin/pan to uppercase (trim, null if empty).
2. Validate GSTIN/PAN format if present.
3. Validate documents: max 10, content type in {pdf, jpeg, png}, size 1 byte..10 MB, at least one GST_CERTIFICATE or PAN_CARD.
4. Load existing seller by authUserId if any.
   - If APPROVED or SUSPENDED -> CONFLICT "ALREADY_A_SELLER".
   - If DEACTIVATED -> CONFLICT "ALREADY_A_SELLER".
   - If a PENDING_APPROVAL application exists -> CONFLICT "APPLICATION_ALREADY_PENDING".
5. Create or reuse seller. Set status PENDING_APPROVAL. Save business details.
6. Create SellerApplication (PENDING_APPROVAL).
7. Create SellerDocument rows (PENDING) linked to seller and application.
8. Record status history (previous -> PENDING_APPROVAL, reason "Application submitted").
9. Publish SELLER_APPLICATION_SUBMITTED.
10. Return 201 SubmitApplicationResponse.

Withdraw:
1. Require seller. Find latest PENDING_APPROVAL application; else CONFLICT "APPLICATION_ALREADY_DECIDED".
2. Set application WITHDRAWN, reviewedAt=now, reviewedBy=applicant.
3. Set seller status REJECTED (so re-application is allowed). Record history. Return application.

Update own profile:
1. Require seller. Only allowed if status APPROVED or PENDING_APPROVAL; else CONFLICT "SELLER_NOT_ACTIVE".
2. Validate GSTIN/PAN if present.
3. Apply fields. If GSTIN or PAN changed and status was APPROVED: create a new PENDING_APPROVAL application, set seller status PENDING_APPROVAL, record history "IDENTITY_CHANGED", publish SELLER_APPLICATION_SUBMITTED. (Re-review.)

Admin list:
- Filter by status and businessName (case-insensitive contains).
- Size 1..100 (else BusinessRuleException). Sort allowlist: createdAt, businessName, status, approvedAt (default createdAt desc).

Approve:
1. Self-approval forbidden (actor == seller owner -> FORBIDDEN).
2. Find latest PENDING_APPROVAL application; if none and already APPROVED -> idempotent (no event). If none and not approved -> CONFLICT "APPLICATION_ALREADY_DECIDED".
3. State transition check: PENDING_APPROVAL -> APPROVED allowed.
4. Requires at least one GST_CERTIFICATE or PAN_CARD document; else BusinessRuleException "PREREQUISITES_NOT_MET".
5. Set application APPROVED, reviewedAt, reviewedBy.
6. Set seller APPROVED, approvedAt (first time), approvedBy.
7. Record history. Publish SELLER_APPROVED. Return change response.

Reject:
1. Find pending application; else CONFLICT.
2. If reasonCode OTHER and reason < 5 chars -> BusinessRuleException.
3. Set application REJECTED with reasonCode/reason.
4. Set seller REJECTED.
5. Record history. Publish SELLER_REJECTED. Return change response.

Suspend:
1. If already SUSPENDED -> idempotent (no event).
2. State transition check: APPROVED -> SUSPENDED allowed.
3. Set seller SUSPENDED, suspendedAt, suspensionReasonCode.
4. Record history. Publish SELLER_SUSPENDED (with blockFulfilment). Best-effort revoke SELLER role via auth HTTP (currently fails due to missing caller header and missing revoke endpoint). Return change response.

Reinstate:
1. State transition check: only SUSPENDED -> APPROVED.
2. Set seller APPROVED, clear suspendedAt/suspensionReasonCode.
3. Record history. Publish SELLER_REINSTATED. Return change response.

Deactivate:
1. State transition check: APPROVED or SUSPENDED -> DEACTIVATED.
2. Set seller DEACTIVATED, deactivatedAt.
3. Record history. Publish SELLER_DEACTIVATED. Best-effort revoke SELLER role via auth HTTP. Return change response.

Document add (seller):
1. Require seller. Max 10 documents per seller (else DOCUMENT_LIMIT_REACHED).
2. Validate content type and size.
3. Create SellerDocument PENDING, linked to latest pending application if any.

Document remove (seller):
1. Require seller and document owned by seller.
2. Only PENDING documents removable; reviewed -> CONFLICT "ADMIN_ACTION_REQUIRED".

Document review (admin):
1. Status must be VERIFIED or REJECTED (not PENDING).
2. If REJECTED, rejectionReason required.
3. Set status, reviewedBy, reviewedAt, rejectionReason.

Signed URL:
1. Requires documentsBaseUrl configured; else BusinessRuleException "SIGNED_URL_UNAVAILABLE".
2. Returns base + storageKey as URL, expiry now + 900s. (URL is not actually signed; storage key exposed via URL.)

Eligibility:
- bySellerId: load by public id; eligible only if status APPROVED.
- byAuthUserId: load by auth user; if not found return status "NONE", eligible false, reasons ["SELLER_NOT_FOUND"].
- bulk: list of responses; unknown sellers -> status "NONE".

Status transitions (SellerStatusPolicy):
- PENDING_APPROVAL -> APPROVED, REJECTED
- REJECTED -> PENDING_APPROVAL
- APPROVED -> SUSPENDED, DEACTIVATED
- SUSPENDED -> APPROVED, DEACTIVATED
- DEACTIVATED -> (none)

### 4.6 Data Relationships

Seller (sellers): id (Long PK), publicId (UUID), authUserId (UUID), businessName, legalName, businessType, contactEmail, contactPhone, supportEmail, gstin, pan, addressLine1..countryCode, status, fulfilmentType, approvedAt, approvedBy, suspendedAt, suspensionReasonCode, deactivatedAt, version, createdAt, updatedAt.
SellerApplication (seller_applications): id (Long PK), publicId (UUID), seller (FK), applicantAuthUserId, businessName, businessType, gstin, pan, annualTurnoverPaise, categoryFocus, status, submittedAt, reviewedAt, reviewedBy, rejectionReasonCode, rejectionReason, createdAt, updatedAt.
SellerDocument (seller_documents): id (Long PK), publicId (UUID), seller (FK), application (FK nullable), documentType, storageKey, fileName, contentType, sizeBytes, status, reviewedBy, reviewedAt, rejectionReason, uploadedAt.
SellerStatusHistory (seller_status_history): id (Long PK), seller (FK), fromStatus, toStatus, reasonCode, reason, actorAuthUserId, actorRole, correlationId, occurredAt, createdAt.

### 4.7 Error Handling

- Invalid body -> 422 VALIDATION_FAILED.
- Seller not found -> 404 NOT_FOUND.
- Application not found / already decided -> 409 CONFLICT "APPLICATION_ALREADY_DECIDED".
- Already a seller -> 409 CONFLICT "ALREADY_A_SELLER".
- Application already pending -> 409 CONFLICT "APPLICATION_ALREADY_PENDING".
- Invalid state transition -> 409 INVALID_STATE_TRANSITION.
- Missing required document -> 422 BusinessRuleException "PREREQUISITES_NOT_MET".
- Document limit -> 422 "DOCUMENT_LIMIT_REACHED".
- Unsupported document -> 422 "UNSUPPORTED_DOCUMENT".
- Required document missing -> 422 "REQUIRED_DOCUMENT_MISSING".
- Invalid GSTIN/PAN -> 422 "VALIDATION_ERROR".
- Self-approval -> 403 FORBIDDEN "SELF_APPROVAL_FORBIDDEN".
- Size out of range -> 422 "VALIDATION_ERROR".
- Invalid sort field -> 422 "INVALID_SORT_FIELD".
- Signed URL unavailable -> 422 "SIGNED_URL_UNAVAILABLE".
- Document not found -> 404 "DOCUMENT_NOT_FOUND".
- Reviewed document removal -> 409 "ADMIN_ACTION_REQUIRED".
- Internal caller not allowed -> 403 ApiError code CALLER_NOT_ALLOWED.

### 4.8 Frontend Integration Requirements

Seller onboarding:
- Apply form: businessName, legalName, businessType (select), contactEmail, contactPhone, supportEmail, gstin, pan, address (line1, line2, city, state, postalCode, countryCode), annualTurnoverPaise, categoryFocus, documents (upload metadata).
- Document upload: frontend uploads file to object storage first, then calls POST documents with metadata. Show allowed types and 10 MB limit.
- Status page: show seller status, latest application status, rejection reason.
- Withdraw button when application pending.

Seller profile:
- View/edit profile (businessName, legalName, contactEmail, contactPhone, supportEmail, gstin, pan, address, fulfilmentType). Only editable when APPROVED or PENDING_APPROVAL.

Admin sellers:
- List table with filters (status dropdown, search box), pagination, sort.
- Detail view: profile, latest application, documents, history timeline.
- Decision buttons: approve, reject (reason code + reason), suspend, reinstate, deactivate.
- Document review: verify/reject with reason.
- Signed URL button to view document.

Eligibility is internal; frontend does not call it directly.

### 4.9 Inter-Service Communication

Seller publishes to slicko.seller.seller.v1: SELLER_APPLICATION_SUBMITTED, SELLER_APPROVED, SELLER_REJECTED, SELLER_SUSPENDED, SELLER_REINSTATED, SELLER_DEACTIVATED.
Seller consumes slicko.auth.user.v1: USER_REGISTERED (records event id only; no profile created).
Seller calls auth HTTP: POST /internal/v1/auth/users/{id}/roles/revoke (with X-Caller-Service: seller-service) on suspend/deactivate. This path is non-functional because the revoke endpoint does not exist; revocation relies on Kafka events instead.
Auth calls seller HTTP: GET /internal/v1/sellers/by-user/{userId}/eligibility (no caller header; fails).
Other services (catalog, inventory, order, shipping) call internal eligibility (with caller header) per allowlist.

### 4.10 Implementation Status

Fully implemented: apply, withdraw, profile get/update, documents add/list/remove, admin list/detail/history/documents/signed-url, approve/reject/suspend/reinstate/deactivate, document review, eligibility single/bulk, Kafka producer/consumer.
Partially implemented: signed URL (not actually signed; base URL + key), auth role revocation (best-effort, currently non-functional).
Not implemented: none known beyond the above.

## 5. Gateway (slicko-gateway, port 8080)

### 5.1 Overview

Purpose: single entry point for frontend. Routing, auth, CORS, rate limiting, circuit breakers, fallback.
No business endpoints of its own. Only /fallback and error handling.

### 5.2 Public Routes (selected)

- /api/v1/products/**, /api/v1/categories/**, /api/v1/brands/** (GET) public.
- /api/v1/auth/register, login, refresh, password/**, verify/** public.
- /api/v1/webhooks/razorpay (POST) public.
- /fallback public.

### 5.3 Protected

- /api/v1/admin/** staff role.
- /api/v1/seller/** SELLER role.
- /api/v1/inventory/** SELLER or ADMIN.
- everything else authenticated.

### 5.4 Blocked

- /internal/** denied.
- /actuator/health, /v3/api-docs, /swagger-ui on gateway return 404 by design (BlockedPathGlobalFilter).

### 5.5 Frontend Notes

- All API calls through gateway base URL http://localhost:8080.
- Attach Authorization: Bearer <accessToken>.
- Handle 503 UPSTREAM_UNAVAILABLE (service down) with retry/backoff.
- Correlation id in X-Correlation-Id header (exposed).
- Rate limit 429 with Retry-After.

## 6. Inter-Service Communication Summary

Events:
- slicko.auth.user.v1 (auth): USER_REGISTERED, USER_EMAIL_VERIFIED, PASSWORD_RESET_COMPLETED, ACCOUNT_LOCKED, USER_ROLE_CHANGED.
- slicko.user.profile.v1 (user): CUSTOMER_PROFILE_CREATED.
- slicko.seller.seller.v1 (seller): SELLER_APPLICATION_SUBMITTED, SELLER_APPROVED, SELLER_REJECTED, SELLER_SUSPENDED, SELLER_REINSTATED, SELLER_DEACTIVATED.

Consumers:
- user service consumes auth USER_REGISTERED, USER_EMAIL_VERIFIED.
- seller service consumes auth USER_REGISTERED (records only).
- auth service consumes seller SELLER_* (grants/revokes SELLER role).

HTTP internal calls:
- auth -> seller: GET /internal/v1/sellers/by-user/{userId}/eligibility (no caller header; currently fails).
- seller -> auth: POST /internal/v1/auth/users/{userId}/roles/grant (with header).
- seller -> auth: POST /internal/v1/auth/users/{userId}/roles/revoke (missing endpoint).
- Other services -> seller eligibility (with header).

## 7. Known Inconsistencies and Non-Functional APIs

1. MeResponse.sellerStatus is always null. Frontend must use seller service for seller status.
2. (Fixed) Auth JWT now uses claim "permissions" (was "perms"); common SlickoJwtConverter reads "permissions". Gateway converter reads "permissions".
3. RoleService.listRoles returns code=name and description=null. createRole accepts description but does not persist it.
4. Auth Role entity has no description or code column; only name.
5. Internal revoke endpoint POST /internal/v1/auth/users/{userId}/roles/revoke is not implemented. AuthRoleClient (seller) calls it; revocation relies on Kafka events instead.
6. SellerEligibilityClient (auth) does not send X-Caller-Service header, so the eligibility HTTP call fails (403). Login therefore cannot add SELLER role from eligibility; role sync is event-driven.
7. (Fixed) Forgot password and resend verification send email via Spring Mail (SMTP). When MAIL_HOST is blank, the message is logged without the token (dev mode).
8. Signed document URL is not actually signed; it concatenates base URL + storage key.
9. Internal user endpoints have no caller allowlist filter (unlike seller). Any authenticated caller can call them.
10. Gateway has no route for JWKS; frontend must call auth service directly for /.well-known/jwks.json.
11. Seller apply route: gateway /api/v1/sellers/** requires SELLER role, but apply is reachable because the gateway rule is /api/v1/seller/** (singular). Verify gateway routing before relying on this.
12. Verification endpoints verify-otp and resend-otp are not implemented; their dead security rules were removed.
13. Auth change-password does not revoke sessions (unlike reset-password).
14. Auth refresh token generation uses UUIDs (not cryptographically ideal, noted in code).

## 8. Implementation Status Summary

Fully implemented services: auth, user, seller, gateway, common, eureka.
Skeleton services (no business endpoints): cart, catalog, commission, inventory, notification, order, payment, shipping.

Frontend should implement pages for auth, user profile/addresses, seller onboarding/admin, and admin customer management. Other domains are not available yet.

END OF DOCUMENT
