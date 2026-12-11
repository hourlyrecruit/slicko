# Run SLICKO in IntelliJ IDEA

This guide starts the infrastructure in Docker and the services in IntelliJ IDEA.

## 1. Before you start

- JDK 25 and Maven 3.9+ are installed.
- Docker Desktop is running.
- The repo has a `.env` file. It sets the database password (`postgres`) and `DB_PORT=5433`, because a local PostgreSQL service already uses `5432`. If the file is missing, copy `.env.example` to `.env`, then set `DB_PORT=5433` and `DB_HOST_PORT=5433` in `.env`.
- Set `INTERNAL_SERVICE_TOKEN` in `.env` to one random value of 32+ characters (for example `openssl rand -hex 32`). Every service reads the same `.env`, so every service gets the same value. If the value is missing or short, service-to-service calls on `/internal/**` fail with 401.

Make Maven use JDK 25, then build once so `slicko-common` is in the local Maven repository:

```bash
export JAVA_HOME="C:/Users/jiten/.jdks/temurin-25"
mvn -B -DskipTests install
```

In PowerShell, set it with `$env:JAVA_HOME="C:\Users\jiten\.jdks\temurin-25"` before you run Maven.

Without this `JAVA_HOME`, Maven uses Java 21 and the build fails with `release version 25 not supported`.

## 2. Start the infrastructure

Run in a terminal at the repo root:

```bash
docker compose up -d                    # PostgreSQL + Redis
docker compose --profile kafka up -d    # + Kafka and kafka-ui on :8095
```

`docker ps` must show `slicko-postgres-1` as `(healthy)`.

## 3. Open the project

1. **File > Open**, select `D:\Office Projects\slicko\pom.xml`, then **Open as Project**.
2. Wait for the Maven import. The Maven panel shows the root project and 14 modules.
3. **File > Project Structure > Project**: set **SDK** and **Language level** to `25`.

JDK 25 is installed at `C:\Users\jiten\.jdks\temurin-25`. If it is not in the list, add it with **Add SDK > JDK** and select that folder.

## 4. Create a run configuration

1. **Run > Edit Configurations > + > Application**.
2. Set **Name** `eureka`, **Module** `slicko-eureka`, **Main class** `com.slicko.eureka.EurekaServerApplication`, **VM options** `-Duser.timezone=UTC -Xmx256m`.
3. Click **OK**.

Keep **Working directory** empty. IntelliJ then uses the module folder, and the service finds `.env` in the parent folder.

Set the VM options `-Duser.timezone=UTC -Xmx384m` on every service that uses PostgreSQL. Without `-Duser.timezone=UTC`, PostgreSQL fails with `invalid value for parameter "TimeZone": "Asia/Calcutta"`.

## 5. Start the services

Start Eureka first and wait for `Started EurekaServerApplication`. Then add a configuration for each service you need, with `-Duser.timezone=UTC -Xmx384m` as the VM options.

| Name | Module | Main class | Port |
|---|---|---|---|
| `eureka` | `slicko-eureka` | `com.slicko.eureka.EurekaServerApplication` | 8761 |
| `auth` | `slicko-auth` | `com.slicko.auth.AuthApplication` | 8081 |
| `user` | `slicko-user` | `com.slicko.user.UserApplication` | 8082 |
| `seller` | `slicko-seller` | `com.slicko.seller.SellerApplication` | 8083 |
| `catalog` | `slicko-catalog` | `com.slicko.catalog.CatalogApplication` | 8084 |
| `inventory` | `slicko-inventory` | `com.slicko.inventory.InventoryApplication` | 8085 |
| `cart` | `slicko-cart` | `com.slicko.cart.CartApplication` | 8086 |
| `order` | `slicko-order` | `com.slicko.order.OrderApplication` | 8087 |
| `payment` | `slicko-payment` | `com.slicko.payment.PaymentApplication` | 8088 |
| `commission` | `slicko-commission` | `com.slicko.commission.CommissionApplication` | 8089 |
| `shipping` | `slicko-shipping` | `com.slicko.shipping.ShippingApplication` | 8090 |
| `notification` | `slicko-notification` | `com.slicko.notification.NotificationApplication` | 8091 |
| `gateway` | `slicko-gateway` | `com.slicko.gateway.GatewayApplication` | 8080 |

Start `eureka`, `auth`, `seller` and `gateway` to test the seller flow. This machine has 13 GB RAM, so keep the number of running services small.

## 6. Check that it works

1. `http://localhost:8761` lists the running services.
2. `http://localhost:8081/actuator/health` returns `{"status":"UP"}`.
3. A gateway route answers:

```bash
curl -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"you@example.com","password":"Password123!"}'
```

The gateway returns `404` on `/actuator/health`. That is intended: it blocks its own actuator paths.

## 7. Run a test

Open `slicko-seller/src/test/java/com/slicko/seller/SellerFlowIntegrationTest.java`, right-click the class, then select **Run**. Docker must be running: Testcontainers starts its own PostgreSQL.

## 8. Stop

Stop the services in the IntelliJ **Run** panel. Then stop the infrastructure with `docker compose down`. Use `docker compose down -v` only if you want to delete the local data.

## 9. Common problems

| Message | Fix |
|---|---|
| `Port 808x was already in use` | Stop the other copy in the **Run** or **Services** panel |
| `invalid value for parameter "TimeZone": "Asia/Calcutta"` | Add `-Duser.timezone=UTC` to the VM options |
| `sorry, too many clients already` | Stop some services, or set `DB_POOL_SIZE=5` in `.env` |
| `Connection to localhost:5433 refused` | Run `docker compose up -d postgres` and wait for `(healthy)` |
| Wrong database or a missing value | Check `.env` in the repo root, then restart the service |

To change a setting, edit `.env` in the repo root and restart the service.
