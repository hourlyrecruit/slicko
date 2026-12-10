# slicko-user — User Management

| | |
|---|---|
| Port | 8082 |
| Database | `user_db` (PostgreSQL, owned only by this service) |
| Base package | `com.slicko.user` |
| Compose service | `user-service` |
| Depends on | Auth (identity), Shipping (serviceability) `Proposed` |
| Documentation | [user-service.md](../docs/slicko/02-SERVICE-DOCUMENTATION/user-service.md) |

**Purpose:** customer profile and address book. Holds no credentials and no order data.

## Responsibilities

- Create the profile when an identity is registered
- Maintain profile details
- Manage delivery addresses and enforce a single default address
- Serve address data to checkout

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `SERVER_PORT` | `8082` | HTTP port |
| `DB_HOST` / `DB_PORT` | `localhost` / `5432` | PostgreSQL location |
| `DB_USER` / `DB_PASSWORD` | — | Database credentials, from the environment only |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | Kafka bootstrap servers |
| `JWKS_URI` | `http://localhost:8081/.well-known/jwks.json` | Token validation keys |
| `SWAGGER_ENABLED` | `true` | OpenAPI document and Swagger UI |

The schema is owned by Flyway (`src/main/resources/db/migration`). `ddl-auto` is `validate`, so JPA entities must match the migrations exactly.

## Kafka

**Produces:** `CUSTOMER_PROFILE_CREATED`

**Consumes:** `USER_REGISTERED`

## Build and run

```bash
mvn -pl slicko-user -am clean package
mvn -pl slicko-user spring-boot:run
java -jar slicko-user/target/*.jar
docker compose --profile kafka --profile core up -d user-service
```

Tests: `mvn -pl slicko-user -am test`

## Status

Implemented: profile read and update, address book with one default address, admin customer list and detail,
internal profile and address lookups, the `USER_REGISTERED` consumer with deduplication, and the transactional outbox.

`UserIntegrationTest` covers profile, addresses, ownership and admin permissions over HTTP with a mocked JWT
against PostgreSQL in Testcontainers. `UserKafkaIntegrationTest` covers profile creation from `USER_REGISTERED`.
