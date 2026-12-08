# slicko-notification — Notification Management

| | |
|---|---|
| Port | 8091 |
| Database | `notification_db` (PostgreSQL, owned only by this service) |
| Base package | `com.slicko.notification` |
| Compose service | `notification-service` |
| Depends on | Email provider, Kafka |
| Documentation | [notification-service.md](../docs/slicko/02-SERVICE-DOCUMENTATION/notification-service.md) |

**Purpose:** transactional email driven by domain events. Holds templates, delivery attempts and per-user preferences; owns no business state.

## Responsibilities

- Maintain notification templates with versions
- Consume domain events and resolve the recipient
- Render and send email with bounded retries
- Record every delivery attempt and permanently-failed notification
- Respect preferences for non-essential messages (transactional mail cannot be disabled)

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `SERVER_PORT` | `8091` | HTTP port |
| `DB_HOST` / `DB_PORT` | `localhost` / `5432` | PostgreSQL location |
| `DB_USER` / `DB_PASSWORD` | — | Database credentials, from the environment only |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | Kafka bootstrap servers |
| `JWKS_URI` | `http://localhost:8081/.well-known/jwks.json` | Token validation keys |
| `SES_FROM_ADDRESS` | — | Sender address for transactional email |
| `SWAGGER_ENABLED` | `true` | OpenAPI document and Swagger UI |

The schema is owned by Flyway (`src/main/resources/db/migration`). `ddl-auto` is `validate`, so JPA entities must match the migrations exactly.

## Kafka

**Produces:** `NOTIFICATION_PERMANENTLY_FAILED`

**Consumes:** account, seller, order, payment and shipping events (see the service documentation)

## Build and run

```bash
mvn -pl slicko-notification -am clean package
mvn -pl slicko-notification spring-boot:run
java -jar slicko-notification/target/*.jar
docker compose --profile kafka --profile core up -d notification-service
```

Tests: `mvn -pl slicko-notification -am test`

## Status

Skeleton: build, configuration, schema and security are in place; business logic is not implemented.
