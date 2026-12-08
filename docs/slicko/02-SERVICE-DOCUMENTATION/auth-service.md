# Authentication & Identity Service

**Service:** `auth-service` · **Database:** `auth_db` · **Port (local):** 8081

**Purpose:** the platform's identity authority — credentials, login identity, roles, permissions, token lifecycle, and the security state that every other service trusts.

**Related:** [microservices overview](../01-ARCHITECTURE/microservices-overview.md) · [seller-service](seller-service.md) · [user-service](user-service.md) · [database overview](../03-DATABASE-DESIGN/database-overview.md) · [api contracts](../04-INTEGRATION/api-contracts.md) · [kafka events](../04-INTEGRATION/kafka-events.md)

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

Provide a single, auditable identity for every human actor on the platform, and issue the tokens that let the gateway and the other ten services decide who may do what.

### 1.2 Responsibilities

| Responsibility | Detail |
|---|---|
| Registration | Create a `CUSTOMER` account from a public registration request |
| Authentication | Verify credentials, apply lockout policy, issue access and refresh tokens |
| Token lifecycle | Short-lived JWT access tokens, rotating opaque refresh tokens, reuse detection, logout, logout-all |
| Password management | Change password, forgot/reset with single-use expiring tokens |
| Email verification | Issue and verify email verification tokens |
| Authorisation metadata | Roles, permissions, role→permission mapping, user→role grants |
| Privileged administration | `SUPER_ADMIN` manages roles, permissions and admin assignments |
| Seller role activation | Grant `SELLER` only after Seller Service approval; revoke on suspension or deactivation |
| Identity lookup | Internal endpoint returning identity and authorisation context for other services |

### 1.3 Scope

Included: accounts, credentials, sessions, tokens, roles, permissions, verification, lockout, audit of security events.

Excluded: customer profile fields and addresses (User Service), seller business data and approval decisions (Seller Service), business authorisation such as "is this order mine" (each owning service), MFA (`Not in MVP Scope`), social login (`Not in MVP Scope`), SSO, API keys for third parties.

### 1.4 Dependencies

| Direction | Service | Why |
|---|---|---|
| Depends on | Seller Service | Resolve seller eligibility at login and when issuing tokens |
| Depends on | Notification Service | Send verification and password-reset emails (via events) |
| Depended on by | API Gateway | Public key for JWT validation |
| Depended on by | Every service | JWT validation and identity lookup |
| Depended on by | Order Service | Customer identity for orders |

## 2. Functional requirements

### F-AUTH-01 — Customer registration

| Aspect | Detail |
|---|---|
| Description | A visitor registers with email, password, first and last name. A `CUSTOMER` account is created in `PENDING_VERIFICATION` status |
| Actors / permissions | Anonymous |
| Preconditions | Email not already registered |
| Main workflow | Validate → normalise email → hash password → insert `users` → grant `CUSTOMER` role → issue verification token → commit with `USER_REGISTERED` outbox row → email sent asynchronously |
| Validation | Email RFC-5322 shape and max 320 chars; password policy; first/last name 1–60 chars; no role field accepted from the client |
| Outcome | `201` with the new user's `public_id`, status and a session token pair `Proposed` |
| Failures | Duplicate email → `409 EMAIL_ALREADY_REGISTERED`; weak password → `422 WEAK_PASSWORD`; missing field → `400 VALIDATION_ERROR` |
| Business rules | Public registration creates `CUSTOMER` only. `SELLER`, `ADMIN`, `SUPER_ADMIN` can never be requested or self-assigned. Registration is rate limited per IP |

### F-AUTH-02 — Login

| Aspect | Detail |
|---|---|
| Description | Exchange email and password for an access token and a refresh token |
| Actors / permissions | Anonymous with credentials |
| Preconditions | Account exists and is not `DISABLED` |
| Main workflow | Look up by normalised email → check lockout → verify BCrypt hash → on success reset failure counter, record `last_login_at`, resolve roles and permissions, optionally resolve seller status → issue tokens |
| Validation | Email and password present; generic failure message never reveals whether the email exists |
| Outcome | `200` with `accessToken`, `refreshToken`, `expiresIn`, and a user summary including roles |
| Failures | Bad credentials → `401 INVALID_CREDENTIALS`; locked → `423 ACCOUNT_LOCKED`; unverified email → login allowed, `emailVerified: false`; disabled → `403 ACCOUNT_DISABLED` |
| Business rules | Five consecutive failures lock the account for 15 minutes `Proposed`. A successful login resets the counter. `SELLER` appears in the token only if Seller Service reports `APPROVED`. Seller status failure must not block customer login |

### F-AUTH-03 — Token refresh and rotation

| Aspect | Detail |
|---|---|
| Description | Exchange a valid refresh token for a new access token and a new refresh token |
| Actors | Authenticated user holding a refresh token |
| Preconditions | Refresh token exists, unexpired, unrevoked |
| Main workflow | Hash the presented token → find row → if already rotated (has `replaced_by_token_id`) treat as reuse → revoke the whole family and emit `REFRESH_TOKEN_REUSE_DETECTED` → otherwise revoke the row, insert a successor in the same family, issue a new access token |
| Validation | Token must be the current one in its family; expiry checked server-side |
| Outcome | `200` with a new token pair |
| Failures | Unknown token → `401 INVALID_REFRESH_TOKEN`; expired → `401 REFRESH_TOKEN_EXPIRED`; reused → `401 TOKEN_REUSE_DETECTED` and all sessions in the family revoked |
| Business rules | Refresh tokens are opaque random 256-bit values, stored only as SHA-256 hashes. A token is valid exactly once. Reuse revokes the family, forcing re-login |

### F-AUTH-04 — Logout and logout-all

| Aspect | Detail |
|---|---|
| Description | Revoke the presented refresh token, or every active token for the user |
| Actors | Authenticated user |
| Preconditions | Valid access token |
| Main workflow | Logout: revoke the supplied refresh token. Logout-all: revoke all unrevoked tokens for the user |
| Outcome | `204` |
| Failures | Already revoked → still `204` (idempotent) |
| Business rules | Access tokens are not revoked individually; they expire within 15 minutes `Proposed`. Logout-all is the response to a security incident |

### F-AUTH-05 — Forgot and reset password

| Aspect | Detail |
|---|---|
| Description | Send a single-use reset link; consume the token to set a new password |
| Actors | Anonymous (forgot), holder of a valid token (reset) |
| Main workflow | Forgot: always return `202`, create a token if the email exists (no user enumeration) → email → reset: validate token, apply password policy, update hash, mark token used, revoke all refresh tokens, emit `PASSWORD_RESET_COMPLETED` |
| Validation | Token unexpired (30 minutes `Proposed`), unused, belongs to a non-disabled user; new password must differ from the current one |
| Outcome | `202` for forgot; `204` for reset |
| Failures | Invalid or expired token → `400 INVALID_RESET_TOKEN`; weak password → `422 WEAK_PASSWORD` |
| Business rules | Reset never reveals whether an email exists. All sessions end after a reset |

### F-AUTH-06 — Email verification

| Aspect | Detail |
|---|---|
| Description | Verify an email address using a single-use token |
| Actors | Holder of the emailed token |
| Main workflow | Validate token → set `email_verified = true` and status `ACTIVE` if it was `PENDING_VERIFICATION` → mark token used → emit `USER_EMAIL_VERIFIED` |
| Outcome | `200` with `emailVerified: true` |
| Failures | Expired (24 hours `Proposed`) → `400 TOKEN_EXPIRED`; already used → `409 TOKEN_ALREADY_USED` |
| Business rules | Resend is rate limited to 3 per hour per user. Unverified users may browse; whether they may check out is PD-26 |

### F-AUTH-07 — Change password

| Aspect | Detail |
|---|---|
| Description | An authenticated user changes their password by supplying the current one |
| Actors | Authenticated user |
| Main workflow | Verify current password → apply policy → update hash → revoke other sessions, keep the current one `Proposed` |
| Failures | Wrong current password → `401 INVALID_CREDENTIALS`; weak new password → `422 WEAK_PASSWORD` |
| Business rules | Emits `PASSWORD_CHANGED`? — not published in the MVP; the security notification is sent through `USER_ROLE_CHANGED`-style events only where a role changes. Password change notification is `Proposed` as part of F-AUTH-12 |

### F-AUTH-08 — Role and permission administration

| Aspect | Detail |
|---|---|
| Description | `SUPER_ADMIN` lists roles and permissions, creates custom roles, and assigns or removes admin roles |
| Actors | `SUPER_ADMIN` |
| Preconditions | Caller holds `SUPER_ADMIN` |
| Main workflow | Validate role code uniqueness → insert/update → audit actor and timestamp |
| Validation | Role code matches `^[A-Z][A-Z0-9_]{2,39}$`; system roles cannot be deleted; `CUSTOMER` cannot be removed from a user who has orders `Proposed` |
| Outcome | `200`/`201` with the role or assignment |
| Failures | Duplicate code → `409 ROLE_EXISTS`; removing the last `SUPER_ADMIN` → `409 LAST_SUPER_ADMIN` |
| Business rules | Admin roles are never self-assigned. At least one `SUPER_ADMIN` must always remain |

### F-AUTH-09 — Seller role activation

| Aspect | Detail |
|---|---|
| Description | Grant `SELLER` when Seller Service approves an applicant; revoke on suspension or deactivation |
| Actors | System (event consumer); no human caller |
| Preconditions | `SELLER_APPROVED` / `SELLER_SUSPENDED` / `SELLER_DEACTIVATED` event received |
| Main workflow | Deduplicate by `eventId` → grant or revoke the role → write `processed_events` → optional audit event |
| Validation | Role must exist; grant is a no-op if already active; revoke is a no-op if not granted |
| Outcome | Role state matches seller status |
| Failures | Unknown role → event goes to DLT after retries and alerts operations |
| Business rules | The role is a projection of Seller Service state; it is never the authority. Every seller-facing service still checks Seller Service eligibility |

### F-AUTH-10 — Account lockout and unlock

| Aspect | Detail |
|---|---|
| Description | Lock an account after repeated failures; allow `ADMIN` to unlock |
| Actors | System (automatic), `ADMIN` (manual) |
| Main workflow | Increment `failed_login_attempts`; at threshold set `locked_until`; on expiry the next login attempt resets the counter |
| Outcome | `200` on manual unlock |
| Failures | Unlock of a `DISABLED` user is rejected → `409 ACCOUNT_DISABLED` |
| Business rules | Lockout is time-based, not permanent. Admin unlock is audited |

### F-AUTH-11 — Identity lookup for services

| Aspect | Detail |
|---|---|
| Description | Internal endpoint returning a user's public ID, status, roles and permissions |
| Actors | Internal services |
| Preconditions | Valid forwarded JWT or service token with `X-Caller-Service` allowlisted |
| Main workflow | Validate caller → return identity projection |
| Outcome | `200` with identity context |
| Failures | Missing caller header → `403`; unknown user → `404` |
| Business rules | Returns no credentials, no tokens and no password hash. |

### F-AUTH-12 — Security notifications

| Aspect | Detail |
|---|---|
| Description | Emit events for security-relevant changes so Notification can inform the user |
| Actors | System |
| Events | `USER_REGISTERED` (welcome/verification), `USER_EMAIL_VERIFIED`, `USER_ROLE_CHANGED`, `ACCOUNT_LOCKED`, `REFRESH_TOKEN_REUSE_DETECTED` |
| Business rules | Notification content never contains tokens or password material |

## 3. Internal module structure

```text
src/main/java/com/slicko/auth/
├── AuthServiceApplication.java
├── config/
│   ├── SecurityConfig.java
│   ├── JwtProperties.java
│   ├── PasswordEncoderConfig.java
│   ├── KafkaConfig.java
│   ├── OpenApiConfig.java
│   └── SchedulingConfig.java
├── controller/
│   ├── AuthController.java
│   ├── PasswordController.java
│   ├── VerificationController.java
│   ├── RoleAdminController.java
│   ├── UserRoleAdminController.java
│   └── internal/InternalIdentityController.java
├── dto/
│   ├── request/  (RegisterRequest, LoginRequest, RefreshRequest, PasswordResetRequest, ...)
│   └── response/ (TokenResponse, UserSummaryResponse, RoleResponse, IdentityResponse, ...)
├── entity/
│   ├── User.java
│   ├── Role.java
│   ├── Permission.java
│   ├── UserRole.java
│   ├── RolePermission.java
│   ├── RefreshToken.java
│   ├── PasswordResetToken.java
│   └── VerificationToken.java
├── enums/
│   ├── UserStatus.java
│   ├── RoleCode.java
│   ├── PermissionCode.java
│   └── VerificationPurpose.java
├── exception/
│   ├── GlobalExceptionHandler.java
│   ├── AuthException.java
│   └── ErrorCode.java
├── mapper/
│   ├── UserMapper.java
│   └── RoleMapper.java
├── repository/
│   ├── UserRepository.java
│   ├── RoleRepository.java
│   ├── PermissionRepository.java
│   ├── UserRoleRepository.java
│   ├── RefreshTokenRepository.java
│   ├── PasswordResetTokenRepository.java
│   └── VerificationTokenRepository.java
├── security/
│   ├── JwtService.java
│   ├── TokenHasher.java
│   ├── JwtAuthenticationFilter.java
│   ├── CurrentUser.java
│   └── PermissionEvaluator.java
├── service/
│   ├── RegistrationService.java
│   ├── AuthenticationService.java
│   ├── TokenService.java
│   ├── PasswordService.java
│   ├── VerificationService.java
│   ├── RoleService.java
│   ├── SellerRoleProjection.java
│   └── IdentityQueryService.java
├── messaging/
│   ├── outbox/ (OutboxEvent, OutboxRepository, OutboxRelay)
│   ├── producer/AuthEventPublisher.java
│   └── consumer/SellerLifecycleListener.java
└── util/
    ├── EmailNormalizer.java
    └── PasswordPolicy.java
```

## 4. Database design

Database: `auth_db`. Eight domain tables plus the standard `outbox_events` (this service publishes, does not consume).

### 4.1 `users`

One row per login identity. A user exists before any customer profile and may later become a seller.

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public identity used in tokens and APIs |
| email | VARCHAR(320) | — | — | No | — | `UNIQUE`, stored lower-case | Login identifier |
| phone | VARCHAR(20) | — | — | Yes | NULL | — | Optional contact number |
| password_hash | VARCHAR(100) | — | — | No | — | BCrypt, strength 12 | Never returned or logged |
| status | VARCHAR(24) | — | — | No | `'PENDING_VERIFICATION'` | `CHECK (status IN ('PENDING_VERIFICATION','ACTIVE','LOCKED','DISABLED'))` | Account state |
| email_verified | BOOLEAN | — | — | No | `false` | — | Set by verification |
| phone_verified | BOOLEAN | — | — | No | `false` | — | Reserved; phone verification `Not in MVP Scope` |
| failed_login_attempts | INT | — | — | No | `0` | `CHECK (failed_login_attempts >= 0)` | Resets on success |
| locked_until | TIMESTAMPTZ | — | — | Yes | NULL | — | Lock expiry |
| last_login_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Informational |
| password_changed_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Invalidates older sessions by policy |
| version | BIGINT | — | — | No | `0` | Optimistic lock | Concurrency control |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Last update |

Indexes: `uq_users_email (email)`, `uq_users_public_id (public_id)`, `ix_users_status (status)`.

Sample record:

| id | public_id | email | status | email_verified | failed_login_attempts |
|---|---|---|---|---|---|
| 1 | `4f7c2b1e-9a3d-4c21-8b55-2e6f7a9c0d11` | `priya@example.com` | `ACTIVE` | true | 0 |

### 4.2 `roles`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| code | VARCHAR(40) | — | — | No | — | `UNIQUE`, `CHECK (code ~ '^[A-Z][A-Z0-9_]{2,39}$')` | `SUPER_ADMIN`, `ADMIN`, `SUPPORT`, `CUSTOMER`, `SELLER` |
| name | VARCHAR(80) | — | — | No | — | — | Display name |
| description | VARCHAR(255) | — | — | Yes | NULL | — | Purpose |
| is_system | BOOLEAN | — | — | No | `false` | — | System roles cannot be deleted |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Last update |

Seed rows: `SUPER_ADMIN` (system), `ADMIN` (system), `SUPPORT` (system), `CUSTOMER` (system), `SELLER` (system).

### 4.3 `permissions`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| code | VARCHAR(80) | — | — | No | — | `UNIQUE` | e.g. `seller.approve`, `product.moderate`, `refund.approve` |
| description | VARCHAR(255) | — | — | Yes | NULL | — | Purpose |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |

Permission catalogue (canonical names; other services reference these strings):

| Permission | Granted to (default) | Guards |
|---|---|---|
| `seller.review` | `ADMIN` | Seller application review |
| `seller.approve` | `ADMIN` | Approve/reject/suspend sellers |
| `product.moderate` | `ADMIN` | Product moderation |
| `catalog.manage` | `ADMIN` | Categories and brands |
| `customer.read` | `ADMIN`, `SUPPORT` | Customer lookup |
| `order.read.all` | `ADMIN`, `SUPPORT` | Order oversight |
| `order.cancel.any` | `ADMIN` | Admin cancellation |
| `refund.approve` | `ADMIN` | Approve refunds |
| `commission.manage` | `ADMIN` | Commission rules |
| `settlement.manage` | `ADMIN` | Settlement batches |
| `stock.adjust.any` | `ADMIN` | Stock adjustment across sellers |
| `role.manage` | `SUPER_ADMIN` | Role and admin assignment |
| `audit.read` | `SUPER_ADMIN` | Audit review |

### 4.4 `role_permissions`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| role_id | BIGINT | Yes | `roles.id` | No | — | `ON DELETE CASCADE` | Role |
| permission_id | BIGINT | Yes | `permissions.id` | No | — | `ON DELETE CASCADE` | Permission |

Primary key: `(role_id, permission_id)`.

### 4.5 `user_roles`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| user_id | BIGINT | — | `users.id` | No | — | `ON DELETE CASCADE` | User |
| role_id | BIGINT | — | `roles.id` | No | — | — | Role |
| granted_by | UUID | — | — | Yes | NULL | — | Actor's public ID; NULL for system |
| granted_at | TIMESTAMPTZ | — | — | No | `now()` | — | Grant time |
| revoked_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Revocation time |
| revoke_reason | VARCHAR(120) | — | — | Yes | NULL | — | Why access ended |

Indexes: `uq_user_roles_active UNIQUE (user_id, role_id) WHERE revoked_at IS NULL`, `ix_user_roles_user (user_id)`.

### 4.6 `refresh_tokens`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| user_id | BIGINT | — | `users.id` | No | — | `ON DELETE CASCADE` | Owner |
| token_hash | CHAR(64) | — | — | No | — | `UNIQUE` | SHA-256 of the opaque token |
| family_id | UUID | — | — | No | — | — | Rotation family |
| issued_at | TIMESTAMPTZ | — | — | No | `now()` | — | Issue time |
| expires_at | TIMESTAMPTZ | — | — | No | — | `CHECK (expires_at > issued_at)` | Expiry |
| revoked_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Explicit or rotation revocation |
| replaced_by_token_id | BIGINT | — | `refresh_tokens.id` | Yes | NULL | — | Successor; set means already used |
| user_agent | VARCHAR(255) | — | — | Yes | NULL | — | Client hint |
| ip_address | INET | — | — | Yes | NULL | — | Client IP for audit |

Indexes: `uq_refresh_tokens_hash (token_hash)`, `ix_refresh_tokens_user (user_id, revoked_at)`, `ix_refresh_tokens_family (family_id)`.

### 4.7 `password_reset_tokens`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| user_id | BIGINT | — | `users.id` | No | — | `ON DELETE CASCADE` | Owner |
| token_hash | CHAR(64) | — | — | No | — | `UNIQUE` | SHA-256 of the emailed token |
| requested_ip | INET | — | — | Yes | NULL | — | Request origin |
| expires_at | TIMESTAMPTZ | — | — | No | — | — | 30 minutes after issue `Proposed` |
| used_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Single use |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Issue time |

Index: `ix_password_reset_tokens_user (user_id, used_at)`.

### 4.8 `verification_tokens`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| user_id | BIGINT | — | `users.id` | No | — | `ON DELETE CASCADE` | Owner |
| token_hash | CHAR(64) | — | — | No | — | `UNIQUE` | SHA-256 of the emailed token |
| purpose | VARCHAR(32) | — | — | No | `'EMAIL_VERIFICATION'` | `CHECK (purpose IN ('EMAIL_VERIFICATION'))` | Extensible purpose |
| expires_at | TIMESTAMPTZ | — | — | No | — | — | 24 hours `Proposed` |
| used_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Single use |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Issue time |

### 4.9 Relationships and rules

| Relationship | Cardinality | Constraint |
|---|---|---|
| `users` → `user_roles` | 1:N | FK, cascade delete |
| `roles` → `user_roles` | 1:N | FK |
| `roles` → `role_permissions` | 1:N | FK, cascade delete |
| `permissions` → `role_permissions` | 1:N | FK, cascade delete |
| `users` → `refresh_tokens` | 1:N | FK, cascade delete |
| `users` → `password_reset_tokens` | 1:N | FK, cascade delete |
| `users` → `verification_tokens` | 1:N | FK, cascade delete |

Business validations:

1. An email exists at most once, compared lower-cased.
2. A user always has at least the `CUSTOMER` role until deactivated.
3. A role grant is unique among active grants.
4. A refresh token is single-use; reuse revokes the family.
5. Tokens are never stored in plaintext.
6. `public_id` never changes.

## 5. Entity relationship diagram

```mermaid
erDiagram
    USERS ||--o{ USER_ROLES : "granted"
    ROLES ||--o{ USER_ROLES : "granted to"
    ROLES ||--o{ ROLE_PERMISSIONS : "has"
    PERMISSIONS ||--o{ ROLE_PERMISSIONS : "belongs to"
    USERS ||--o{ REFRESH_TOKENS : "sessions"
    USERS ||--o{ PASSWORD_RESET_TOKENS : "reset"
    USERS ||--o{ VERIFICATION_TOKENS : "verify"

    USERS {
        bigint id PK
        uuid public_id UK
        varchar email UK
        varchar password_hash
        varchar status
        int failed_login_attempts
        timestamptz locked_until
    }
    ROLES {
        bigint id PK
        varchar code UK
        boolean is_system
    }
    PERMISSIONS {
        bigint id PK
        varchar code UK
    }
    USER_ROLES {
        bigint id PK
        bigint user_id FK
        bigint role_id FK
        timestamptz granted_at
        timestamptz revoked_at
    }
    ROLE_PERMISSIONS {
        bigint role_id PK
        bigint permission_id PK
    }
    REFRESH_TOKENS {
        bigint id PK
        bigint user_id FK
        char token_hash UK
        uuid family_id
        bigint replaced_by_token_id FK
    }
    PASSWORD_RESET_TOKENS {
        bigint id PK
        bigint user_id FK
        char token_hash UK
        timestamptz used_at
    }
    VERIFICATION_TOKENS {
        bigint id PK
        bigint user_id FK
        char token_hash UK
        varchar purpose
    }
```

## 6. API documentation

Base path `/api/v1`. All responses use the standard envelope and error body. Endpoint count: **16** (11 public/user-facing, 3 admin, 2 internal).

### 6.1 Endpoint summary

| # | Method | Endpoint | Description | Auth | Authorization |
|---|---|---|---|---|---|
| 1 | POST | `/auth/register` | Register a customer | No | Anonymous |
| 2 | POST | `/auth/login` | Authenticate | No | Anonymous |
| 3 | POST | `/auth/refresh` | Rotate tokens | No | Valid refresh token |
| 4 | POST | `/auth/logout` | Revoke one refresh token | Yes | Any authenticated |
| 5 | POST | `/auth/logout-all` | Revoke all sessions | Yes | Any authenticated |
| 6 | POST | `/auth/password/forgot` | Request reset email | No | Anonymous |
| 7 | POST | `/auth/password/reset` | Set new password | No | Valid reset token |
| 8 | POST | `/auth/password/change` | Change password | Yes | Any authenticated |
| 9 | POST | `/auth/verify/email` | Verify email | No | Valid verification token |
| 10 | POST | `/auth/verify/email/resend` | Resend verification | Yes | Any authenticated |
| 11 | GET | `/auth/me` | Current identity, roles, permissions | Yes | Any authenticated |
| 12 | GET | `/admin/roles` | List roles | Yes | `SUPER_ADMIN` |
| 13 | POST | `/admin/roles` | Create a custom role | Yes | `SUPER_ADMIN` |
| 14 | PUT | `/admin/users/{userId}/roles` | Replace a user's admin roles | Yes | `SUPER_ADMIN` |
| 15 | GET | `/internal/v1/auth/users/{userId}` | Identity context for services | Yes | Service caller allowlist |
| 16 | POST | `/internal/v1/auth/users/{userId}/roles/grant` | Grant a role (seller approval) | Yes | Service caller allowlist |

### 6.2 Registration

`POST /api/v1/auth/register`

```json
{
  "email": "priya@example.com",
  "password": "Str0ng!Passphrase",
  "firstName": "Priya",
  "lastName": "Sharma"
}
```

`201 Created`

```json
{
  "data": {
    "userId": "4f7c2b1e-9a3d-4c21-8b55-2e6f7a9c0d11",
    "email": "priya@example.com",
    "status": "PENDING_VERIFICATION",
    "emailVerified": false,
    "roles": ["CUSTOMER"],
    "accessToken": "eyJhbGciOiJSUzI1NiIs...",
    "refreshToken": "r5t8...opaque...",
    "expiresIn": 900
  },
  "meta": { "correlationId": "3f1c9a52-8d1e-4a44-9a4e-8f0b0c7d2a11" }
}
```

Errors: `400 VALIDATION_ERROR` (field errors), `409 EMAIL_ALREADY_REGISTERED`, `422 WEAK_PASSWORD`, `429 RATE_LIMIT_EXCEEDED`.

### 6.3 Login

`POST /api/v1/auth/login`

```json
{ "email": "priya@example.com", "password": "Str0ng!Passphrase" }
```

`200 OK`

```json
{
  "data": {
    "userId": "4f7c2b1e-9a3d-4c21-8b55-2e6f7a9c0d11",
    "email": "priya@example.com",
    "status": "ACTIVE",
    "emailVerified": true,
    "roles": ["CUSTOMER", "SELLER"],
    "accessToken": "eyJhbGciOiJSUzI1NiIs...",
    "refreshToken": "9f2c...opaque...",
    "expiresIn": 900
  },
  "meta": { "correlationId": "..." }
}
```

Errors: `401 INVALID_CREDENTIALS`, `423 ACCOUNT_LOCKED`, `403 ACCOUNT_DISABLED`.

### 6.4 Refresh

```json
{ "refreshToken": "9f2c...opaque..." }
```

`200 OK` returns a new pair. `401 TOKEN_REUSE_DETECTED` revokes the family; the client must re-authenticate.

### 6.5 Current identity

`GET /api/v1/auth/me` → `200 OK`

```json
{
  "data": {
    "userId": "4f7c2b1e-9a3d-4c21-8b55-2e6f7a9c0d11",
    "email": "priya@example.com",
    "status": "ACTIVE",
    "emailVerified": true,
    "roles": ["CUSTOMER", "SELLER"],
    "permissions": ["catalog.manage.own", "inventory.adjust.own"],
    "sellerStatus": "APPROVED"
  },
  "meta": { "correlationId": "..." }
}
```

`sellerStatus` is `null` for non-sellers.

### 6.6 Admin role assignment

`PUT /api/v1/admin/users/{userId}/roles`

```json
{ "roles": ["ADMIN"], "reason": "Support lead onboarding" }
```

`200 OK`. Errors: `403 FORBIDDEN`, `404 USER_NOT_FOUND`, `409 LAST_SUPER_ADMIN`, `422 INVALID_ROLE`.

### 6.7 Internal identity endpoint

`GET /internal/v1/auth/users/{userId}` → `200 OK`

```json
{
  "data": {
    "userId": "4f7c2b1e-9a3d-4c21-8b55-2e6f7a9c0d11",
    "email": "priya@example.com",
    "status": "ACTIVE",
    "roles": ["CUSTOMER", "SELLER"],
    "permissions": ["..."],
    "emailVerified": true
  }
}
```

Headers required: `X-Caller-Service`, `X-Correlation-Id`. Unknown caller → `403 CALLER_NOT_ALLOWED`.

### 6.8 Validation and error rules

| Field | Rule |
|---|---|
| `email` | Required, max 320, valid shape, normalised to lower case |
| `password` | 10–72 characters, at least one upper, one lower, one digit, one symbol `Proposed` |
| `firstName`, `lastName` | 1–60 characters, trimmed, no control characters |
| `refreshToken` | Required, 32–512 characters |
| `roles` | Non-empty list of existing role codes; `SUPER_ADMIN` assignment requires `SUPER_ADMIN` caller |

Standard error example:

```json
{
  "timestamp": "2026-12-08T10:00:00Z",
  "status": 400,
  "code": "VALIDATION_ERROR",
  "message": "Request validation failed",
  "path": "/api/v1/auth/register",
  "correlationId": "3f1c9a52-8d1e-4a44-9a4e-8f0b0c7d2a11",
  "fieldErrors": [
    { "field": "password", "code": "WEAK_PASSWORD", "message": "Password must contain a symbol" }
  ]
}
```

## 7. Kafka events

### 7.1 Produced

Topic: `slicko.auth.user.v1` (key = user `public_id`). DLT: `slicko.auth.user.v1.dlt`.

| Event | Trigger | Payload (payload object) |
|---|---|---|
| `USER_REGISTERED` | Successful registration | `userId, email, firstName, lastName, registeredAt` |
| `USER_EMAIL_VERIFIED` | Verification token consumed | `userId, email, verifiedAt` |
| `PASSWORD_RESET_COMPLETED` | Password reset succeeded | `userId, resetAt` |
| `ACCOUNT_LOCKED` | Lockout threshold reached | `userId, email, lockedUntil, failedAttempts` |
| `USER_ROLE_CHANGED` | Admin role change or seller projection change | `userId, roles, changeType (GRANTED/REVOKED), roleCode, changedAt` |

`USER_ROLE_CHANGED` is used for admin role changes and for the seller projection, so downstream consumers see one consistent signal.

### 7.2 Consumed

Topic: `slicko.seller.seller.v1`. Consumer group: `auth-service`.

| Event | Effect | Idempotency |
|---|---|---|
| `SELLER_APPROVED` | Grant `SELLER` role | `processed_events (consumer_group, event_id)` unique |
| `SELLER_SUSPENDED` | Revoke `SELLER` role | Same |
| `SELLER_REJECTED`, `SELLER_DEACTIVATED` | Revoke `SELLER` role if present | Same |

Failure handling: bounded retry (5 attempts, exponential backoff from 1 s to 5 minutes), then DLT with the original headers. Replay after the fix is safe because role grant/revoke are idempotent.

Event example:

```json
{
  "eventId": "b4d1f0c2-5a67-4c3e-9b21-7d8e6f5a4c33",
  "eventType": "USER_ROLE_CHANGED",
  "aggregateId": "4f7c2b1e-9a3d-4c21-8b55-2e6f7a9c0d11",
  "occurredAt": "2026-12-08T10:04:11Z",
  "version": 1,
  "correlationId": "3f1c9a52-8d1e-4a44-9a4e-8f0b0c7d2a11",
  "payload": {
    "userId": "4f7c2b1e-9a3d-4c21-8b55-2e6f7a9c0d11",
    "roles": ["CUSTOMER", "SELLER"],
    "changeType": "GRANTED",
    "roleCode": "SELLER",
    "changedAt": "2026-12-08T10:04:11Z"
  }
}
```

## 8. Service communication

| Direction | Counterpart | Mechanism | Purpose | Failure handling |
|---|---|---|---|---|
| Outbound | Seller Service | `GET /internal/v1/sellers/by-user/{authUserId}/eligibility` | Resolve whether `SELLER` should appear in the session | Fail open: customer login succeeds without the seller role; seller services re-check |
| Outbound | Seller Service | Event consumption | Keep the role projection in sync | Retry then DLT |
| Outbound | Notification Service | Events | Verification, reset, security emails | At-least-once; notification dedup |
| Inbound | Gateway | None | Gateway fetches the public key at startup and caches it `Proposed` | Key rotation documented in §9 |
| Inbound | All services | Internal identity endpoint | Identity context | Callers degrade: unknown identity → 403 on the action |

Token issuance never calls more than one other service, and a failure of that call cannot block authentication.

## 9. Security

### 9.1 Token design

| Aspect | Decision `Proposed` |
|---|---|
| Algorithm | RS256 asymmetric |
| Access token TTL | 15 minutes |
| Refresh token TTL | 30 days, rotated on each use |
| Claims | `iss`, `aud`, `sub` (user public UUID), `jti`, `iat`, `exp`, `roles`, `perms` (optional, capped), `token_type=access` |
| Key management | Private key held by Auth only; public key distributed via JWKS endpoint |
| Revocation | Access tokens expire naturally; refresh tokens revoked explicitly; role changes take effect within one access-token lifetime |

### 9.2 Roles and permissions

Role checks are coarse. Permission strings are fine-grained and are enforced by the service that owns the resource. Other services receive permissions in the token only if the list stays under a configured size `Proposed`; otherwise they call the identity endpoint.

### 9.3 Authentication controls

| Control | Detail |
|---|---|
| Password storage | BCrypt strength 12 |
| Password policy | Length and character rules, identical on client and server |
| Lockout | 5 failures → 15 minutes |
| User enumeration | Login and forgot-password return generic responses |
| Timing | Password comparison always runs, even for unknown emails `Proposed` |
| Token storage | Only hashes are stored; raw tokens exist only in transit and email |
| Rate limits | Login/register/reset 10 per minute per IP + identifier hash |

### 9.4 Sensitive data handling

| Data | Handling |
|---|---|
| Password hash | Never serialised, never logged |
| Refresh/reset/verification tokens | Hash only; never logged |
| Email/phone | Masked in logs (`p***@example.com`) |
| IP address | Stored for audit; not exposed to other users |
| JWT | Never logged; the gateway logs only the subject when needed |

### 9.5 Audit logging

| Action | Recorded |
|---|---|
| Registration | `USER_REGISTERED` event, `created_at`, IP |
| Login success/failure | `last_login_at`, counters; failures counted, not individually logged with credentials |
| Lockout / unlock | `ACCOUNT_LOCKED` event, actor for manual unlock |
| Password reset | `PASSWORD_RESET_COMPLETED` event |
| Role grant/revoke | `user_roles` row with `granted_by`, `revoked_at`, reason |
| Admin role change | `USER_ROLE_CHANGED`, actor, reason |

### 9.6 Threats and mitigations

| Threat | Mitigation |
|---|---|
| Credential stuffing | Rate limits, lockout, generic errors |
| Token theft | Short access TTL, refresh rotation, reuse detection |
| Privilege escalation | Roles only granted by `SUPER_ADMIN` or seller projection; no client-supplied role |
| JWT forgery | Asymmetric signature, issuer/audience validation at gateway and services |
| Enumeration | Generic responses, equalised timing |
| Brute force on reset tokens | 256-bit tokens, 30-minute expiry, single use, rate limited |

## 10. Business workflows and state transitions

### 10.1 User status model

```mermaid
stateDiagram-v2
    [*] --> PENDING_VERIFICATION: register
    PENDING_VERIFICATION --> ACTIVE: email verified
    PENDING_VERIFICATION --> ACTIVE: login before verification (allowed)
    ACTIVE --> LOCKED: 5 failed logins
    LOCKED --> ACTIVE: lock expires or admin unlock
    ACTIVE --> DISABLED: admin action
    DISABLED --> ACTIVE: admin re-enable
```

### 10.2 Login and token issue

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant A as Auth Service
    participant S as Seller Service
    participant D as auth_db
    C->>A: POST /auth/login
    A->>D: find user by email
    A->>A: check lockout, verify BCrypt
    alt credentials invalid
        A->>D: increment failed attempts, maybe lock
        A-->>C: 401 INVALID_CREDENTIALS
    else valid
        A->>S: GET seller eligibility
        S-->>A: APPROVED / none / error
        A->>D: reset counters, load roles+permissions, insert refresh token
        A-->>C: 200 accessToken + refreshToken + roles
    end
```

### 10.3 Refresh with reuse detection

```mermaid
flowchart TD
    A["POST /auth/refresh"] --> B["Hash token, find row"]
    B --> C{"Row found?"}
    C -- No --> Z["401 INVALID_REFRESH_TOKEN"]
    C -- Yes --> D{"revoked or replaced?"}
    D -- "replaced_by_token_id set" --> E["Reuse: revoke family"]
    E --> F["Emit REFRESH_TOKEN_REUSE_DETECTED"]
    F --> Z2["401 TOKEN_REUSE_DETECTED"]
    D -- "revoked normally" --> Z
    D -- No --> G{"expired?"}
    G -- Yes --> Z3["401 REFRESH_TOKEN_EXPIRED"]
    G -- No --> H["Revoke current, insert successor in family"]
    H --> I["Issue new access + refresh token"]
```

### 10.4 Seller role activation

```mermaid
sequenceDiagram
    autonumber
    participant SEL as Seller Service
    participant K as Kafka
    participant A as Auth Service
    participant D as auth_db
    SEL->>K: SELLER_APPROVED
    K->>A: deliver event
    A->>D: insert processed_events (eventId)
    A->>D: grant SELLER role if absent
    A->>D: write USER_ROLE_CHANGED to outbox
    A-->>K: commit offset
    Note over A: duplicate delivery hits the unique eventId and is skipped
```

### 10.5 Failure and compensation

| Failure | Compensation |
|---|---|
| Seller eligibility call fails at login | Customer login succeeds without `SELLER`; seller endpoints return `403 SELLER_NOT_ELIGIBLE` |
| Role grant event fails permanently | DLT + operations alert; manual grant through the admin endpoint with a reason |
| Verification email not delivered | Resend endpoint; token expiry is 24 hours |
| Reset token leaked | Single use, 30-minute expiry; password reset revokes all sessions |

## 11. Testing strategy

| Level | Cases |
|---|---|
| Unit | Password policy; email normalisation; token hashing; lockout thresholds; permission resolution; role code validation |
| Service | Registration duplicate handling; login with lockout transitions; refresh rotation and reuse detection; reset token expiry; role projection idempotency |
| Controller | Status codes and error bodies for all 16 endpoints; field validation messages; missing headers on internal endpoints |
| Repository | Unique constraints on email, token hashes, active role grants; optimistic locking on `users.version` |
| Integration | Flyway from empty; BCrypt round trip; JPQL/native queries |
| Kafka | `SELLER_APPROVED` grants exactly once under duplicate delivery; DLT after exhausted retries; replay produces no duplicate role rows |
| Security | Customer token cannot reach admin routes; expired/forged/wrong-audience tokens rejected; privilege escalation attempts through the register payload are ignored; refresh reuse revokes the family |
| Negative | Case-varied duplicate email; disabled user login; used reset token; verification token for another user; `SUPER_ADMIN` removal of the last super admin |
