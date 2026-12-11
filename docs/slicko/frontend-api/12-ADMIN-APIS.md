# 12 – Admin APIs (consolidated)

The gateway blocks `/api/v1/admin/**` for non-staff roles:

```text
/api/v1/admin/** → hasAnyRole(SUPER_ADMIN, ADMIN, SUPPORT)
```

Each service then enforces a permission with `@PreAuthorize`. A staff token without the
permission gets `403` from the service even though the gateway allows the call.

Permissions are issued from the auth database. The canonical catalogue is seeded by
`V3__canonical_permission_codes.sql`:

| Permission | Granted to |
|---|---|
| `seller.review` | ADMIN, SUPER_ADMIN |
| `seller.approve` | ADMIN, SUPER_ADMIN |
| `product.moderate` | ADMIN, SUPER_ADMIN |
| `catalog.manage` | ADMIN, SUPER_ADMIN |
| `customer.read` | ADMIN, SUPER_ADMIN, SUPPORT |
| `order.read.all` | ADMIN, SUPER_ADMIN, SUPPORT |
| `order.cancel.any` | ADMIN, SUPER_ADMIN |
| `refund.approve` | ADMIN, SUPER_ADMIN |
| `commission.manage` | ADMIN, SUPER_ADMIN |
| `settlement.manage` | ADMIN, SUPER_ADMIN |
| `stock.adjust.any` | ADMIN, SUPER_ADMIN |
| `role.manage` | SUPER_ADMIN |
| `audit.read` | SUPER_ADMIN |

## Admin endpoint index

| Area | Method | Gateway path | Service | Permission |
|---|---|---|---|---|
| Roles | GET | `/api/v1/admin/roles` | auth | `ROLE_SUPER_ADMIN` |
| Roles | POST | `/api/v1/admin/roles` | auth | `ROLE_SUPER_ADMIN` |
| Roles | PUT | `/api/v1/admin/users/{userId}/roles` | auth | `ROLE_SUPER_ADMIN` |
| Customers | GET | `/api/v1/admin/customers` | user | `customer.read` |
| Customers | GET | `/api/v1/admin/customers/{customerId}` | user | `customer.read` |
| Sellers | GET | `/api/v1/admin/sellers` | seller | `seller.review` / `seller.approve` |
| Sellers | GET | `/api/v1/admin/sellers/{sellerId}` | seller | `seller.review` / `seller.approve` |
| Sellers | GET | `/api/v1/admin/sellers/{sellerId}/history` | seller | `seller.review` / `seller.approve` |
| Sellers | GET | `/api/v1/admin/sellers/{sellerId}/documents` | seller | `seller.review` / `seller.approve` |
| Sellers | GET | `/api/v1/admin/sellers/{sellerId}/documents/{documentId}/url` | seller | `seller.review` / `seller.approve` |
| Sellers | PUT | `/api/v1/admin/sellers/{sellerId}/documents/{documentId}/review` | seller | `seller.approve` |
| Sellers | POST | `/api/v1/admin/sellers/{sellerId}/approve` | seller | `seller.approve` |
| Sellers | POST | `/api/v1/admin/sellers/{sellerId}/reject` | seller | `seller.approve` |
| Sellers | POST | `/api/v1/admin/sellers/{sellerId}/suspend` | seller | `seller.approve` |
| Sellers | POST | `/api/v1/admin/sellers/{sellerId}/reinstate` | seller | `seller.approve` |
| Sellers | POST | `/api/v1/admin/sellers/{sellerId}/deactivate` | seller | `seller.approve` |
| Catalog | GET | `/api/v1/admin/products` | catalog | `product.moderate` |
| Catalog | POST | `/api/v1/admin/products/{productId}/approve` | catalog | `product.moderate` |
| Catalog | POST | `/api/v1/admin/products/{productId}/reject` | catalog | `product.moderate` |
| Catalog | POST | `/api/v1/admin/products/{productId}/deactivate` | catalog | `product.moderate` |
| Catalog | GET | `/api/v1/admin/products/{productId}/moderation-history` | catalog | `product.moderate` |
| Catalog | POST | `/api/v1/admin/categories` | catalog | `catalog.manage` |
| Catalog | PUT | `/api/v1/admin/categories/{categoryId}` | catalog | `catalog.manage` |
| Catalog | POST | `/api/v1/admin/brands` | catalog | `catalog.manage` |
| Catalog | PUT | `/api/v1/admin/brands/{brandId}` | catalog | `catalog.manage` |
| Catalog | POST | `/api/v1/admin/product-attributes` | catalog | `product.moderate` |
| Catalog | GET | `/api/v1/admin/product-attributes` | catalog | `product.moderate` |
| Catalog | GET | `/api/v1/admin/product-attributes/category/{categoryId}` | catalog | `product.moderate` |
| Catalog | GET | `/api/v1/admin/product-attributes/code/{code}` | catalog | `product.moderate` |
| Catalog | GET | `/api/v1/admin/product-attributes/{attributeId}` | catalog | `product.moderate` |
| Catalog | PUT | `/api/v1/admin/product-attributes/{attributeId}` | catalog | `product.moderate` |
| Orders | GET | `/api/v1/admin/orders` | order | `order.read.all` |
| Orders | GET | `/api/v1/admin/orders/{orderId}` | order | `order.read.all` |
| Orders | GET | `/api/v1/admin/cancellation-requests` | order | `order.read.all` |
| Orders | POST | `/api/v1/admin/cancellation-requests/{requestId}/decide` | order | `order.cancel.any` |
| Orders | GET | `/api/v1/admin/return-requests` | order | `order.read.all` |
| Orders | POST | `/api/v1/admin/return-requests/{requestId}/decide` | order | `order.cancel.any` |
| Payments | GET | `/api/v1/admin/payments` | payment | `order.read.all` |
| Payments | GET | `/api/v1/admin/refunds` | payment | `refund.approve` |
| Payments | POST | `/api/v1/admin/payments/{paymentId}/refunds` | payment | `refund.approve` |
| Commission | GET | `/api/v1/admin/commissions` | commission | `commission.manage` |
| Commission | GET | `/api/v1/admin/commissions/{sellerOrderId}` | commission | `commission.manage` |
| Commission | POST | `/api/v1/admin/commission-adjustments` | commission | `commission.manage` |
| Commission | GET | `/api/v1/admin/commission-rules` | commission | `commission.manage` |
| Commission | POST | `/api/v1/admin/commission-rules` | commission | `commission.manage` |
| Commission | PUT | `/api/v1/admin/commission-rules/{ruleId}` | commission | `commission.manage` |
| Commission | POST | `/api/v1/admin/commission-rules/{ruleId}/deactivate` | commission | `commission.manage` |
| Settlements | GET | `/api/v1/admin/settlements` | commission | `settlement.manage` |
| Settlements | POST | `/api/v1/admin/settlements` | commission | `settlement.manage` |
| Settlements | GET | `/api/v1/admin/settlements/{settlementId}` | commission | `settlement.manage` |
| Settlements | POST | `/api/v1/admin/settlements/{settlementId}/submit` | commission | `settlement.manage` |
| Settlements | POST | `/api/v1/admin/settlements/{settlementId}/approve` | commission | `settlement.manage` |
| Settlements | POST | `/api/v1/admin/settlements/{settlementId}/mark-paid` | commission | `settlement.manage` |
| Settlements | POST | `/api/v1/admin/settlements/{settlementId}/cancel` | commission | `settlement.manage` |
| Settlements | POST | `/api/v1/admin/settlements/{settlementId}/return` | commission | `settlement.manage` |
| Settlements | POST | `/api/v1/admin/settlements/{settlementId}/fail` | commission | `settlement.manage` |
| Shipping | GET | `/api/v1/admin/shipments` | shipping | `order.read.all` |
| Shipping | POST | `/api/v1/admin/shipments` | shipping | `order.cancel.any` |
| Shipping | POST | `/api/v1/admin/shipments/{shipmentId}/status` | shipping | `order.cancel.any` |
| Shipping | POST | `/api/v1/admin/shipments/{shipmentId}/tracking` | shipping | `order.cancel.any` |
| Shipping | GET | `/api/v1/admin/serviceable-pincodes` | shipping | `order.read.all` |
| Shipping | PUT | `/api/v1/admin/serviceable-pincodes/{postalCode}` | shipping | `order.cancel.any` |
| Notifications | GET | `/api/v1/admin/notifications` | notification | `order.read.all` |
| Notifications | GET | `/api/v1/admin/notification-templates` | notification | `ROLE_SUPER_ADMIN` |
| Notifications | PUT | `/api/v1/admin/notification-templates/{templateCode}` | notification | `ROLE_SUPER_ADMIN` |
| Notifications | POST | `/api/v1/admin/notifications/{notificationId}/resend` | notification | `ROLE_SUPER_ADMIN` |

Request and response bodies are in the service files (03, 04, 07, 08, 09, 10, 11).

## Notes

- `GET /api/v1/admin/orders`, `/cancellation-requests`, `/return-requests` return a raw
  Spring `Page`.
- `GET /api/v1/admin/products` returns the envelope with a Spring `Page` inside `data`.
- Admin list defaults: 20 per page except admin payments (25).
- A SUPPORT user can read orders, customers and notifications but cannot decide, refund or
  change money.
- The auth service seeds dot-code permissions from migration V3. V3 is applied to the local
  `auth_db`, and an ADMIN token carries all 13 codes. On another database, check that V3 ran
  before staff screens; without it, admin decisions return `403`.
