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

## Status

Skeleton: build, configuration, schema and security are in place; business logic is not implemented.
