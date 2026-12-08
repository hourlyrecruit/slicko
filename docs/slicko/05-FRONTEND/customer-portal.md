# Customer Portal (Angular)

**Application:** `slicko-customer` · **Primary users:** `CUSTOMER` (any authenticated user may browse)

**Purpose:** the storefront — discovery, product detail, cart, wishlist, checkout, payment, order history, tracking and account settings.

> **Design status:** the SLICKO UI/UX design file was **not available** when this document was written. Every screen below is specified from the business journeys in the architecture guide and from the backend contracts. **Layout, visual hierarchy, component composition and copy are `UI Design Pending`** and must not be treated as agreed design. No screen here is claimed to reproduce the supplied design.

**Related:** [catalog-service](../02-SERVICE-DOCUMENTATION/catalog-service.md) · [cart-service](../02-SERVICE-DOCUMENTATION/cart-service.md) · [order-service](../02-SERVICE-DOCUMENTATION/order-service.md) · [payment-service](../02-SERVICE-DOCUMENTATION/payment-service.md) · [api-contracts](../04-INTEGRATION/api-contracts.md)

## Table of contents

1. [Application structure](#1-application-structure)
2. [Routing and guards](#2-routing-and-guards)
3. [Global behaviour](#3-global-behaviour)
4. [Screen specifications](#4-screen-specifications)
5. [State and error conventions](#5-state-and-error-conventions)
6. [API dependency map](#6-api-dependency-map)
7. [Forms and validation](#7-forms-and-validation)
8. [Accessibility and responsive scope](#8-accessibility-and-responsive-scope)
9. [Open design questions](#9-open-design-questions)

---

## 1. Application structure

```text
frontend/
└── customer-portal/
    └── src/app/
        ├── core/
        │   ├── auth/            (AuthService, TokenStore, session signals)
        │   ├── interceptors/    (auth, correlationId, error, retry)
        │   ├── guards/          (authGuard, checkoutGuard)
        │   ├── api/             (generated/typed API clients per service)
        │   └── config/          (environment, feature flags)
        ├── shared/
        │   ├── components/      (button, input, modal, toast, empty-state, spinner)
        │   ├── pipes/           (paise, date, statusLabel)
        │   └── directives/
        ├── layout/
        │   ├── storefront-shell/ (header, search, cart badge, footer)
        │   └── account-shell/    (profile navigation)
        ├── features/
        │   ├── home/
        │   ├── catalog/          (listing, filters, search)
        │   ├── product/          (detail, variant selection)
        │   ├── cart/
        │   ├── wishlist/
        │   ├── checkout/         (address, review, payment)
        │   ├── orders/           (history, detail, tracking)
        │   ├── profile/          (account settings, addresses)
        │   ├── auth/             (login, register, forgot, reset, verify)
        │   └── seller-onboarding/ (application entry)
        ├── data-access/          (facades per feature)
        ├── models/               (view models)
        ├── app.routes.ts
        └── app.config.ts
```

Conventions:

| Concern | Rule |
|---|---|
| Components | Standalone, one concern per component, no business logic in templates |
| State | Signals for local state; a facade per feature holds server state and loading flags |
| HTTP | Typed clients in `core/api`; features never call `HttpClient` directly |
| Money | Received as paise integers; formatted by a `paise` pipe; never converted to float for arithmetic |
| Enums | Rendered through a label map; unknown values fall back to a readable form rather than crashing |
| Errors | Normalised by an interceptor into a shape the UI can render |

## 2. Routing and guards

| Route | Screen | Guard | Notes |
|---|---|---|---|
| `/` | Home | none | Public |
| `/products` | Product listing | none | Query params drive filters |
| `/products/:slug` | Product detail | none | Slug preferred over ID for sharing |
| `/search` | Search results | none | `?q=` |
| `/cart` | Cart | `authGuard` | Guests are redirected to login with a return URL |
| `/wishlist` | Wishlist | `authGuard` | — |
| `/checkout` | Checkout (address + review) | `authGuard` + `checkoutGuard` | `checkoutGuard` requires a non-empty cart |
| `/checkout/payment` | Payment | `authGuard` + `checkoutGuard` | Requires a created order in state |
| `/order-success/:orderId` | Order confirmation | `authGuard` | Polls payment status until terminal |
| `/orders` | Order history | `authGuard` | — |
| `/orders/:orderId` | Order detail | `authGuard` | Ownership enforced by the API |
| `/orders/:orderId/tracking` | Tracking | `authGuard` | — |
| `/account` | Account settings | `authGuard` | — |
| `/account/addresses` | Address list | `authGuard` | — |
| `/account/addresses/new` | Add address | `authGuard` | — |
| `/account/addresses/:id/edit` | Edit address | `authGuard` | — |
| `/login`, `/register`, `/forgot-password`, `/reset-password`, `/verify-email` | Auth | `guestGuard` | Redirect authenticated users home |
| `/sell` | Seller application entry | `authGuard` | Explains the approval requirement |
| `**` | Not found | none | — |

Guard behaviour:

- `authGuard` checks for a non-expired access token, attempts one silent refresh, then redirects to `/login?returnUrl=…`.
- `checkoutGuard` also confirms the cart is non-empty and that no line is blocking, otherwise it sends the user to `/cart`.
- Route-level role checks are minimal in this portal: only `CUSTOMER`-capable users check out. An approved seller using the customer portal is still a customer for buying.

## 3. Global behaviour

| Behaviour | Detail |
|---|---|
| Session | Access token in memory; refresh token handled by a secure cookie or memory with silent refresh `Proposed`. Neither is stored in `localStorage` |
| 401 handling | One silent refresh attempt; on failure, sign out and redirect with a return URL |
| 403 handling | Show a permission message, not a raw error |
| 404 handling | Show "not found" for the resource, not a stack trace |
| Correlation | The interceptor generates an `X-Correlation-Id` per user action and keeps it for retries of that action |
| Retries | GET requests retry once on network error; POST/PUT/PATCH/DELETE never auto-retry except checkout, which reuses its idempotency key |
| Timeout | 15 s client timeout with a retry affordance |
| Idempotency | Checkout generates one `Idempotency-Key` per checkout attempt and reuses it on retry |
| Money display | `₹2,499.00` from `249900`; no client-side recomputation of totals except an indicative cart display labelled as such |
| Toasts | Success and failure toasts are short and never contain internal codes |

## 4. Screen specifications

Every screen below lists the same fields. `UI Design Pending` applies to layout and visual detail throughout.

### 4.1 Home

| Aspect | Detail |
|---|---|
| Purpose | Introduce the marketplace and route visitors into browsing |
| Route | `/` |
| Components | `HomeHero`, `CategoryStrip`, `ProductCarousel`, `SellerSpotlight` `UI Design Pending` |
| UI elements | Hero, category tiles, featured products, promotional band |
| User actions | Browse a category, open a product, search |
| Forms | None |
| Loading | Skeleton tiles per section |
| Empty | Section hidden if it has no data; never an empty shell |
| Error | Section-level fallback with retry; the rest of the page still renders |
| APIs | `GET /api/v1/categories`, `GET /api/v1/products?sort=newest&size=12` |
| Auth | Public |
| Navigation | → listing, product detail, search, login |

### 4.2 Product listing

| Aspect | Detail |
|---|---|
| Purpose | Browse and narrow products from all sellers |
| Route | `/products?categoryId=&brandId=&minPricePaise=&maxPricePaise=&sort=&page=` |
| Components | `FilterPanel`, `ProductGrid`, `ProductCard`, `Pagination`, `SortSelect`, `ActiveFilterChips` |
| UI elements | Filters, sort control, result count, grid/list toggle `UI Design Pending` |
| User actions | Filter, sort, paginate, open a product, add to cart from a card |
| Forms | Filter form (no validation beyond numeric range sanity) |
| Loading | Skeleton cards matching the grid |
| Empty | "No products match these filters" with a clear-filters action |
| Error | Inline error with retry; filters remain usable |
| APIs | `GET /api/v1/products` with filters; `GET /api/v1/categories`; `GET /api/v1/brands` |
| Auth | Public; "add to cart" requires login and redirects if absent |
| Navigation | → product detail, cart, search |

Behaviour notes:

- Filters are reflected in the URL so a listing is shareable and back/forward works.
- Changing a filter resets `page` to `0`.
- The price filter uses paise in the query even though the UI shows rupees.
- `availabilityHint` is shown as a soft badge ("In stock", "Low stock"), never as a guaranteed number.

### 4.3 Product detail

| Aspect | Detail |
|---|---|
| Purpose | Decide on a specific SKU and add it to the cart or wishlist |
| Route | `/products/:slug` |
| Components | `Gallery`, `VariantSelector`, `PriceBlock`, `SellerCard`, `QuantityStepper`, `AddToCartBar`, `WishlistToggle`, `DescriptionTabs` |
| UI elements | Images with thumbnails, variant options, MRP and selling price, seller name, returnability note, quantity, primary and secondary actions |
| User actions | Change variant, change quantity, add to cart, save to wishlist, share |
| Forms | Variant + quantity selection; quantity 1–10 |
| Loading | Skeleton with image placeholder and disabled actions |
| Empty | Not applicable; an unavailable product shows "currently unavailable" with a wishlist action |
| Error | `404` state with a link back to the listing |
| APIs | `GET /api/v1/products/{productId}` or `/products/slug/{slug}`; `POST /api/v1/cart/items`; `POST /api/v1/wishlist/items`; optional `GET /internal/v1/inventory/availability` through the gateway-exposed hint `Proposed` |
| Auth | Public to view; cart and wishlist require login |
| Navigation | → cart, wishlist, listing, seller products |

Rules:

- Price shown is the selected variant's `pricePaise`; MRP is struck through only when greater.
- If the seller is not eligible or the product is inactive, the detail API returns `404` and the UI shows unavailable.
- "Add to cart" posts only `sku` and `quantity`; the server decides price and seller.
- Stock is not displayed as an exact number in the MVP.

### 4.4 Cart

| Aspect | Detail |
|---|---|
| Purpose | Review the basket before checkout, with problems visible early |
| Route | `/cart` |
| Components | `CartLineList`, `CartLine`, `QuantityStepper`, `SellerGroupHeader`, `CartSummary`, `StaleLineAlert`, `EmptyCart` |
| UI elements | Lines grouped by seller, per-line validation badge, remove action, subtotal, checkout button |
| User actions | Change quantity, remove a line, clear the cart, validate, proceed to checkout |
| Forms | Quantity 1–10 per line |
| Loading | Skeleton rows; summary shown as placeholders |
| Empty | Illustration, short copy, "Start shopping" |
| Error | Per-line errors where possible; a page-level error only if the cart cannot load |
| APIs | `GET /api/v1/cart`, `PUT /api/v1/cart/items/{sku}`, `DELETE /api/v1/cart/items/{sku}`, `DELETE /api/v1/cart`, `POST /api/v1/cart/validate` |
| Auth | Required |
| Navigation | → product detail, checkout, wishlist |

Rules:

- The cart total shown is **indicative**; the label says so `Proposed`. The authoritative total appears at checkout.
- A line with `PRODUCT_INACTIVE`, `SELLER_INELIGIBLE` or `STALE_PRICE` blocks checkout with a clear explanation and a remove action.
- `OUT_OF_STOCK` blocks that line and offers removal; other lines can still proceed.
- Validation runs automatically on entering the cart and on demand.

### 4.5 Wishlist

| Aspect | Detail |
|---|---|
| Purpose | Keep products for later |
| Route | `/wishlist` |
| Components | `WishlistGrid`, `WishlistCard`, `MoveToCartAction` |
| UI elements | Saved products with name, price, image and actions |
| User actions | Move to cart, remove, open product |
| Loading | Skeleton grid |
| Empty | "Nothing saved yet" with a browse action |
| Error | Inline retry |
| APIs | `GET /api/v1/wishlist`, `POST /api/v1/wishlist/items`, `DELETE /api/v1/wishlist/items/{sku}`, `POST /api/v1/wishlist/items/{sku}/move-to-cart` |
| Auth | Required |
| Navigation | → product, cart |

### 4.6 Checkout — address and review

| Aspect | Detail |
|---|---|
| Purpose | Choose a delivery address and confirm the order before payment |
| Route | `/checkout` |
| Components | `AddressSelector`, `AddressForm`, `OrderReviewList`, `SellerGroupSummary`, `AmountSummary`, `PlaceOrderBar` |
| UI elements | Saved addresses with a default marker, "add new address", per-seller item review, subtotal, tax, shipping, total, place-order action |
| User actions | Select or add an address, edit an address, review items, place the order |
| Forms | Address form (see §7); review has no input beyond selection |
| Loading | Disabled place-order button with a spinner while the order is created |
| Empty | If the cart is empty, redirect to `/cart` |
| Error | Field-level validation on address; order-level error with a specific message and retry |
| APIs | `GET/POST /api/v1/users/me/addresses`, `POST /api/v1/checkout`, `GET /api/v1/cart/checkout-lines` |
| Auth | Required |
| Navigation | → payment, cart |

Rules:

- The checkout request sends `addressId`, the lines from the cart, and one idempotency key per attempt.
- Totals shown before placing the order are estimates; the created order's amounts are authoritative.
- If the API returns `409 INSUFFICIENT_STOCK`, the UI marks the affected lines and offers to return to the cart.
- If the API returns `422 SELLER_NOT_ELIGIBLE` or `422 CHECKOUT_VALIDATION_FAILED`, the UI explains which line and why.
- A seller order that will be `PLATFORM_ARRANGED` is indicated in the review as "delivered by Slicko logistics" `Proposed` wording.

### 4.7 Checkout — payment

| Aspect | Detail |
|---|---|
| Purpose | Collect payment for the created order |
| Route | `/checkout/payment` |
| Components | `PaymentSummary`, `RazorpayLauncher`, `PaymentStatusPoller`, `PaymentFailurePanel` |
| UI elements | Amount, order number, pay action, method note, security note |
| User actions | Pay, retry, cancel and return to cart/order |
| Forms | None in the portal; card details are entered inside the Razorpay widget |
| Loading | Disabled pay action while the gateway opens; polling state after return |
| Empty | If no order exists in state, redirect to `/checkout` |
| Error | Failure panel with retry and "try another method" |
| APIs | `POST /api/v1/payments/{paymentId}/verify`, `GET /api/v1/payments/{paymentId}` |
| Auth | Required |
| Navigation | → order success, order detail |

Rules:

- **COD is not offered.** There is no payment-method selector for cash.
- After the widget returns, the portal verifies the signature and then polls payment status until `CAPTURED`, `FAILED` or a timeout.
- The order is only shown as confirmed when the API says so; a client-side success screen never overrides the server.
- If verification fails, the UI explains that payment could not be confirmed and offers retry; it does not claim success.

### 4.8 Order success

| Aspect | Detail |
|---|---|
| Purpose | Confirm the outcome and set expectations |
| Route | `/order-success/:orderId` |
| Components | `OrderConfirmationHeader`, `OrderSummaryCard`, `SellerOrderAccordion`, `NextStepsPanel` |
| UI elements | Order number, status, amounts, seller breakdown, estimated delivery, links to track and continue shopping |
| User actions | View order, track, continue shopping |
| Loading | Polls until the order reaches a terminal payment state or 30 s elapses `Proposed` |
| Empty | Not applicable |
| Error | If the order is not found, show a safe message and a link to order history |
| APIs | `GET /api/v1/orders/{orderId}` |
| Auth | Required |
| Navigation | → order detail, tracking, home |

### 4.9 Order history

| Aspect | Detail |
|---|---|
| Purpose | Find past and current orders |
| Route | `/orders?status=&page=` |
| Components | `OrderList`, `OrderCard`, `StatusBadge`, `FilterTabs` |
| UI elements | Order number, date, total, status, item thumbnails, actions |
| User actions | Filter by status, open an order, track, cancel where eligible |
| Loading | Skeleton cards |
| Empty | "No orders yet" with a shop action |
| Error | Inline retry |
| APIs | `GET /api/v1/orders` |
| Auth | Required |
| Navigation | → order detail, tracking |

### 4.10 Order detail

| Aspect | Detail |
|---|---|
| Purpose | See everything about one order, per seller |
| Route | `/orders/:orderId` |
| Components | `OrderHeader`, `SellerOrderPanel`, `ItemList`, `AmountBreakdown`, `AddressCard`, `ActionBar`, `StatusTimeline` |
| UI elements | Status per seller order, items with snapshots, tracking link per shipment, cancel action when eligible, refund status |
| User actions | Cancel an eligible seller order, request a return for a delivered item, open tracking, contact support `Proposed` |
| Forms | Cancellation reason select + optional note; return reason select + quantity |
| Loading | Skeleton sections |
| Empty | Not applicable |
| Error | `404` state |
| APIs | `GET /api/v1/orders/{orderId}`, `POST /api/v1/orders/{orderId}/cancel`, `POST /api/v1/orders/{orderId}/returns`, `GET /api/v1/orders/{orderId}/tracking` |
| Auth | Required |
| Navigation | → tracking, orders, cart |

Rules:

- Amounts and item names come from the order snapshots, not from the catalogue.
- Cancellation is offered only where the API would accept it; the UI hides it for shipped seller orders.
- A return action appears only for delivered items and explains the window once PD-12 is decided.

### 4.11 Order tracking

| Aspect | Detail |
|---|---|
| Purpose | Show where each shipment is |
| Route | `/orders/:orderId/tracking` |
| Components | `ShipmentTimeline`, `CarrierCard`, `DeliveryEstimate` |
| UI elements | Per-seller shipment cards, carrier, tracking number, event timeline newest first, estimated delivery |
| User actions | Copy tracking number, open carrier URL when present |
| Loading | Skeleton timeline |
| Empty | "Preparing for dispatch" when no shipment exists yet |
| Error | Inline retry; other shipments still render |
| APIs | `GET /api/v1/orders/{orderId}/tracking` |
| Auth | Required |
| Navigation | → order detail |

### 4.12 Account settings

| Aspect | Detail |
|---|---|
| Purpose | Manage profile, contact details and preferences |
| Route | `/account` |
| Components | `ProfileForm`, `PasswordForm`, `NotificationPreferenceForm`, `AddressBookLink` |
| UI elements | Name fields, phone, marketing and update preferences, change-password section |
| User actions | Save profile, change password, update preferences |
| Forms | Profile (see §7), password (current + new + confirm), preferences (toggles) |
| Loading | Disabled save with inline spinner |
| Empty | Not applicable |
| Error | Field errors inline; a generic banner for server failures |
| APIs | `GET/PUT /api/v1/users/me`, `POST /api/v1/auth/password/change`, `GET/PUT /api/v1/notification-preferences` |
| Auth | Required |
| Navigation | → addresses, orders |

Note: email is displayed read-only in the MVP because changing it requires re-verification, which is not in scope (`Proposed`).

### 4.13 Address book

| Aspect | Detail |
|---|---|
| Purpose | Maintain delivery addresses and the default |
| Route | `/account/addresses`, `/account/addresses/new`, `/account/addresses/:id/edit` |
| Components | `AddressList`, `AddressCard`, `AddressForm`, `DefaultToggle`, `DeleteConfirm` |
| UI elements | Address cards with default badge, edit, delete, set-default |
| User actions | Add, edit, delete, set default |
| Forms | Address form (see §7) |
| Loading | Skeleton cards |
| Empty | "No addresses yet" with an add action |
| Error | Inline form errors; delete failure shows a toast and keeps the card |
| APIs | `GET/POST /api/v1/users/me/addresses`, `PUT/DELETE /api/v1/users/me/addresses/{id}`, `PUT /api/v1/users/me/addresses/{id}/default` |
| Auth | Required |
| Navigation | → checkout, account |

### 4.14 Authentication screens

| Screen | Route | Components | Rules |
|---|---|---|---|
| Login | `/login` | `LoginForm` | Email + password; generic failure message; lockout message with wait guidance |
| Register | `/register` | `RegisterForm` | Names, email, password, confirm; password rules shown inline; no role selection exists |
| Forgot password | `/forgot-password` | `ForgotForm` | Always shows the same confirmation, regardless of whether the email exists |
| Reset password | `/reset-password?token=` | `ResetForm` | Token from the link; new password + confirm; expired token state |
| Verify email | `/verify-email?token=` | `VerifyPanel` | Success, already-used and expired states; resend action |
| Seller application entry | `/sell` | `SellIntro` | Explains that admin approval is required; routes an authenticated user to the seller application form |

Auth screens have no `UI Design Pending` exemption: their fields and behaviours are contract-driven, but their visual design is still unconfirmed.

## 5. State and error conventions

| State | Pattern |
|---|---|
| Loading | Skeleton matching the final layout; never a full-page spinner for a section |
| Empty | Short, specific copy plus the action that resolves it |
| Error | Inline message with a retry action; a persistent banner only for session-level failures |
| Partial failure | Render what succeeded; mark the failed section |
| Optimistic update | Only for cart quantity, rolled back on failure |
| Disabled actions | Explain why on hover or in helper text, never silently disabled |

Error mapping:

| API condition | UI message |
|---|---|
| `401` | "Your session expired. Please sign in again." |
| `403` | "You do not have access to this action." |
| `404` | "We could not find that item." |
| `409 INSUFFICIENT_STOCK` | "Some items are no longer available." + affected lines |
| `409 CANCELLATION_NOT_ALLOWED` | "This seller order can no longer be cancelled." |
| `422 VALIDATION_ERROR` | Field-level messages |
| `422 SELLER_NOT_ELIGIBLE` | "This seller cannot currently accept orders." |
| `429` | "Too many attempts. Try again in a moment." with `Retry-After` |
| `503` | "A service is temporarily unavailable. Try again." |

## 6. API dependency map

| Feature | Endpoints |
|---|---|
| Home / listing / detail | `GET /api/v1/products`, `/products/{id}`, `/products/slug/{slug}`, `/products/search`, `/categories`, `/brands` |
| Auth | `/auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout`, `/auth/password/forgot`, `/auth/password/reset`, `/auth/verify/email`, `/auth/me` |
| Profile and addresses | `/users/me`, `/users/me/addresses…` |
| Cart | `/cart`, `/cart/items…`, `/cart/validate`, `/cart/checkout-lines` |
| Wishlist | `/wishlist`, `/wishlist/items…` |
| Checkout | `POST /checkout` |
| Payment | `/payments/{id}`, `/payments/{id}/verify` |
| Orders | `/orders`, `/orders/{id}`, `/orders/{id}/cancel`, `/orders/{id}/returns`, `/orders/{id}/tracking` |
| Preferences | `/notification-preferences` |

## 7. Forms and validation

| Form | Fields | Client rules | Server rules |
|---|---|---|---|
| Register | firstName, lastName, email, password, confirm | 1–60 names; valid email; password ≥ 10 with upper, lower, digit, symbol; confirm matches | Same policy enforced server-side; duplicate email → `409` |
| Login | email, password | Required, valid email shape | Generic failure; lockout after 5 |
| Address | recipient, phone, line1, line2, landmark, city, state, postalCode, type, makeDefault | Recipient 1–80; phone 8–20 digits with optional `+`; line1 5–200; postal 4–10 digits; state and city required | Same; max 10 addresses |
| Profile | firstName, lastName, displayName, phone | 1–60 / 1–80; phone as above | Same |
| Change password | current, new, confirm | New follows policy; differs from current; confirm matches | Current verified server-side |
| Cart quantity | quantity | 1–10 | 1–10 |
| Checkout | addressId, lines | Address required; at least one line | Full revalidation; prices and sellers server-side |
| Cancellation | reasonCode, note | Reason required; note ≤ 500 | Reason code from allowlist |
| Return | reasonCode, quantity, note | Quantity ≤ ordered; reason required | Window and duplicate rules |

Validation pattern: validate on blur and on submit, not on every keystroke; show a summary at the top of long forms; never clear user input on a server error.

## 8. Accessibility and responsive scope

| Concern | Rule |
|---|---|
| Keyboard | All actions reachable; visible focus; no keyboard trap in dialogs |
| Labels | Every input has a programmatic label; errors are linked with `aria-describedby` |
| Images | Alt text from `altText` when present, otherwise a descriptive fallback |
| Colour | Status is never conveyed by colour alone; a label accompanies every badge |
| Motion | Respect `prefers-reduced-motion` |
| Responsive | Mobile web supported for the storefront and checkout `Proposed` (PD-33); desktop-first is the fallback |
| Touch targets | Minimum 44×44 px for primary actions on mobile `Proposed` |

## 9. Open design questions

| ID | Question | Status |
|---|---|---|
| PD-30 | The design file was unavailable; screens are functional specifications only | `Pending Decision` |
| PD-33 | Full mobile-web support at launch versus desktop-first | `Open – Proposed` |
| — | Visual identity, typography and colour tokens | `UI Design Pending` |
| — | Empty-state illustrations and copy tone | `UI Design Pending` |
| — | Whether the storefront needs a persistent search bar on mobile | `UI Design Pending` |
