# slicko-common — shared technical module

| | |
|---|---|
| Packaging | plain JAR (no application) |
| Base package | `com.slicko.common` |
| Depended on by | every business service and the gateway |
| Documentation | [system-architecture.md](../docs/slicko/01-ARCHITECTURE/system-architecture.md) |

**Purpose:** the small set of cross-cutting technical contracts that must be identical in every service. It is a library, not a service, and contains **no business logic**.

## What lives here

| Package | Contents |
|---|---|
| `error` | Standard error body (`ApiError`), success envelope (`ApiResponse`), error codes, exception types, `GlobalExceptionHandler`, `CorrelationIdFilter` |
| `event` | `EventEnvelope`, `Topics` (10 topic names), `EventTypes` (50 event types) |
| `security` | `SlickoJwtConverter` — maps `roles` and `permissions` claims to authorities |
| `config` | `SlickoCommonAutoConfiguration` — registers the filter, handler and Feign header forwarding |

## What must never live here

- Business entities or domain rules
- Service-specific DTOs
- Repositories or any database access
- Shared database access or cross-service transactions
- Business ownership logic

Services communicate through REST and Kafka contracts, not shared classes. Service boundaries stay independent.

## Configuration

Nothing to configure. It is registered through `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`, so services get the error handling and correlation filter by adding the dependency.

## Build

```bash
mvn -pl slicko-common clean install
```

## Changing it

Anything here is a shared contract change: announce it to the service owners and update
[api-contracts.md](../docs/slicko/04-INTEGRATION/api-contracts.md) or
[kafka-events.md](../docs/slicko/04-INTEGRATION/kafka-events.md) in the same change.
