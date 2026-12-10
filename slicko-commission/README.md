# slicko-commission — Commission Management

| | |
|---|---|
| Port | 8089 |
| Database | `commission_db` (PostgreSQL, owned only by this service) |
| Base package | `com.slicko.commission` |
| Compose service | `commission-service` |
| Depends on | Order (seller order facts), Seller (payee) |
| Documentation | [commission-service.md](../docs/slicko/02-SERVICE-DOCUMENTATION/commission-service.md) |

**Purpose:** commission rules, the seller earnings ledger and manual settlements. The platform collects payment and pays sellers out of band; there is no automated payout.

## Responsibilities

- Maintain commission rules with effective dates and precedence
- Calculate commission once per seller order, storing the rule snapshot
- Post `SALE` and `COMMISSION` entries to the seller ledger
- Make earnings eligible after delivery
- Reverse commission on refunds and cancellations
- Build, review, approve and record settlements with a payment reference

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `SERVER_PORT` | `8089` | HTTP port |
| `DB_HOST` / `DB_PORT` | `localhost` / `5432` | PostgreSQL location |
| `DB_USER` / `DB_PASSWORD` | — | Database credentials, from the environment only |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | Kafka bootstrap servers |
| `JWKS_URI` | `http://localhost:8081/.well-known/jwks.json` | Token validation keys |
| `SWAGGER_ENABLED` | `true` | OpenAPI document and Swagger UI |

The schema is owned by Flyway (`src/main/resources/db/migration`): `commission_rules`, `seller_commissions`, `seller_earnings`, `settlements`, `settlement_items`, `commission_adjustments`, plus the technical tables.

## Kafka

**Produces:** `COMMISSION_CALCULATED`, `COMMISSION_ADJUSTED`, `SETTLEMENT_CREATED`, `SETTLEMENT_PAID`

**Consumes:** `SELLER_ORDER_CONFIRMED`, `ORDER_DELIVERED`, `REFUND_COMPLETED`, `ORDER_CANCELLED`

## Build and run

```bash
mvn -pl slicko-commission -am clean package
mvn -pl slicko-commission spring-boot:run
java -jar slicko-commission/target/*.jar
docker compose --profile kafka --profile core up -d commission-service
```

Tests: `mvn -pl slicko-commission -am test`

## Status

REST API, Kafka consumers and outbox relay are implemented. See [SWAGGER-TESTING.md](SWAGGER-TESTING.md).
