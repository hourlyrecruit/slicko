# 18 — API Test Result Tracker

Status starts at `NOT TESTED` for every row. Mark `PASS` only after you executed the test case and saw the expected result. Use `PENDING` where a guide marks a case PENDING (for example real-Razorpay paths without keys). Columns: Positive/Negative = run done; DB/Gateway = verified there too.

| Test Case ID | Service | API Name | Method | Endpoint | Authentication | Required Role | Positive Test | Negative Test | Database Verified | Gateway Verified | Result | Remarks |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| AUTH-API-001 | auth | Register a customer | POST | `/api/v1/auth/register` | No | Public. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| AUTH-API-002 | auth | Login | POST | `/api/v1/auth/login` | No | Public. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| AUTH-API-003 | auth | Current user (me) | GET | `/api/v1/auth/me` | Yes | Authenticated (any role). | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| AUTH-API-004 | auth | Refresh token (rotation) | POST | `/api/v1/auth/refresh` | No | Public (refresh token in body). | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| AUTH-API-005 | auth | Logout | POST | `/api/v1/auth/logout` | Yes | Authenticated. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| AUTH-API-006 | auth | Logout all sessions | POST | `/api/v1/auth/logout-all` | Yes | Authenticated. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| AUTH-API-007 | auth | Forgot password | POST | `/api/v1/auth/password/forgot` | No | Public. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| AUTH-API-008 | auth | Reset password | POST | `/api/v1/auth/password/reset` | No | Public, needs a valid reset token. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| AUTH-API-009 | auth | Change password | POST | `/api/v1/auth/password/change` | Yes | Authenticated. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| AUTH-API-010 | auth | Verify email | POST | `/api/v1/auth/verify/email` | No | Public, needs a valid verification token. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| AUTH-API-011 | auth | Resend verification | POST | `/api/v1/auth/verify/email/resend` | Yes | Authenticated. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| AUTH-API-012 | auth | List roles (admin) | GET | `/api/v1/admin/roles` | Yes | `SUPER_ADMIN` (`hasAuthority('SUPER_ADMIN') or hasRole('SUPE | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| AUTH-API-013 | auth | Create role (admin) | POST | `/api/v1/admin/roles` | Yes | `SUPER_ADMIN`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| AUTH-API-014 | auth | Assign roles to a user (admin) | PUT | `/api/v1/admin/users/{userId}/roles` | Yes | `SUPER_ADMIN`. Replaces the user's roles. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| AUTH-API-015 | auth | JWKS document | GET | `/.well-known/jwks.json` | No | Public. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CART-API-001 | cart | Get cart | GET | `/api/v1/cart` | Yes | Authenticated customer. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CART-API-002 | cart | Add item | POST | `/api/v1/cart/items` | Yes | Authenticated customer. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CART-API-003 | cart | Update item quantity | PUT | `/api/v1/cart/items/{sku}` | Yes | Authenticated owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CART-API-004 | cart | Remove item | DELETE | `/api/v1/cart/items/{sku}` | Yes | Authenticated owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CART-API-005 | cart | Clear cart | DELETE | `/api/v1/cart` | Yes | Authenticated owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CART-API-006 | cart | Validate cart | POST | `/api/v1/cart/validate` | Yes | Authenticated customer. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CART-API-007 | cart | Get wishlist | GET | `/api/v1/wishlist` | Yes | Authenticated customer. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CART-API-008 | cart | Add wishlist item | POST | `/api/v1/wishlist/items` | Yes | Authenticated customer. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CART-API-009 | cart | Remove wishlist item | DELETE | `/api/v1/wishlist/items/{sku}` | Yes | Authenticated owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CART-API-010 | cart | Clear wishlist | DELETE | `/api/v1/wishlist` | Yes | Authenticated owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-001 | catalog | List categories (public) | GET | `/api/v1/categories` | No | Public. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-002 | catalog | Get category (public) | GET | `/api/v1/categories/{categoryId}` | No | Public. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-003 | catalog | List brands (public) | GET | `/api/v1/brands` | No | Public. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-004 | catalog | Get brand (public) | GET | `/api/v1/brands/{brandId}` | No | Public. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-005 | catalog | Create category (admin) | POST | `/api/v1/admin/categories` | Yes | ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-006 | catalog | Update category (admin) | PUT | `/api/v1/admin/categories/{categoryId}` | Yes | ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-007 | catalog | Create brand (admin) | POST | `/api/v1/admin/brands` | Yes | ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-008 | catalog | Update brand (admin) | PUT | `/api/v1/admin/brands/{brandId}` | Yes | ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-009 | catalog | List products (public, filters) | GET | `/api/v1/products` | No | Public. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-010 | catalog | Get product detail (public) | GET | `/api/v1/products/{id}` | No | Public. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-011 | catalog | Get product by slug (public) | GET | `/api/v1/products/slug/{slug}` | No | Public. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-012 | catalog | Search products (public) | GET | `/api/v1/products/search` | No | Public. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-013 | catalog | Create product (seller) | POST | `/api/v1/seller/products` | Yes | SELLER (approved seller; ownership = token user). | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-014 | catalog | Update product (seller) | PUT | `/api/v1/seller/products/{id}` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-015 | catalog | Get seller product (seller) | GET | `/api/v1/seller/products/{id}` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-016 | catalog | Delete product (seller) | DELETE | `/api/v1/seller/products/{id}` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-017 | catalog | Submit product for moderation (seller) | POST | `/api/v1/seller/products/{id}/submit` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-018 | catalog | List my products (seller) | GET | `/api/v1/seller/products` | Yes | SELLER. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-019 | catalog | Create variant (seller) | POST | `/api/v1/seller/products/{productId}/variants` | Yes | SELLER owner of the product. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-020 | catalog | List variants (seller) | GET | `/api/v1/seller/products/{productId}/variants` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-021 | catalog | Get variant (seller) | GET | `/api/v1/seller/products/{productId}/variants/{variantId}` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-022 | catalog | Update variant (seller) | PUT | `/api/v1/seller/products/{productId}/variants/{variantId}` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-023 | catalog | Set default variant (seller) | PATCH | `/api/v1/seller/products/{productId}/variants/{variantId}/default` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-024 | catalog | Deactivate variant (seller) | PATCH | `/api/v1/seller/products/{productId}/variants/{variantId}/deactivate` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-025 | catalog | Add product image (seller) | POST | `/api/v1/seller/products/{productId}/images` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-026 | catalog | List product images (seller) | GET | `/api/v1/seller/products/{productId}/images` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-027 | catalog | Set primary image (seller) | PATCH | `/api/v1/seller/products/{productId}/images/{imageId}/primary` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-028 | catalog | Reorder images (seller) | PUT | `/api/v1/seller/products/{productId}/images/order` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-029 | catalog | Delete image (seller) | DELETE | `/api/v1/seller/products/{productId}/images/{imageId}` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-030 | catalog | Save attribute value (seller) | POST | `/api/v1/seller/products/{productId}/attributes` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-031 | catalog | List attribute values (seller) | GET | `/api/v1/seller/products/{productId}/attributes` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-032 | catalog | Update attribute value (seller) | PUT | `/api/v1/seller/products/{productId}/attributes/{attributeId}` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-033 | catalog | Delete attribute value (seller) | DELETE | `/api/v1/seller/products/{productId}/attributes/{attributeId}` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-034 | catalog | Create product attribute (admin) | POST | `/api/v1/admin/product-attributes` | Yes | ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-035 | catalog | List product attributes (admin) | GET | `/api/v1/admin/product-attributes` | Yes | ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-036 | catalog | List attributes by category (admin) | GET | `/api/v1/admin/product-attributes/category/{categoryId}` | Yes | ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-037 | catalog | Get attribute by code (admin) | GET | `/api/v1/admin/product-attributes/code/{code}` | Yes | ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-038 | catalog | Get attribute (admin) | GET | `/api/v1/admin/product-attributes/{attributeId}` | Yes | ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-039 | catalog | Update attribute (admin) | PUT | `/api/v1/admin/product-attributes/{attributeId}` | Yes | ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-040 | catalog | Admin product queue | GET | `/api/v1/admin/products` | Yes | ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-041 | catalog | Approve product (admin) | POST | `/api/v1/admin/products/{productId}/approve` | Yes | ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-042 | catalog | Reject product (admin) | POST | `/api/v1/admin/products/{productId}/reject` | Yes | ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-043 | catalog | Deactivate product (admin) | POST | `/api/v1/admin/products/{productId}/deactivate` | Yes | ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| CATALOG-API-044 | catalog | Moderation history (admin) | GET | `/api/v1/admin/products/{productId}/moderation-history` | Yes | ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-001 | commission | Create commission rule (admin) | POST | `/api/v1/admin/commission-rules` | Yes | `commission.manage` (class-level). | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-002 | commission | List commission rules (admin) | GET | `/api/v1/admin/commission-rules` | Yes | `commission.manage`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-003 | commission | Update commission rule (admin) | PUT | `/api/v1/admin/commission-rules/{ruleId}` | Yes | `commission.manage`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-004 | commission | Deactivate commission rule (admin) | POST | `/api/v1/admin/commission-rules/{ruleId}/deactivate` | Yes | `commission.manage`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-005 | commission | Trigger calculation via dev event seller-order-confirmed | POST | `/api/v1/dev/events/seller-order-confirmed` | Yes | ADMIN/SUPER_ADMIN role. **Direct service only (no gateway ro | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-006 | commission | My earnings summary (seller) | GET | `/api/v1/commissions/me` | Yes | SELLER. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-007 | commission | My ledger entries (seller) | GET | `/api/v1/commissions/me/entries` | Yes | SELLER. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-008 | commission | Admin list commissions | GET | `/api/v1/admin/commissions` | Yes | `commission.read`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-009 | commission | Admin commission detail | GET | `/api/v1/admin/commissions/{sellerOrderId}` | Yes | `commission.read`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-010 | commission | Reversal via dev event refund-completed | POST | `/api/v1/dev/events/refund-completed` | Yes | ADMIN/SUPER_ADMIN. Direct only. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-011 | commission | Reversal via dev event order-cancelled | POST | `/api/v1/dev/events/order-cancelled` | Yes | ADMIN/SUPER_ADMIN. Direct only. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-012 | commission | Delivered event (eligibility) | POST | `/api/v1/dev/events/delivered/{sellerOrderId}` | Yes | ADMIN/SUPER_ADMIN. Direct only. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-013 | commission | Create adjustment (admin) | POST | `/api/v1/admin/commission-adjustments` | Yes | `commission.manage`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-014 | commission | Create settlement (admin) | POST | `/api/v1/admin/settlements` | Yes | `settlement.manage` (class-level). | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-015 | commission | List settlements (admin) | GET | `/api/v1/admin/settlements` | Yes | `settlement.manage`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-016 | commission | Settlement detail (admin) | GET | `/api/v1/admin/settlements/{settlementId}` | Yes | `settlement.manage`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-017 | commission | Submit settlement (admin) | POST | `/api/v1/admin/settlements/{settlementId}/submit` | Yes | `settlement.manage`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-018 | commission | Approve settlement (admin) | POST | `/api/v1/admin/settlements/{settlementId}/approve` | Yes | `settlement.manage`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-019 | commission | Mark settlement paid (admin) | POST | `/api/v1/admin/settlements/{settlementId}/mark-paid` | Yes | `settlement.manage`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-020 | commission | Cancel settlement (admin) | POST | `/api/v1/admin/settlements/{settlementId}/cancel` | Yes | `settlement.manage`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-021 | commission | Return settlement (admin) | POST | `/api/v1/admin/settlements/{settlementId}/return` | Yes | `settlement.manage`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-022 | commission | Fail settlement (admin) | POST | `/api/v1/admin/settlements/{settlementId}/fail` | Yes | `settlement.manage`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| COMMISSION-API-023 | commission | My settlements (seller) | GET | `/api/v1/settlements/me` | Yes | SELLER. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| INVENTORY-API-001 | inventory | Create stock (seller) | POST | `/api/v1/inventory` | Yes | SELLER (gateway: SELLER or ADMIN). | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| INVENTORY-API-002 | inventory | Get stock by inventory ID | GET | `/api/v1/inventory/{inventoryId}` | Yes | Authenticated (seller owner for writes; read per service rul | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| INVENTORY-API-003 | inventory | Get stock by product and seller | GET | `/api/v1/inventory/product/{productId}/seller/{sellerId}` | Yes | Authenticated seller. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| INVENTORY-API-004 | inventory | Public availability check | GET | `/api/v1/inventory/availability` | Yes | Authenticated (also used with seller token in tests). | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| INVENTORY-API-005 | inventory | Adjust stock (seller) | POST | `/api/v1/inventory/adjustments` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| INVENTORY-API-006 | inventory | List movements by inventory | GET | `/api/v1/inventory/movements/inventory/{inventoryId}` | Yes | Authenticated seller owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| INVENTORY-API-007 | inventory | List movements by reference | GET | `/api/v1/inventory/movements/reference/{referenceId}` | Yes | Authenticated seller. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| INVENTORY-API-008 | inventory | Insufficient stock at checkout (integration) | ? | `?` | No | ? | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| NOTIFICATION-API-001 | notification | List my notifications | GET | `/api/v1/notifications` | Yes | Authenticated user. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| NOTIFICATION-API-002 | notification | Get one notification | GET | `/api/v1/notifications/{notificationId}` | Yes | Authenticated owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| NOTIFICATION-API-003 | notification | Get my preferences | GET | `/api/v1/notification-preferences` | Yes | Authenticated user. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| NOTIFICATION-API-004 | notification | Update my preferences | PUT | `/api/v1/notification-preferences` | Yes | Authenticated user. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| NOTIFICATION-API-005 | notification | Admin list notifications | GET | `/api/v1/admin/notifications` | Yes | `order.read.all`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| NOTIFICATION-API-006 | notification | List templates (admin) | GET | `/api/v1/admin/notification-templates` | Yes | `SUPER_ADMIN`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| NOTIFICATION-API-007 | notification | Update template (admin) | PUT | `/api/v1/admin/notification-templates/{templateCode}` | Yes | `SUPER_ADMIN`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| NOTIFICATION-API-008 | notification | Resend notification (admin) | POST | `/api/v1/admin/notifications/{notificationId}/resend` | Yes | `SUPER_ADMIN`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-001 | order | Checkout (single seller, happy path) | POST | `/api/v1/checkout` | Yes | CUSTOMER. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-002 | order | Checkout idempotent replay (same key, same body) | POST | `/api/v1/checkout` | Yes | CUSTOMER (same customer). | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-003 | order | Checkout same key, different body (conflict) | POST | `/api/v1/checkout` | Yes | CUSTOMER. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-004 | order | Checkout (multi-seller) | POST | `/api/v1/checkout` | Yes | CUSTOMER. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-005 | order | Checkout validation failures | POST | `/api/v1/checkout` | No | ? | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-006 | order | Failed checkout replay, then retry with new key | POST | `/api/v1/checkout` | Yes | CUSTOMER. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-007 | order | List my orders (customer) | GET | `/api/v1/orders` | Yes | CUSTOMER. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-008 | order | Get order detail (customer) | GET | `/api/v1/orders/{orderId}` | Yes | CUSTOMER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-009 | order | Cancel order (customer) | POST | `/api/v1/orders/{orderId}/cancel` | Yes | CUSTOMER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-010 | order | Request return (customer) | POST | `/api/v1/orders/{orderId}/returns` | Yes | CUSTOMER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-011 | order | List seller orders (seller) | GET | `/api/v1/seller-orders` | Yes | SELLER. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-012 | order | Get seller order (seller) | GET | `/api/v1/seller-orders/{sellerOrderId}` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-013 | order | Update seller order status (seller) | PATCH | `/api/v1/seller-orders/{sellerOrderId}/status` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-014 | order | Seller cancel seller order | POST | `/api/v1/seller-orders/{sellerOrderId}/cancel` | Yes | SELLER owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-015 | order | Admin list orders | GET | `/api/v1/admin/orders` | Yes | `order.read.all`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-016 | order | Admin get order | GET | `/api/v1/admin/orders/{orderId}` | Yes | `order.read.all`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-017 | order | Admin cancellation queue + decide | ? | `?` | Yes | list `order.read.all`; decide `order.cancel.any` (POST admin | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| ORDER-API-018 | order | Admin return queue + decide | ? | `?` | Yes | list `order.read.all`; decide `order.cancel.any`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| PAYMENT-API-001 | payment | Get payment status (customer) | GET | `/api/v1/payments/{paymentId}` | Yes | Authenticated customer (owner). | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| PAYMENT-API-002 | payment | Verify payment (stub mode happy path) | POST | `/api/v1/payments/{paymentId}/verify` | Yes | Authenticated customer (owner). | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| PAYMENT-API-003 | payment | Webhook (stub signature) — PENDING for full Razorpay shape | POST | `/api/v1/webhooks/razorpay` | No | Public + valid signature header `X-Razorpay-Signature`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | PENDING | |
| PAYMENT-API-004 | payment | Payment failure path | POST | `/api/v1/payments/{paymentId}/verify` | Yes | `order.read.all`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| PAYMENT-API-005 | payment | Admin list payments | GET | `/api/v1/admin/payments` | Yes | `order.read.all`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| PAYMENT-API-006 | payment | Admin list refunds | GET | `/api/v1/admin/refunds` | Yes | `refund.approve`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| PAYMENT-API-007 | payment | Create refund (admin) | POST | `/api/v1/admin/payments/{paymentId}/refunds` | Yes | `refund.approve`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-001 | seller | Submit seller application | POST | `/api/v1/sellers/apply` | Yes | Authenticated (any user). | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-002 | seller | Withdraw my application | POST | `/api/v1/sellers/me/application/withdraw` | Yes | Authenticated applicant/seller. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-003 | seller | My seller profile (get) | GET | `/api/v1/sellers/me` | Yes | Authenticated seller/applicant. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-004 | seller | Update my seller profile | PUT | `/api/v1/sellers/me` | Yes | Authenticated seller. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-005 | seller | Add my document | POST | `/api/v1/sellers/me/documents` | Yes | Authenticated seller/applicant. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-006 | seller | List my documents | GET | `/api/v1/sellers/me/documents` | Yes | Authenticated seller. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-007 | seller | Delete my document | DELETE | `/api/v1/sellers/me/documents/{documentId}` | Yes | Authenticated owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-008 | seller | Admin list sellers | GET | `/api/v1/admin/sellers` | Yes | `seller.review` or `seller.approve`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-009 | seller | Admin seller detail | GET | `/api/v1/admin/sellers/{sellerId}` | Yes | `seller.review` or `seller.approve`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-010 | seller | Admin documents list | GET | `/api/v1/admin/sellers/{sellerId}/documents` | Yes | `seller.review` or `seller.approve`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-011 | seller | Admin document signed URL | GET | `/api/v1/admin/sellers/{sellerId}/documents/{documentId}/url` | Yes | `seller.review` or `seller.approve`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-012 | seller | Review a document (admin) | PUT | `/api/v1/admin/sellers/{sellerId}/documents/{documentId}/review` | Yes | `seller.approve`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-013 | seller | Approve seller (admin) | POST | `/api/v1/admin/sellers/{sellerId}/approve` | Yes | `seller.approve`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-014 | seller | Reject seller (admin) | POST | `/api/v1/admin/sellers/{sellerId}/reject` | Yes | `seller.approve`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-015 | seller | Suspend seller (admin) | POST | `/api/v1/admin/sellers/{sellerId}/suspend` | Yes | `seller.approve`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-016 | seller | Reinstate seller (admin) | POST | `/api/v1/admin/sellers/{sellerId}/reinstate` | Yes | `seller.approve`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-017 | seller | Deactivate seller (admin) | POST | `/api/v1/admin/sellers/{sellerId}/deactivate` | Yes | `seller.approve`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SELLER-API-018 | seller | Seller status history (admin) | GET | `/api/v1/admin/sellers/{sellerId}/history` | Yes | `seller.review` or `seller.approve`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SHIPPING-API-001 | shipping | Create shipment (seller) | POST | `/api/v1/shipments` | Yes | `SELLER` (owner of the seller order). | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SHIPPING-API-002 | shipping | List my shipments (seller) | GET | `/api/v1/shipments` | Yes | `SELLER`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SHIPPING-API-003 | shipping | Get shipment (seller/admin) | GET | `/api/v1/shipments/{shipmentId}` | Yes | SELLER, ADMIN, SUPER_ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SHIPPING-API-004 | shipping | Update carrier details (seller/admin) | PATCH | `/api/v1/shipments/{shipmentId}` | Yes | SELLER, ADMIN, SUPER_ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SHIPPING-API-005 | shipping | Dispatch shipment (seller) | POST | `/api/v1/shipments/{shipmentId}/dispatch` | Yes | `SELLER` (owner). | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SHIPPING-API-006 | shipping | Add tracking event (seller/admin) | POST | `/api/v1/shipments/{shipmentId}/tracking` | Yes | SELLER, ADMIN, SUPER_ADMIN. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SHIPPING-API-007 | shipping | Deliver shipment (seller/admin) | POST | `/api/v1/shipments/{shipmentId}/tracking` | Yes | CUSTOMER, SUPPORT, ADMIN, SUPER_ADMIN (owner check for custo | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SHIPPING-API-008 | shipping | Customer tracking timeline | GET | `/api/v1/orders/{orderId}/tracking` | Yes | CUSTOMER, SUPPORT, ADMIN, SUPER_ADMIN (owner check for custo | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SHIPPING-API-009 | shipping | Admin list shipments | GET | `/api/v1/admin/shipments` | Yes | `order.read.all`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SHIPPING-API-010 | shipping | Admin create shipment | POST | `/api/v1/admin/shipments` | Yes | `order.cancel.any`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SHIPPING-API-011 | shipping | Admin set shipment status | POST | `/api/v1/admin/shipments/{shipmentId}/status` | Yes | `order.cancel.any`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SHIPPING-API-012 | shipping | Admin add tracking event | POST | `/api/v1/admin/shipments/{shipmentId}/tracking` | Yes | `order.cancel.any`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SHIPPING-API-013 | shipping | List serviceable pincodes (admin) | GET | `/api/v1/admin/serviceable-pincodes` | Yes | `order.read.all`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| SHIPPING-API-014 | shipping | Upsert serviceable pincode (admin) | PUT | `/api/v1/admin/serviceable-pincodes/{postalCode}` | Yes | `order.cancel.any`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| USER-API-001 | user | Get my profile | GET | `/api/v1/users/me` | Yes | Authenticated customer. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| USER-API-002 | user | Replace my profile (PUT) | PUT | `/api/v1/users/me` | Yes | Authenticated customer. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| USER-API-003 | user | Update my profile (PATCH) | PATCH | `/api/v1/users/me` | Yes | Authenticated customer. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| USER-API-004 | user | List my addresses | GET | `/api/v1/users/me/addresses` | Yes | Authenticated customer. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| USER-API-005 | user | Create address | POST | `/api/v1/users/me/addresses` | Yes | Authenticated customer. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| USER-API-006 | user | Get one address | GET | `/api/v1/users/me/addresses/{addressId}` | Yes | Authenticated owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| USER-API-007 | user | Update address | PUT | `/api/v1/users/me/addresses/{addressId}` | Yes | Authenticated owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| USER-API-008 | user | Delete address | DELETE | `/api/v1/users/me/addresses/{addressId}` | Yes | Authenticated owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| USER-API-009 | user | Set default address | PUT | `/api/v1/users/me/addresses/{addressId}/default` | Yes | Authenticated owner. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| USER-API-010 | user | Admin search customers | GET | `/api/v1/admin/customers` | Yes | `customer.read`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |
| USER-API-011 | user | Admin customer detail | GET | `/api/v1/admin/customers/{customerId}` | Yes | `customer.read`. | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | |

Total rows: 176. Update Result to PASS / FAIL / BLOCKED / NOT TESTED after each run. See [19-DEFECT-REPORTING-GUIDE](19-DEFECT-REPORTING-GUIDE.md) for failures and [20-FINAL-TESTING-REPORT-TEMPLATE](20-FINAL-TESTING-REPORT-TEMPLATE.md) for the summary.
