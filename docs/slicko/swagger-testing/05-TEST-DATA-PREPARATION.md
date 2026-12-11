# 05 — Test Data Preparation

Create test data in this order. Later steps need IDs from earlier steps. Use the APIs named
here; the full test case for each API is in its service file. All data is local test data only.
Never create test records in production.

## Chain overview

```
Customer account ──► Customer profile + address
Seller account ──► Seller application ──► Admin approval (SELLER role)
Admin account (SUPER_ADMIN, or ADMIN with seller.approve)
  ──► Category + Brand (admin catalog APIs)
Seller ──► Product ──► Variant (SKU) ──► Admin moderation approve
Seller ──► Stock for the product UUID + seller UUID (+ SKU)
Customer ──► Cart items ──► Checkout (Idempotency-Key) ──► Payment verify (stub mode)
Confirmed order ──► Shipment + tracking ──► Commission + settlement ──► Notifications
```

Missing any link breaks checkout. Checkout needs, per line: an ACTIVE product and variant,
the line `sellerId`, an APPROVED seller, an ACTIVE stock row with enough available quantity,
and a delivery address owned by the customer.

## Step 1: Create the customer account

`POST /api/v1/auth/register` (auth service, no token):

```json
{ "email": "customer.a@test.local", "password": "<strong-local-password>", "firstName": "Asha", "lastName": "Test" }
```

- Expected: 201, `data.accessToken` present, `data.status` is `PENDING` or `ACTIVE` per current behavior, `data.roles` contains `CUSTOMER`.
- Save `data.userId` (customer auth user ID) and `data.accessToken`.
- Create a second customer (Customer B) the same way for ownership tests.
- Full cases: `AUTH-API-001` in [06-AUTH-SERVICE-TESTING](06-AUTH-SERVICE-TESTING.md).

## Step 2: Create the customer profile and address

Log in as the customer (`POST /api/v1/auth/login`), then on the user service:

1. `GET /api/v1/users/me` — a profile may already exist from registration sync. If 404, create it with `PUT /api/v1/users/me`.
2. `POST /api/v1/users/me/addresses` with a full address; set `"makeDefault": true` on the first address.

```json
{
  "recipientName": "Asha Test",
  "phone": "9876543210",
  "line1": "12 MG Road",
  "city": "Pune",
  "state": "Maharashtra",
  "postalCode": "411001",
  "makeDefault": true
}
```

Save `addressId`. Checkout needs it. Full cases: `USER-API-*` in [07-USER-SERVICE-TESTING](07-USER-SERVICE-TESTING.md).

## Step 3: Create the seller account and apply

1. Register a third account (will become the seller). Log in.
2. `POST /api/v1/sellers/apply` on the seller service with business details and at least one document entry:

```json
{
  "businessName": "Asha Stores",
  "businessType": "PROPRIETORSHIP",
  "contactEmail": "seller.shop@test.local",
  "contactPhone": "9876543210",
  "address": { "line1": "1 Market Street", "city": "Pune", "state": "Maharashtra", "postalCode": "411001", "countryCode": "IN" },
  "documents": [
    { "documentType": "GST_CERTIFICATE", "storageKey": "sellers/test/gst.pdf", "fileName": "gst.pdf", "contentType": "application/pdf", "sizeBytes": 10240 }
  ]
}
```

Document uploads are metadata only in this API (a `storageKey` string). No real file upload endpoint exists.
Save `sellerId` and `applicationId` from the response.

## Step 4: Approve the seller (admin)

Log in as an admin with `seller.approve` (seeded admin or SUPER_ADMIN). On the seller service:

1. `GET /api/v1/admin/sellers` — find the application in `PENDING_APPROVAL`.
2. `POST /api/v1/admin/sellers/{sellerId}/approve` with `{}` or `{"note": "..."}`.

Expected: seller status `APPROVED`, and the seller user gains the `SELLER` role.
Log in again as the seller and confirm `roles` contains `SELLER` (`GET /api/v1/auth/me`).
Full cases: `SELLER-API-*` in [08-SELLER-SERVICE-TESTING](08-SELLER-SERVICE-TESTING.md).

## Step 5: Create category and brand (admin)

As admin on the catalog service:

`POST /api/v1/admin/categories` with `{"name": "Test Shoes", "slug": "test-shoes"}` → save `categoryId`.
`POST /api/v1/admin/brands` with `{"name": "TestBrand", "slug": "testbrand"}` → save `brandId`.

Slugs: lowercase letters, digits and single hyphens only (`^[a-z0-9]+(-[a-z0-9]+)*$`). Full cases: `CATALOG-API-*` in [09-CATALOG-SERVICE-TESTING](09-CATALOG-SERVICE-TESTING.md).

## Step 5b: Second admin for settlement approval

Settlement approval requires a different admin from the creator (four-eyes rule). Create a tester account, then set its roles to `SUPER_ADMIN` from an existing admin through `PUT /api/v1/admin/users/{userId}/roles`. After you set the roles, log in again so the new token carries the role. Keep this account only in local test data.

## Step 6: Seller creates product and variant, admin approves

As seller on the catalog service:

1. `POST /api/v1/seller/products` with `categoryId`, `brandId`, `name`, `slug`, descriptions, `taxRateBps`, `taxCode`, `isReturnable`. Save `productId` (UUID).
2. `POST /api/v1/seller/products/{productId}/variants` with a SKU that matches `^[A-Z0-9][A-Z0-9-]{2,63}$` (for example `STUB-SKU-RED`), `pricePaise` and `mrpPaise` greater than 0, `currency` exactly `"INR"`, `defaultVariant: true`.

As admin on the catalog service:

3. `POST /api/v1/admin/products/{productId}/approve` — status becomes `ACTIVE`.

Without step 3 the product stays `DRAFT`/`PENDING_APPROVAL` and checkout rejects the line.

## Step 7: Initialize stock (seller)

As seller on the inventory service:

`POST /api/v1/inventory` with the **catalog product UUID** (not a numeric ID), the seller UUID and the SKU:

```json
{ "productId": "<product-uuid>", "sellerId": "<seller-uuid>", "sku": "STUB-SKU-RED", "initialQuantity": 10, "lowStockThreshold": 2 }
```

Expected: 201 with `totalQuantity` 10, `reservedQuantity` 0, `availableQuantity` 10. Full cases: `INVENTORY-API-*` in [10-INVENTORY-SERVICE-TESTING](10-INVENTORY-SERVICE-TESTING.md).

Important: inventory `productId` is the catalog public UUID (`ProductResponse.productId`).
Old numeric IDs do not match. This was fixed by the inventory V3 migration; local rows were reset.

## Step 8: Add to cart and check out (customer)

As customer A:

1. `POST /api/v1/cart/items` with `{"sku": "STUB-SKU-RED", "quantity": 1}`.
2. `POST /api/v1/checkout` with header `Idempotency-Key: <unique-key>` and body:

```json
{
  "addressId": "<address-uuid>",
  "lines": [ { "sku": "STUB-SKU-RED", "quantity": 1, "sellerId": "<seller-uuid>" } ],
  "paymentMethod": "RAZORPAY"
}
```

Expected: 201 with `orderId`, `status: PAYMENT_PENDING`, `payment.gatewayOrderId`, `payment.checkoutKey`.
Full cases: `ORDER-API-*` in [12-ORDER-SERVICE-TESTING](12-ORDER-SERVICE-TESTING.md); cart cases in [11-CART-SERVICE-TESTING](11-CART-SERVICE-TESTING.md).

## Step 9: Verify payment in stub mode

Start payment with `PAYMENT_GATEWAY_MODE=stub`. The stub derives IDs from hashes:

- `payId = "pay_" + first 14 hex chars of sha256(gatewayOrderId)`
- signature = hex `HmacSHA256(gatewayOrderId + "|" + payId, "local-stub-key-secret")`

Call `POST /api/v1/payments/{paymentId}/verify` with `razorpayOrderId`, `razorpayPaymentId`, `razorpaySignature`.
Expected: 200 `CAPTURED`, and the order becomes `CONFIRMED`. Full recipe: `PAYMENT-API-*` in [13-PAYMENT-SERVICE-TESTING](13-PAYMENT-SERVICE-TESTING.md).

Rules: stub mode is local only, off by default (`PAYMENT_GATEWAY_MODE` defaults to `razorpay`),
and refuses to start under `prod`/`production`. Never enable stub mode in production.

## Step 10: Commission rule (admin), shipment (seller)

1. As admin: `POST /api/v1/admin/commission-rules` with `{"scope": "GLOBAL", "rateBps": 500}` (5%).
2. As seller: after the seller order is `CONFIRMED`, `POST /api/v1/shipments` with `sellerOrderId` and carrier details, then `POST /api/v1/shipments/{shipmentId}/dispatch`.

Full cases: [14-COMMISSION-SERVICE-TESTING](14-COMMISSION-SERVICE-TESTING.md) and [15-SHIPPING-SERVICE-TESTING](15-SHIPPING-SERVICE-TESTING.md).

## Identifier cheat sheet (from the last live run pattern)

| Data | Value used in examples |
|---|---|
| Seller UUID | returned by seller APIs; example format `66666666-6666-4666-8666-666666666666` |
| Category UUID | returned by catalog admin APIs |
| Product UUID | returned by `POST /api/v1/seller/products` |
| SKU | `STUB-SKU-RED` (must match the SKU pattern) |
| Price | 10000 paise (= ₹100.00) |

Always copy real IDs from your responses. The examples in this guide use placeholder UUIDs.

## Cleanup

Delete test data in reverse order (see each service file): cancel/return orders first if needed,
then payments/refunds, reservations release automatically on expiry or cancellation,
stock rows have no delete API (**PENDING**), products deactivate via seller DELETE,
and test users are removed by direct database cleanup on local stacks only.
Never clean production data with these steps.
