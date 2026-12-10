# Swagger testing (local)

Needs PostgreSQL with `commission_db`. Kafka, Eureka, auth and seller are not needed.

## Start

    docker compose up -d postgres                       # from the repo root
    java slicko-commission/dev/DevServer.java           # terminal 2: prints tokens, keep it running
    mvn -pl slicko-commission -am clean package -DskipTests
    java -jar slicko-commission/target/slicko-commission-0.1.0-SNAPSHOT.jar --spring.profiles.active=local

In IntelliJ: run `CommissionApplication` with active profile `local`.
If your DB password is not `postgres`, set `DB_PASSWORD`.

Open http://localhost:8089/swagger-ui.html, click **Authorize** and paste the ADMIN A token.

## Walkthrough

1. `POST /api/v1/admin/commission-rules`

        {"scope":"GLOBAL","rateBps":1200}

2. `POST /api/v1/dev/events/seller-order-confirmed`

        {"orderId":"3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d",
         "sellerOrderId":"a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
         "sellerId":"7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55",
         "currency":"INR","subtotalPaise":249900,"discountPaise":0,"taxPaise":0,
         "shippingPaise":0,"totalPaise":249900,"items":[]}

   Expect `commissionAmountPaise` 29988.
3. `POST /api/v1/dev/events/delivered/a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d`
4. `POST /api/v1/admin/settlements` (use today's date in UTC for both)

        {"sellerId":"7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55","periodStart":"YYYY-MM-DD","periodEnd":"YYYY-MM-DD"}

   Expect `netPayablePaise` 219912.
5. `POST .../{settlementId}/submit`
6. `POST .../{settlementId}/approve` returns 403 as ADMIN A. Authorize as ADMIN B and repeat.
7. `POST .../{settlementId}/mark-paid` (paidAt must not be in the future)

        {"paidAt":"YYYY-MM-DDT00:00:00Z","paymentReference":"UTR123456789"}

8. Authorize as SELLER: `GET /api/v1/commissions/me`, `/me/entries`, `/api/v1/settlements/me`.
9. Refund (as ADMIN, use a new sellerOrderId through steps 2 and 3 first):
   `POST /api/v1/dev/events/refund-completed`

        {"refundId":"11aa22bb-33cc-4dd4-9ee5-ff6677889900","paymentId":"e2d1c0b9-8a7f-4e6d-8c5b-4a3f2e1d0c9b",
         "orderId":"3c9a8b7d-2e1f-4a6b-9c8d-7e6f5a4b3c2d","sellerOrderId":"<your new id>",
         "amountPaise":100000,"currency":"INR","processedAt":"2026-12-10T00:00:00Z"}

The `/api/v1/dev/**` endpoints exist only in the `local` profile. Never enable it on a deployed server.

## Needed outside this module for the full platform

- Gateway: add routes for `/api/v1/admin/commission-rules/**`, `/api/v1/admin/commissions/**`,
  `/api/v1/admin/commission-adjustments/**`, `/api/v1/admin/settlements/**`.
- Seller service: add `commission-service` to `slicko.internal.allowed-callers`.
- Docker Compose: set `SELLER_SERVICE_URL=http://seller-service:8083` for commission-service.
- Auth service: seed `commission.manage` and `settlement.manage`, then remove the role fallback in `Access.java`.
