# User Management Service

**Service:** `user-service` · **Database:** `user_db` · **Port (local):** 8082

**Purpose:** own the customer's profile and delivery addresses — the human-facing data that is not identity.

**Related:** [auth-service](auth-service.md) · [order-service](order-service.md) · [database overview](../03-DATABASE-DESIGN/database-overview.md) · [api contracts](../04-INTEGRATION/api-contracts.md)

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

Hold each customer's display profile and the addresses they ship to, so that checkout can capture an immutable address snapshot without asking the customer to retype it, and so that other services never need to know a customer's personal details.

### 1.2 Responsibilities

| Responsibility | Detail |
|---|---|
| Profile creation | Create a profile when `USER_REGISTERED` arrives |
| Profile maintenance | Read and update display name, contact details, avatar key, marketing preference |
| Address book | Create, read, update, soft-delete addresses; exactly one default |
| Address supply | Serve a validated address to Order Service at checkout |
| Customer lookup | Provide permitted customer information to `ADMIN` and `SUPPORT` |

### 1.3 Scope

Included: profile fields, addresses, default address rules, soft deletion, opt-in flags.

Excluded: credentials, passwords, tokens (Auth); role assignment (Auth); order history (Order); support tickets (`Not in MVP Scope` — A-12); loyalty, wallet, preferences beyond marketing opt-in (`Not in MVP Scope`).

### 1.4 Dependencies

| Direction | Service | Why |
|---|---|---|
| Depends on | Auth | Identity existence; consumes `USER_REGISTERED`, `USER_EMAIL_VERIFIED` |
| Depended on by | Order | Address validation and snapshot at checkout |
| Depended on by | Notification | Recipient name and email are carried in event payloads, not fetched |
| Depended on by | Admin portal | Customer lookup within permission scope |

## 2. Functional requirements

### F-USER-01 — Create profile on registration

| Aspect | Detail |
|---|---|
| Description | Consume `USER_REGISTERED` and create a customer profile |
| Actors | System |
| Preconditions | No profile exists for that `auth_user_id` |
| Main workflow | Deduplicate by `eventId` → insert profile with names and email from the event → commit |
| Validation | `auth_user_id` unique; email required; names may be blank if the event did not carry them |
| Outcome | Profile exists, status `ACTIVE` |
| Failures | Duplicate event → skipped; profile already exists → skipped without error |
| Business rules | Profile creation is eventual; a missing profile must never block login. Profile is created once and never recreated with a different `public_id` |

### F-USER-02 — Read and update profile

| Aspect | Detail |
|---|---|
| Description | A customer reads and edits their own profile |
| Actors | `CUSTOMER` (owner) |
| Preconditions | Authenticated; profile exists |
| Main workflow | Resolve profile by `auth_user_id` from the token → apply update with optimistic locking |
| Validation | First/last name 1–60 chars; display name 1–80; phone E.164-ish 8–20 digits with optional `+`; avatar key max 512 chars; email is read-only here (changing it is a future Auth feature) |
| Outcome | `200` with the updated profile |
| Failures | Missing profile → `404 PROFILE_NOT_FOUND`; concurrent edit → `409 CONCURRENT_MODIFICATION`; invalid field → `400 VALIDATION_ERROR` |
| Business rules | A customer can only ever read or write their own profile. `userId` in the path is never trusted; the token decides |

### F-USER-03 — Address book management

| Aspect | Detail |
|---|---|
| Description | CRUD over delivery addresses with a single default |
| Actors | `CUSTOMER` (owner) |
| Preconditions | Authenticated |
| Main workflow | Create: validate → insert → if it is the first address, make it default. Update: validate → update. Delete: soft delete via `deleted_at`; if it was default, promote the most recently used remaining address |
| Validation | Recipient 1–80; phone required; line1 5–200; line2 optional ≤200; landmark optional ≤120; city 1–80; state 1–80; postal code 4–10 digits; country `IN` in MVP; at most 10 active addresses per customer `Proposed` |
| Outcome | `201` on create, `200` on update, `204` on delete |
| Failures | Address not owned → `404 ADDRESS_NOT_FOUND` (never `403`, to avoid existence leaks); limit exceeded → `422 ADDRESS_LIMIT_REACHED`; invalid postal code → `400 VALIDATION_ERROR` |
| Business rules | An order snapshot is never affected by later address edits or deletion. Deleting the default always leaves exactly one default if any active address remains |

### F-USER-04 — Set default address

| Aspect | Detail |
|---|---|
| Description | Mark one address as default |
| Actors | `CUSTOMER` (owner) |
| Main workflow | Clear the previous default and set the new one in one transaction |
| Outcome | `200` |
| Failures | Address deleted or not owned → `404` |
| Business rules | Exactly one default per customer with active addresses, enforced by a partial unique index |

### F-USER-05 — Address supply to checkout

| Aspect | Detail |
|---|---|
| Description | Internal endpoint returning one address for Order Service to snapshot |
| Actors | Order Service (internal) |
| Preconditions | Caller is Order Service; address belongs to the customer in the forwarded token |
| Main workflow | Validate caller and ownership → return address projection |
| Outcome | `200` with address fields |
| Failures | Not found or not owned → `404`; caller not allowed → `403` |
| Business rules | The endpoint is read-only. Order stores its own copy; User Service does not track orders |

### F-USER-06 — Customer lookup for admin and support

| Aspect | Detail |
|---|---|
| Description | `ADMIN` and `SUPPORT` can retrieve a customer's profile and addresses to assist with a case |
| Actors | `ADMIN`, `SUPPORT` (read), `SUPER_ADMIN` |
| Preconditions | Caller has `customer.read` |
| Main workflow | Search by email or name fragment, or fetch by customer ID; paginate |
| Outcome | `200` with a paginated list or a single record |
| Failures | `403` without permission; `404` unknown |
| Business rules | `SUPPORT` sees contact details but not payment data. Every admin read is logged with the actor |

### F-USER-07 — Contact verification projection

| Aspect | Detail |
|---|---|
| Description | Consume `USER_EMAIL_VERIFIED` and mark the profile's email as verified |
| Actors | System |
| Outcome | `email_verified` set to true |
| Business rules | Idempotent; out-of-order delivery is harmless |

## 3. Internal module structure

```text
src/main/java/com/slicko/user/
├── UserServiceApplication.java
├── config/         (SecurityConfig, KafkaConfig, OpenApiConfig, JacksonConfig)
├── controller/
│   ├── ProfileController.java
│   ├── AddressController.java
│   ├── CustomerAdminController.java
│   └── internal/InternalAddressController.java
├── dto/
│   ├── request/  (UpdateProfileRequest, CreateAddressRequest, UpdateAddressRequest)
│   └── response/ (ProfileResponse, AddressResponse, CustomerSummaryResponse)
├── entity/       (CustomerProfile, CustomerAddress)
├── enums/        (ProfileStatus, AddressType)
├── exception/    (GlobalExceptionHandler, ErrorCode, ResourceNotFoundException)
├── mapper/       (ProfileMapper, AddressMapper)
├── repository/   (CustomerProfileRepository, CustomerAddressRepository)
├── service/
│   ├── ProfileService.java
│   ├── AddressService.java
│   ├── DefaultAddressPolicy.java
│   └── CustomerQueryService.java
├── messaging/
│   ├── outbox/   (OutboxEvent, OutboxRepository, OutboxRelay)
│   ├── producer/UserEventPublisher.java
│   └── consumer/RegistrationListener.java
└── util/         (PhoneNormalizer, PostalCodeValidator)
```

## 4. Database design

Database: `user_db`. Two domain tables plus standard `outbox_events` and `processed_events`.

### 4.1 `customer_profiles`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public customer ID |
| auth_user_id | UUID | — | — | No | — | `UNIQUE` | External reference to `auth_db.users.public_id` (no FK) |
| first_name | VARCHAR(60) | — | — | Yes | NULL | — | Given name |
| last_name | VARCHAR(60) | — | — | Yes | NULL | — | Family name |
| display_name | VARCHAR(80) | — | — | Yes | NULL | — | Preferred display name |
| email | VARCHAR(320) | — | — | No | — | stored lower-case | Contact email copied from registration |
| email_verified | BOOLEAN | — | — | No | `false` | — | Projection of Auth verification |
| phone | VARCHAR(20) | — | — | Yes | NULL | — | Contact phone |
| avatar_key | VARCHAR(512) | — | — | Yes | NULL | — | Object-storage key |
| marketing_opt_in | BOOLEAN | — | — | No | `false` | — | Non-transactional email consent |
| status | VARCHAR(20) | — | — | No | `'ACTIVE'` | `CHECK (status IN ('ACTIVE','SUSPENDED','CLOSED'))` | Profile state |
| version | BIGINT | — | — | No | `0` | Optimistic lock | Concurrency |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Last update |

Indexes: `uq_customer_profiles_auth_user (auth_user_id)`, `uq_customer_profiles_public_id (public_id)`, `ix_customer_profiles_email (email)`.

Sample record:

| id | public_id | auth_user_id | first_name | email | status |
|---|---|---|---|---|---|
| 1 | `a81d...` | `4f7c2b1e-9a3d-4c21-8b55-2e6f7a9c0d11` | Priya | `priya@example.com` | `ACTIVE` |

### 4.2 `customer_addresses`

| Column | Data Type | PK | FK | Nullable | Default | Constraints | Description |
|---|---|---|---|---|---|---|---|
| id | BIGINT | Yes | — | No | identity | — | Internal ID |
| public_id | UUID | — | — | No | — | `UNIQUE` | Public address ID |
| customer_id | BIGINT | — | `customer_profiles.id` | No | — | `ON DELETE CASCADE` | Owner |
| label | VARCHAR(40) | — | — | Yes | NULL | — | e.g. Home, Office |
| recipient_name | VARCHAR(80) | — | — | No | — | — | Who receives the parcel |
| phone | VARCHAR(20) | — | — | No | — | — | Delivery contact |
| line1 | VARCHAR(200) | — | — | No | — | — | House, street |
| line2 | VARCHAR(200) | — | — | Yes | NULL | — | Area, apartment |
| landmark | VARCHAR(120) | — | — | Yes | NULL | — | Nearby landmark |
| city | VARCHAR(80) | — | — | No | — | — | City |
| state | VARCHAR(80) | — | — | No | — | — | State |
| postal_code | VARCHAR(10) | — | — | No | — | `CHECK (postal_code ~ '^[0-9]{4,10}$')` | PIN code |
| country_code | CHAR(2) | — | — | No | `'IN'` | `CHECK (country_code = 'IN')` | MVP is India-only |
| address_type | VARCHAR(10) | — | — | No | `'HOME'` | `CHECK (address_type IN ('HOME','WORK','OTHER'))` | Category |
| is_default | BOOLEAN | — | — | No | `false` | — | Single default per customer |
| deleted_at | TIMESTAMPTZ | — | — | Yes | NULL | — | Soft delete |
| created_at | TIMESTAMPTZ | — | — | No | `now()` | — | Creation |
| updated_at | TIMESTAMPTZ | — | — | No | `now()` | — | Last update |

Indexes:

- `uq_customer_addresses_public_id (public_id)`
- `uq_customer_addresses_one_default UNIQUE (customer_id) WHERE is_default AND deleted_at IS NULL`
- `ix_customer_addresses_customer (customer_id, deleted_at)`

Business validations: at most 10 active addresses per customer `Proposed`; deleting the default promotes the most recently created remaining address within the same transaction.

## 5. Entity relationship diagram

```mermaid
erDiagram
    CUSTOMER_PROFILES ||--o{ CUSTOMER_ADDRESSES : "has"
    CUSTOMER_PROFILES {
        bigint id PK
        uuid public_id UK
        uuid auth_user_id UK
        varchar email
        varchar status
    }
    CUSTOMER_ADDRESSES {
        bigint id PK
        uuid public_id UK
        bigint customer_id FK
        varchar recipient_name
        varchar postal_code
        boolean is_default
        timestamptz deleted_at
    }
```

`auth_user_id` is a logical reference to `auth_db`; the diagram shows no cross-database line.

## 6. API documentation

Base path `/api/v1`. Endpoint count: **13** (9 customer, 2 admin, 2 internal).

### 6.1 Endpoint summary

| # | Method | Endpoint | Description | Auth | Authorization |
|---|---|---|---|---|---|
| 1 | GET | `/users/me` | Read own profile | Yes | Any authenticated |
| 2 | PUT | `/users/me` | Replace own profile | Yes | Any authenticated |
| 3 | PATCH | `/users/me` | Update selected profile fields | Yes | Any authenticated |
| 4 | GET | `/users/me/addresses` | List addresses | Yes | Owner |
| 5 | POST | `/users/me/addresses` | Add address | Yes | Owner |
| 6 | GET | `/users/me/addresses/{addressId}` | Read one address | Yes | Owner |
| 7 | PUT | `/users/me/addresses/{addressId}` | Update address | Yes | Owner |
| 8 | DELETE | `/users/me/addresses/{addressId}` | Soft-delete address | Yes | Owner |
| 9 | PUT | `/users/me/addresses/{addressId}/default` | Set default | Yes | Owner |
| 10 | GET | `/admin/customers` | Search customers | Yes | `customer.read` |
| 11 | GET | `/admin/customers/{customerId}` | Customer detail | Yes | `customer.read` |
| 12 | GET | `/internal/v1/users/{authUserId}` | Internal profile projection | Yes | Service allowlist |
| 13 | GET | `/internal/v1/users/{authUserId}/addresses/{addressId}` | Address for checkout | Yes | Order Service |

### 6.2 Create address

`POST /api/v1/users/me/addresses`

```json
{
  "label": "Home",
  "recipientName": "Priya Sharma",
  "phone": "+919876543210",
  "line1": "42, Rose Villa",
  "line2": "Indiranagar 2nd Stage",
  "landmark": "Near Metro Station",
  "city": "Bengaluru",
  "state": "Karnataka",
  "postalCode": "560038",
  "addressType": "HOME",
  "makeDefault": true
}
```

`201 Created`

```json
{
  "data": {
    "addressId": "c2f9a1b7-6d44-4e0a-9b3c-1a2b3c4d5e6f",
    "label": "Home",
    "recipientName": "Priya Sharma",
    "phone": "+919876543210",
    "line1": "42, Rose Villa",
    "line2": "Indiranagar 2nd Stage",
    "landmark": "Near Metro Station",
    "city": "Bengaluru",
    "state": "Karnataka",
    "postalCode": "560038",
    "countryCode": "IN",
    "addressType": "HOME",
    "isDefault": true,
    "createdAt": "2026-12-08T09:12:00Z"
  },
  "meta": { "correlationId": "..." }
}
```

Errors: `400 VALIDATION_ERROR`, `422 ADDRESS_LIMIT_REACHED`, `401 UNAUTHENTICATED`.

### 6.3 List addresses

`GET /api/v1/users/me/addresses?page=0&size=20`

```json
{
  "data": [
    {
      "addressId": "c2f9a1b7-6d44-4e0a-9b3c-1a2b3c4d5e6f",
      "label": "Home",
      "recipientName": "Priya Sharma",
      "city": "Bengaluru",
      "postalCode": "560038",
      "isDefault": true
    }
  ],
  "meta": { "correlationId": "...", "page": 0, "size": 20, "totalElements": 1, "totalPages": 1 }
}
```

Sorting: `createdAt` (default `desc`), `label`. Filters: none in the MVP.

### 6.4 Internal address for checkout

`GET /internal/v1/users/{authUserId}/addresses/{addressId}`

```json
{
  "data": {
    "addressId": "c2f9a1b7-6d44-4e0a-9b3c-1a2b3c4d5e6f",
    "recipientName": "Priya Sharma",
    "phone": "+919876543210",
    "line1": "42, Rose Villa",
    "line2": "Indiranagar 2nd Stage",
    "landmark": "Near Metro Station",
    "city": "Bengaluru",
    "state": "Karnataka",
    "postalCode": "560038",
    "countryCode": "IN"
  }
}
```

Rule: the `authUserId` must equal the `sub` of the forwarded token; otherwise `404`.

### 6.5 Admin customer search

`GET /api/v1/admin/customers?query=priya&page=0&size=20`

Returns profiles with masked phone in list view; detail view shows full contact data. Every response is audited with the calling admin's ID.

## 7. Kafka events

### 7.1 Produced

Topic `slicko.user.profile.v1`.

| Event | Trigger | Payload |
|---|---|---|
| `CUSTOMER_PROFILE_CREATED` | Profile created from `USER_REGISTERED` | `customerId, authUserId, email, firstName, lastName, createdAt` |

No other user events are published in the MVP. Profile edits are not broadcast; consumers that need fresh data call the internal endpoint.

### 7.2 Consumed

Topic `slicko.auth.user.v1`, group `user-service`.

| Event | Effect |
|---|---|
| `USER_REGISTERED` | Create profile |
| `USER_EMAIL_VERIFIED` | Set `email_verified = true` |

Failure handling: retry 5 times with exponential backoff, then DLT. Replay is safe because both handlers are idempotent (unique `auth_user_id`, boolean update).

## 8. Service communication

| Direction | Counterpart | Mechanism | Purpose | Failure |
|---|---|---|---|---|
| Inbound | Order | Internal address endpoint | Checkout address snapshot | Order aborts checkout |
| Inbound | Admin portal | Admin customer endpoints | Support and oversight | UI shows error |
| Outbound | None | — | This service calls nobody synchronously | — |
| Outbound | Notification | Event | Welcome/profile emails | Retried; not blocking |

User Service deliberately has no synchronous dependency, which makes profile reads and address edits resilient during partial outages.

## 9. Security

| Concern | Rule |
|---|---|
| Ownership | Every customer endpoint derives the profile from `sub`; a path or body ID is never trusted |
| Existence leaks | A resource the caller does not own returns `404`, not `403` |
| Admin scope | `customer.read` permission required; `SUPPORT` is read-only |
| Personal data in logs | Names, phone and address are masked or omitted |
| Address snapshot integrity | Order copies the address; later edits cannot alter an existing order |
| Internal endpoints | Caller allowlist plus token subject match |
| Audit | Admin reads and any profile suspension recorded with actor |

Data classification:

| Data | Class | Handling |
|---|---|---|
| Name, city | Personal | Visible to owner and permitted staff |
| Phone, full address | Sensitive personal | Masked in logs, never in events except the internal address response |
| Email | Personal | Copied from Auth; not re-editable here |

## 10. Business workflows and state transitions

### 10.1 Profile creation

```mermaid
sequenceDiagram
    autonumber
    participant A as Auth Service
    participant K as Kafka
    participant U as User Service
    participant D as user_db
    A->>K: USER_REGISTERED
    K->>U: deliver
    U->>D: insert processed_events
    U->>D: insert customer_profiles (auth_user_id unique)
    U->>D: outbox CUSTOMER_PROFILE_CREATED
    U-->>K: commit
```

### 10.2 Default address invariant

```mermaid
flowchart TD
    A["Address mutation"] --> B{"First active address?"}
    B -- Yes --> C["Set is_default = true"]
    B -- No --> D{"Requested makeDefault?"}
    D -- Yes --> E["Clear previous default, set new"]
    D -- No --> F["Keep current default"]
    C --> G["Commit transaction"]
    E --> G
    F --> G
    G --> H{"Deleted the default?"}
    H -- Yes --> I["Promote most recent remaining address"]
    H -- No --> J["Done"]
    I --> J
```

### 10.3 Failure behaviour

| Failure | Result |
|---|---|
| Profile event arrives before the user is queryable in Auth | Profile is still created; it does not depend on an Auth call |
| Duplicate `USER_REGISTERED` | Unique `auth_user_id` prevents a second profile; event marked processed |
| Concurrent profile edit | Optimistic lock conflict → `409`, client reloads |
| Address deleted while a checkout is in progress | Checkout already snapshotted the address; the order is unaffected |

## 11. Testing strategy

| Level | Cases |
|---|---|
| Unit | Address validation; default-address promotion; phone normalisation; postal code rules |
| Service | Profile creation idempotency; update with version conflict; delete default promotes next; address limit |
| Controller | All 13 endpoints, ownership failures returning `404`, admin permission failures |
| Repository | Partial unique index on default address; unique `auth_user_id`; soft-delete filter |
| Integration | Flyway from empty; event consumer creates exactly one profile from duplicate events |
| Security | Customer A cannot read or mutate customer B's profile or address; `SUPPORT` cannot write; internal endpoint rejects a mismatched subject |
| Negative | Ten-address limit; deleted address cannot be set default; invalid country code; blank recipient |
