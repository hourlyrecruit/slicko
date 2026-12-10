# slicko-seller — Seller Management

| | |
|---|---|
| Port | 8083 |
| Database | `seller_db` (PostgreSQL, owned only by this service) |
| Base package | `com.slicko.seller` |
| Compose service | `seller-service` |
| Depends on | Auth (applicant identity), object storage for documents |
| Documentation | [seller-service.md](../docs/slicko/02-SERVICE-DOCUMENTATION/seller-service.md) |

**Purpose:** seller onboarding and eligibility. An admin must approve a seller before any selling is possible; suspension removes the ability immediately.

## Responsibilities

- Accept and track seller applications
- Record business details and document metadata
- Admin approval, rejection, suspension, reinstatement and deactivation
- Publish every status change for downstream services
- Answer eligibility checks from Catalog, Inventory, Order, Payment and Shipping

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `SERVER_PORT` | `8083` | HTTP port |
| `DB_HOST` / `DB_PORT` | `localhost` / `5432` | PostgreSQL location |
| `DB_USER` / `DB_PASSWORD` | — | Database credentials, from the environment only |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | Kafka bootstrap servers |
| `JWKS_URI` | `http://localhost:8081/.well-known/jwks.json` | Token validation keys |
| `S3_BUCKET_SELLER_DOCUMENTS` | — | Object storage for seller documents |
| `SWAGGER_ENABLED` | `true` | OpenAPI document and Swagger UI |

The schema is owned by Flyway (`src/main/resources/db/migration`): `sellers`, `seller_applications`, `seller_documents`, `seller_status_history`, plus the technical tables.

## Kafka

**Produces:** `SELLER_APPLICATION_SUBMITTED`, `SELLER_APPROVED`, `SELLER_REJECTED`, `SELLER_SUSPENDED`, `SELLER_REINSTATED`, `SELLER_DEACTIVATED`

**Consumes:** none in the MVP

## Build and run

```bash
mvn -pl slicko-seller -am clean package
mvn -pl slicko-seller spring-boot:run
java -jar slicko-seller/target/*.jar
docker compose --profile kafka --profile core up -d seller-service
```

Tests: `mvn -pl slicko-seller -am test`

## Implemented

All 21 documented endpoints (`/api/v1/sellers/**`, `/api/v1/admin/sellers/**`, `/internal/v1/sellers/**`):
apply, withdraw, own profile read/update, document metadata add/list/remove, admin listing, detail,
history, documents, document review and signed URL, approve, reject, suspend, reinstate, deactivate,
and the three eligibility lookups. Every status change writes `seller_status_history` and an outbox row
in the same transaction; `OutboxRelay` publishes them to `slicko.seller.seller.v1`.

Extra configuration keys: `AUTH_URL` (best-effort role revoke on suspension), `SELLER_DOCS_BASE_URL`
and `SELLER_DOCS_URL_TTL_SECONDS` (signed document URL), `SELLER_ALLOWED_CALLERS` (internal allowlist),
`OUTBOX_RELAY_INTERVAL_MS`.

The migration `V2__country_code_varchar.sql` changes `sellers.country_code` from `CHAR(2)` to `VARCHAR(2)`
to match the entity mapping used by `ddl-auto: validate`.

## Status

Business logic implemented and compiling. `SellerFlowIntegrationTest` runs the core flows (apply, reject,
withdraw, approve, suspend, reinstate, document review, eligibility) over HTTP with a mocked JWT against
PostgreSQL in Testcontainers. Kafka is not started in those tests: they assert the outbox row instead.
A run against a live Auth service and a real broker is still not done.
