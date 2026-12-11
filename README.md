# SLICKO — Multi-Vendor B2C Marketplace

Eleven Spring Boot microservices behind a single API Gateway, an Angular front end, Kafka for asynchronous
communication, and one PostgreSQL database per service.

All eleven business services are implemented, from **auth** to **notification**. Each service has its own
Flyway schema, REST API and tests. Payment can run against Razorpay sandbox keys or a local stub mode.
The gateway, Eureka and the local Docker stack are also in place. See [`docs/slicko/`](docs/slicko/README.md)
for the specifications.

---

## 1. Business model

| Aspect | Decision |
|---|---|
| Model | Multi-vendor B2C marketplace |
| Sellers | Apply, then must be **approved by an admin** before selling anything |
| Payment | The **platform collects** the customer payment; sellers are paid by settlement |
| Fulfilment | Hybrid per seller order: `SELLER_FULFILLED` or `PLATFORM_ARRANGED` |
| Commission | Separate service; calculated once per seller order, reversed on refund |
| Settlement | Manual: the system records and reviews, a human transfers and records the reference |
| Cash on Delivery | **Disabled** — not offered, not modelled, no configuration for it |
| Currency | INR, stored as integer paise |

## 2. Technology stack

| Layer | Technology |
|---|---|
| Front end | Angular + TypeScript (not yet present in this repository) |
| Back end | Java 25, Spring Boot 4.0.9 |
| Cloud | Spring Cloud 2025.1.4 (Gateway, OpenFeign, CircuitBreaker, Netflix Eureka) |
| Gateway | Spring Cloud Gateway (WebFlux) |
| Messaging | Apache Kafka (KRaft locally) |
| Database | PostgreSQL 17, one database per service |
| Migrations | Flyway (`ddl-auto: validate`) |
| Cache / limits | Redis |
| Payments | Razorpay |
| API docs | springdoc OpenAPI |
| Local stack | Docker Compose |

## 3. The eleven business microservices

| # | Service | Module | Port | Database |
|---|---|---|---|---|
| 1 | Authentication & Identity | `slicko-auth` | 8081 | `auth_db` |
| 2 | User Management | `slicko-user` | 8082 | `user_db` |
| 3 | Seller Management | `slicko-seller` | 8083 | `seller_db` |
| 4 | Product Catalog | `slicko-catalog` | 8084 | `catalog_db` |
| 5 | Inventory Management | `slicko-inventory` | 8085 | `inventory_db` |
| 6 | Cart & Wishlist | `slicko-cart` | 8086 | `cart_db` |
| 7 | Order Management | `slicko-order` | 8087 | `order_db` |
| 8 | Payment Management | `slicko-payment` | 8088 | `payment_db` |
| 9 | Commission Management | `slicko-commission` | 8089 | `commission_db` |
| 10 | Shipping & Delivery | `slicko-shipping` | 8090 | `shipping_db` |
| 11 | Notification Management | `slicko-notification` | 8091 | `notification_db` |

### API Gateway — separate infrastructure component

`slicko-gateway` (port 8080) is the only public entry point. It is **not** a business microservice:
it holds no data, owns no business rules, and is not counted among the eleven above.

### Shared technical module

`slicko-common` is a library, not a service: error body, correlation filter, event envelope,
topic and event-type names, JWT converter. No entities, no DTOs, no repositories, no business logic.

### Service registry

`slicko-eureka` (port 8761) is infrastructure, like the gateway: it holds no data and no business
rules. Every service registers there, and the gateway routes to `lb://<service-name>`. Start it first.

### Not part of this architecture

There is no AI, promotion, reporting or review service. Those are out of MVP scope and must not be added.

## 4. Repository layout

```text
slicko/
├── init/                     # PostgreSQL bootstrap: one database per service
├── monitoring/               # optional Prometheus / Grafana / Jaeger profile
│
├── slicko-eureka/            # service registry (infrastructure, port 8761)
├── slicko-gateway/           # API Gateway (infrastructure, port 8080)
├── slicko-auth/              # 8081
├── slicko-user/              # 8082
├── slicko-seller/            # 8083
├── slicko-catalog/           # 8084
├── slicko-inventory/         # 8085
├── slicko-cart/              # 8086
├── slicko-order/             # 8087
├── slicko-payment/           # 8088
├── slicko-commission/        # 8089
├── slicko-shipping/          # 8090
├── slicko-notification/      # 8091
│
├── slicko-common/            # shared technical library
│
├── docs/slicko/              # architecture, services, database, integration, frontend
├── pom.xml                   # Maven aggregator
├── docker-compose.yml
├── .env.example
├── .editorconfig             # editor settings
├── .dockerignore
├── .gitignore
├── RUN-IN-INTELLIJ.md        # step-by-step IntelliJ setup
└── README.md
```

Every service follows the same internal layout:

```text
src/main/java/com/slicko/<service>/
  config/  controller/  service/  domain/  repository/  dto/  client/
  messaging/producer/  messaging/consumer/  exception/  scheduler/
src/main/resources/
  application.yml  db/migration/V1__init.sql
src/test/java/com/slicko/<service>/
```

## 5. Prerequisites

| Tool | Version | Check |
|---|---|---|
| JDK | 25 (LTS) | `java -version` |
| Maven | 3.9+ | `mvn -v` |
| Docker + Compose | current | `docker compose version` |
| Node.js | 20+ (front end only) | `node -v` |

`JAVA_HOME` must point at a JDK 25 installation. The build targets Java 25, and the Docker images use `eclipse-temurin:25`.

Check it before you build. If `mvn -v` shows an older JDK, point `JAVA_HOME` at JDK 25:

```bash
export JAVA_HOME="C:/Users/jiten/.jdks/temurin-25"   # Bash (Git Bash)
```

In PowerShell, run `$env:JAVA_HOME="C:\Users\jiten\.jdks\temurin-25"` instead. Adjust the path to your JDK 25 folder.

Without this, the build fails with `release version 25 not supported`.

## 6. Build

### The whole platform

```bash
mvn clean verify
```

### A single service (and the modules it needs)

```bash
mvn -pl slicko-order -am clean package
```

### Validate only (fast, no compilation)

```bash
mvn validate
```

Each service is independently buildable; nothing depends on another service's code. Only `slicko-common` is shared.

## 7. Run

### Local infrastructure

```bash
cp .env.example .env          # then edit the values you need
# if a local PostgreSQL already owns 5432, set DB_PORT=5433 and DB_HOST_PORT=5433 in .env
docker compose up -d          # PostgreSQL (11 databases) + Redis
docker compose --profile kafka up -d   # + Kafka, topics, kafka-ui on :8095
```

### One service from the IDE or terminal

```bash
mvn -pl slicko-auth spring-boot:run
# or
java -jar slicko-auth/target/slicko-auth-0.1.0-SNAPSHOT.jar
```

### Local settings

Every service reads the repo `.env` on start. The import is optional, so Docker is not affected.
Keep `DB_PORT` equal to `DB_HOST_PORT`. `.env.example` uses `5432`. If a local PostgreSQL already owns `5432`, set both to `5433` before you start Docker.

`java -jar` must run in UTC, because PostgreSQL 17 rejects the zone name `Asia/Calcutta`:
`JAVA_TOOL_OPTIONS="-Duser.timezone=UTC" java -jar ...`. `mvn spring-boot:run` sets this itself.

Step by step in IntelliJ: [RUN-IN-INTELLIJ.md](RUN-IN-INTELLIJ.md).

Start order: `eureka` → `auth` → `user` → `seller` → `catalog` → `inventory` → `cart` → `order` → `payment` → `commission` → `shipping` → `notification` → `gateway`.

### The whole backend in Docker

```bash
docker compose --profile kafka --profile core up -d --build
docker compose --profile monitoring up -d      # optional: Prometheus, Grafana, Jaeger
```

Health check for any service: `curl http://localhost:8081/actuator/health`.
All traffic should go through the gateway on `http://localhost:8080`.

## 8. Front end

The Angular portals are **not yet in this repository**. When they are added, they will live in a single
Angular workspace with three applications (customer, seller, admin) and call the gateway only:

```bash
cd frontend
npm install
npm start          # customer portal
npm run start:seller
npm run start:admin
```

Ports and proxy configuration are recorded as PD-31 until the workspace exists.

## 9. Database configuration

| Setting | Default | Notes |
|---|---|---|
| `DB_HOST` / `DB_PORT` | `localhost` / `5432` | `postgres` inside Docker |
| `DB_USER` / `DB_PASSWORD` | `postgres` / from `.env` | Never commit real credentials |
| `DB_POOL_SIZE` | `10` | Per service |

- One database per service, created by [`init/01-create-databases.sql`](init/01-create-databases.sql).
- Each service owns its schema through Flyway; `ddl-auto` is `validate`, so entities must match migrations.
- No cross-service database access and no cross-database foreign keys. External IDs are plain columns.

## 10. Kafka configuration

| Setting | Default |
|---|---|
| `KAFKA_BOOTSTRAP` | `localhost:9092` (`kafka:29092` inside Docker) |
| Topics | `slicko.<domain>.<aggregate>.v1`, plus `.retry` and `.dlt` |
| Consumer group | `<service>-service` |

Ten topics are created by `kafka-init`; the cart publishes nothing. Producers write to a transactional
outbox and a relay publishes after commit; consumers deduplicate through `processed_events` and use manual
acknowledgement. Topic and event names are constants in `slicko-common`.

## 11. Environment variables

Copy [`.env.example`](.env.example) to `.env` (git-ignored). The template covers datastores, the JWKS URI,
Razorpay, internal service authentication, and storage/email. Secrets belong in a managed secret store in any deployed environment.

`INTERNAL_SERVICE_TOKEN` is required for service-to-service calls. Set the same random value (32+ characters)
on every service, for example with `openssl rand -hex 32`. If the value is missing or short, internal calls
fail with 401. In Docker, `.env` supplies one value and `docker-compose.yml` passes it to all 11 business services.

## 12. Local development workflow

1. `docker compose up -d` and `docker compose --profile kafka up -d`.
2. Build once with JDK 25: `mvn clean install -DskipTests` (so `slicko-common` is in the local repository). See [Build](#6-build) if `mvn -v` shows an older JDK.
3. Run the service you are working on from the IDE; it connects to the Docker infrastructure.
4. Run tests with `mvn -pl <module> -am test`.
5. Before pushing: `mvn clean verify`.

## 13. Documentation

| Document | Contents |
|---|---|
| [docs/slicko/README.md](docs/slicko/README.md) | Documentation index and conventions |
| [00-MASTER-PROJECT-DOCUMENT.md](docs/slicko/00-MASTER-PROJECT-DOCUMENT.md) | Whole-project reference |
| [01-ARCHITECTURE/](docs/slicko/01-ARCHITECTURE/system-architecture.md) | Architecture, services, communication, stack, gateway |
| [02-SERVICE-DOCUMENTATION/](docs/slicko/02-SERVICE-DOCUMENTATION/auth-service.md) | One document per service: requirements, schema, APIs, events, tests |
| [03-DATABASE-DESIGN/](docs/slicko/03-DATABASE-DESIGN/database-overview.md) | Database standards, ownership, ER diagrams |
| [04-INTEGRATION/](docs/slicko/04-INTEGRATION/api-contracts.md) | API standards, event catalogue, workflows |
| [05-FRONTEND/](docs/slicko/05-FRONTEND/customer-portal.md) | Customer, seller and admin portals |
| [06-IMPLEMENTATION/](docs/slicko/06-IMPLEMENTATION/development-phases.md) | Phases, responsibilities, testing |
| [07-APPENDICES/](docs/slicko/07-APPENDICES/pending-decisions.md) | Traceability and open decisions |

## 14. Non-negotiable constraints

- Exactly **eleven** business microservices; the gateway is infrastructure.
- Seller approval is required before any selling.
- The platform collects payment; **Cash on Delivery does not exist**.
- Hybrid shipping is supported per seller order.
- Each service owns its database; no shared tables, no cross-database foreign keys.
- Kafka only for asynchronous communication; no synchronous chains without a timeout and a fallback.
- `customerId` and `sellerId` come from the token, never from a request body.

## 15. Status

Implemented: all eleven business services (`slicko-auth`, `slicko-user`, `slicko-seller`, `slicko-catalog`,
`slicko-inventory`, `slicko-cart`, `slicko-order`, `slicko-payment`, `slicko-commission`, `slicko-shipping`,
`slicko-notification`), plus the gateway, Eureka and the local Docker stack. Each service has its own Flyway
schema, REST API and tests.

Payment runs against Razorpay sandbox keys, or in local stub mode with `PAYMENT_GATEWAY_MODE=stub`.
Angular portals and deployment are not part of this stage.
