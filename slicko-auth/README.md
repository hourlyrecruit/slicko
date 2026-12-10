# slicko-auth — Authentication & Identity

| | |
|---|---|
| Port | 8081 |
| Database | `auth_db` (PostgreSQL, owned only by this service) |
| Base package | `com.slicko.auth` |
| Compose service | `auth-service` |
| Depends on | Seller (approval state), Kafka, Redis |
| Documentation | [auth-service.md](../docs/slicko/02-SERVICE-DOCUMENTATION/auth-service.md) |

**Purpose:** credentials, login identity, roles and permissions. Issues and rotates JWTs; every other service validates them against the published JWKS.

## Responsibilities

- Register, verify and authenticate accounts
- Issue, rotate and revoke access and refresh tokens
- Maintain the role and permission catalogue
- Grant the `SELLER` role from seller approval events, and revoke it on suspension
- Publish identity events for downstream services

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `SERVER_PORT` | `8081` | HTTP port |
| `DB_HOST` / `DB_PORT` | `localhost` / `5432` | PostgreSQL location |
| `DB_USER` / `DB_PASSWORD` | — | Database credentials, from the environment only |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | Kafka bootstrap servers |
| `REDIS_HOST` / `REDIS_PORT` | `localhost` / `6379` | Lockout counters and token denylist |
| `JWKS_URI` | `http://localhost:8081/.well-known/jwks.json` | Key set this service publishes |
| `SWAGGER_ENABLED` | `true` | OpenAPI document and Swagger UI |

The schema is owned by Flyway (`src/main/resources/db/migration`). `ddl-auto` is `validate`, so JPA entities must match the migrations exactly.

## Kafka

**Produces:** `USER_REGISTERED`, `USER_EMAIL_VERIFIED`, `PASSWORD_RESET_COMPLETED`, `ACCOUNT_LOCKED`, `USER_ROLE_CHANGED`

**Consumes:** `SELLER_APPROVED`, `SELLER_SUSPENDED`, `SELLER_REINSTATED`, `SELLER_DEACTIVATED`

## Build and run

```bash
mvn -pl slicko-auth -am clean package
mvn -pl slicko-auth spring-boot:run
java -jar slicko-auth/target/*.jar
docker compose --profile kafka --profile core up -d auth-service
```

Tests: `mvn -pl slicko-auth -am test`

## Status

Implemented: registration, login, refresh rotation/reuse detection, logout, password reset/change, email verification, role administration, internal identity endpoints, JWT RS256 + JWKS, seller role projection via Kafka, and transactional outbox. Kafka/Redis are optional at runtime for local dev.
