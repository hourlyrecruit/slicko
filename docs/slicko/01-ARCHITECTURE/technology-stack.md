# Technology Stack

**Purpose:** state the confirmed technology decisions, the recommended versions and libraries, and the technology questions that remain open.

**Related:** [system-architecture.md](system-architecture.md) · [../06-IMPLEMENTATION/development-phases.md](../06-IMPLEMENTATION/development-phases.md) · [../07-APPENDICES/pending-decisions.md](../07-APPENDICES/pending-decisions.md)

## Table of contents

1. [Confirmed stack](#1-confirmed-stack)
2. [Backend implementation stack](#2-backend-implementation-stack)
3. [Frontend implementation stack](#3-frontend-implementation-stack)
4. [Data and messaging](#4-data-and-messaging)
5. [Local development environment](#5-local-development-environment)
6. [Project structure](#6-project-structure)
7. [Unresolved technology decisions](#7-unresolved-technology-decisions)
8. [Deliberately excluded technology](#8-deliberately-excluded-technology)

---

## 1. Confirmed stack

| Layer | Technology | Label | Source |
|---|---|---|---|
| Frontend | Angular | `Confirmed` | SRC-A §1 |
| Backend language | Java | `Confirmed` | SRC-A §1 |
| Backend framework | Spring Boot | `Confirmed` | SRC-A §1 |
| Architecture | Microservices, one database per service | `Confirmed` | SRC-A §1, §4 |
| API Gateway | Spring Cloud Gateway | `Confirmed` | SRC-A §1, §5.1 |
| Messaging | Apache Kafka | `Confirmed` | SRC-A §1, §10 |
| Database | PostgreSQL | `Confirmed` | SRC-A §1, §8 |
| Cache | Redis where needed | `Confirmed` (scope), keys `Open – Proposed` | SRC-A §1, §4 |
| Migrations | Flyway | `Confirmed` | SRC-A §8 |
| Payment gateway | Razorpay | `Confirmed` as provider; account suitability `Pending Decision` | SRC-A §1, §5.9 |
| Local environment | Docker Compose | `Confirmed` for local only | SRC-A §1 |
| Media storage | Object storage referenced by key | `Confirmed` (provider `Pending Decision` PD-35) | SRC-A §4 |

Deployment and cloud infrastructure are excluded from this phase. Nothing in this package depends on a specific hosting platform.

## 2. Backend implementation stack

Versions below are `Proposed` for the foundation spike and must be recorded as ADR-007 (PD-44). Teams must not start Stage 1 on unrecorded versions.

| Concern | Recommended choice | Notes |
|---|---|---|
| JDK | Java 25 (LTS) | Records, sealed types, pattern matching used sparingly |
| Framework | Spring Boot 4.0.9 | Requires Java 17+ |
| Cloud | Spring Cloud 2025.1.4 | Gateway, OpenFeign, CircuitBreaker |
| Build | Maven, one `pom.xml` per service | Independent builds; no shared parent beyond a BOM `Proposed` |
| Web | `spring-boot-starter-web` | Servlet stack; blocking is adequate for MVP scale |
| Persistence | Spring Data JPA + Hibernate; `JdbcTemplate` for conditional stock SQL | Explicit native queries for `UPDATE ... WHERE available >= :qty` |
| Migrations | Flyway | `V1__init.sql` baseline per service; immutable after merge |
| Validation | Jakarta Bean Validation | Plus domain invariants in services |
| Security | Spring Security + `jjwt` (or Nimbus) for JWT | Services validate locally |
| Password hashing | BCrypt, strength 12 | Never reversible |
| Mapping | MapStruct | Compile-time DTO mapping |
| API docs | springdoc-openapi (OpenAPI 3) | Per service, published per release |
| Messaging | Spring for Apache Kafka | Manual acknowledgement for at-least-once plus dedup |
| Resilience | Resilience4j (circuit breaker, retry, time limiter) | Behaviour fixed by [service-communication.md](service-communication.md) |
| HTTP client | OpenFeign with timeouts configured | Or `RestClient`; must honour the timeout table |
| JSON | Jackson | ISO-8601 UTC dates, snake_case only where agreed |
| Logging | SLF4J + Logback, JSON encoder in shared config | MDC carries `correlationId`, `userId`, `service` |
| Testing | JUnit 5, Mockito, AssertJ, Spring Boot Test, Testcontainers (PostgreSQL, Kafka) | See [testing-strategy.md](../06-IMPLEMENTATION/testing-strategy.md) |
| API testing | MockMvc / WebTestClient, REST Assured where useful | Contract tests against OpenAPI |
| Scheduling | Spring `@Scheduled` for outbox relay, reservation expiry, webhook retry | Single-instance assumption in local; distributed lock `Proposed` for scale |
| Health/metrics | Spring Boot Actuator | `/actuator/health`, `/actuator/metrics` on a management port |

### 2.1 Shared technical contracts

SRC-A advises against a shared domain library. The following are shared as **conventions and small copy-paste utilities**, not as a shared domain model:

| Shared item | Form | Why |
|---|---|---|
| Error body shape | Convention + small `ApiError` class copied per service | Cannot vary between services |
| Correlation ID filter | Small filter copied per service | Uniform behaviour |
| Outbox helper | Copy per service | Avoids coupling release cycles |
| Event envelope | Contract document + JSON schema | Schema is the contract, not a jar |
| Money type | Convention: `long paise` + `String currency` | No shared value object |
| Permission names | Central list in [auth-service.md](../02-SERVICE-DOCUMENTATION/auth-service.md) | Single naming source, referenced not imported |

## 3. Frontend implementation stack

| Concern | Recommended choice | Notes |
|---|---|---|
| Framework | Angular (current stable at project start) | Version recorded in ADR at Stage 1 |
| Language | TypeScript, strict mode | No `any` in feature code |
| Structure | Standalone components, feature folders | Matches SRC-A §13.2 |
| Routing | Angular Router with lazy-loaded feature routes | Role guards per portal |
| State | Signals for local state; a light service-layer store for cart and session | No global store framework unless a need appears `Proposed` |
| HTTP | `HttpClient` with functional interceptors: auth token, correlation ID, error normalisation, retry for idempotent GETs | |
| Forms | Reactive forms with typed form groups | Validation mirrors API rules |
| Styling | Component-scoped CSS with a shared design-token layer | Visual design `UI Design Pending` |
| Testing | Jasmine/Karma or Jest for units; Playwright for E2E `Proposed` | See testing strategy |
| Accessibility | Semantic HTML, focus management, labelled controls | Required for checkout and forms |
| i18n | English only in the MVP | `Not in MVP Scope` for other locales |

Portal packaging (one workspace vs three applications) is `Pending Decision` PD-31; the default assumption in these documents is one workspace with three applications sharing `core/` and `shared/`.

## 4. Data and messaging

| Concern | Choice | Rules |
|---|---|---|
| Database engine | PostgreSQL (single version across services, recorded at Stage 1) | Extensions limited to `pgcrypto` (UUID) and `pg_trgm` (search) `Proposed` |
| Schema per service | Dedicated database, dedicated user | No cross-database grants |
| ID strategy | `BIGINT GENERATED BY DEFAULT AS IDENTITY` internally, `UUID` public identifiers | Never expose internal IDs |
| Money | `BIGINT` paise + `CHAR(3)` currency | No floating point anywhere |
| Time | `TIMESTAMPTZ`, UTC | Convert only at display |
| Concurrency | `version` column with optimistic locking; conditional SQL for stock | Never read-modify-write stock |
| Kafka | One topic per producing aggregate, versioned suffix | `slicko.<domain>.<aggregate>.v1` |
| Delivery | At-least-once with consumer deduplication | Exactly-once effects, not exactly-once delivery |
| Retry | `<topic>.retry` with bounded attempts, then `<topic>.dlt` | Headers carry attempt count and failure reason |
| Outbox | Table in the producing service, relayed after commit | No event published inside a business transaction without an outbox row |

## 5. Local development environment

`Confirmed` as Docker Compose; composition is `Proposed`.

| Component | Local form | Notes |
|---|---|---|
| PostgreSQL | One container per service database, or one container with eleven databases | Separate databases either way; no shared tables |
| Kafka | Single-broker KRaft container with topic bootstrap | Topics created by script on startup |
| Redis | Single container | Cache and rate limiting |
| Object storage | S3-compatible local container | Provider-neutral client configuration |
| Gateway | `api-gateway` on 8080 | Only public port |
| Services | One process per service on 8081–8091 | Ports are a convenience, not a contract |
| Mail | Local SMTP sink container | Notification service points at it in local |
| Seed data | SQL or Flyway repeatable scripts per environment | Category tree, attributes, commission rules must be approved (PD-43) |

## 6. Project structure

SRC-A recommends a monorepo with independent Maven projects and a separate Angular workspace.

```text
slicko/
├── README.md
├── docs/slicko/                  # this documentation package
├── frontend/                     # Angular workspace (three applications)
├── backend/
│   ├── api-gateway/
│   ├── auth-service/
│   ├── user-service/
│   ├── seller-service/
│   ├── catalog-service/
│   ├── inventory-service/
│   ├── cart-service/
│   ├── order-service/
│   ├── payment-service/
│   ├── commission-service/
│   ├── shipping-service/
│   └── notification-service/
├── contracts/
│   ├── openapi/
│   ├── events/
│   └── common-error-model/
├── infrastructure/local-dev/
└── scripts/
```

This documentation package lives under `docs/slicko/`. No application source exists yet; creating it is Stage 0–1 work, not part of this package.

## 7. Unresolved technology decisions

| ID | Question | Current assumption | Status |
|---|---|---|---|
| PD-44 | Exact Java, Spring Boot and Spring Cloud versions | Java 25, Boot 4.0.9, Cloud 2025.1.4 | `Open – Proposed` |
| PD-31 | One Angular workspace or three applications | One workspace, three applications | `Open – Proposed` |
| PD-34 | Whether a config server and service registry are used | Netflix Eureka registry (`slicko-eureka`, port 8761); no config server; gateway routes use `lb://SERVICE-ID` | `Confirmed` |
| PD-35 | Object storage provider | Provider-neutral S3-compatible client | `Pending Decision` |
| PD-36 | Search: PostgreSQL vs dedicated engine | PostgreSQL full-text + trigram | `Open – Proposed` |
| PD-37 | Redis cache keys and TTLs | Short TTL catalogue hints only | `Open – Proposed` |
| PD-38 | Gateway rate-limit values | 100/min anonymous, 300/min authenticated, 10/min auth endpoints | `Open – Proposed` |
| PD-39 | Observability backend | Structured logs + metrics endpoints only | `Open – Proposed` |
| PD-27 | Transactional email provider | Port abstraction, provider open | `Pending Decision` |
| PD-15 | Razorpay account and product suitability for marketplace collection | Standard orders + refunds | `Pending Decision` |

## 8. Deliberately excluded technology

| Technology | Why excluded |
|---|---|
| Kubernetes, Helm, Terraform, cloud IaC | Deployment planning is out of scope for this phase |
| Service mesh | Not needed to define or implement MVP contracts |
| Dedicated search cluster | PostgreSQL search is sufficient for MVP volume (PD-36) |
| Distributed transaction coordinator (XA/2PC) | Replaced by saga and compensation |
| GraphQL | REST is the confirmed contract style |
| Native mobile clients | Excluded by SRC-A §2.2 |
| Multi-currency pricing | Excluded; schema keeps a currency column for the future |
| Event sourcing as the system of record | Outbox plus state tables; not full event sourcing |
| Server-side rendering for the storefront | Not required; `Proposed` client-side rendering |
| SMS and push notification providers | Email only in MVP (PD-28) |
