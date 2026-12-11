# 14 – Angular Frontend Integration Guide

This guide is based on the actual API contracts. It does not assume an Angular version or a
state library. Examples use the Angular standalone APIs and `HttpClient`.

## 1. Environment

`src/environments/environment.ts`:

```ts
export const environment = {
  production: false,
  apiBaseUrl: 'http://localhost:8080',
  razorpayScriptUrl: 'https://checkout.razorpay.com/v1/checkout.js'
};
```

Use one gateway URL for all three portals. Do not hardcode service ports.

## 2. Typed envelope

```ts
export interface ApiMeta {
  correlationId: string;
  page?: number;
  size?: number;
  totalElements?: number;
  totalPages?: number;
}

export interface ApiResponse<T> {
  data: T;
  meta: ApiMeta;
}

export interface ApiError {
  timestamp: string;
  status: number;
  code: string;
  message: string;
  path: string;
  correlationId: string;
  errors: { field: string; message: string }[];
}
```

Some endpoints return a Spring `Page` or a raw DTO. Type those separately:

```ts
export interface SpringPage<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
  empty: boolean;
}
```

## 3. Services

```ts
@Injectable({ providedIn: 'root' })
export class CatalogApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/api/v1`;

  browse(params: { page?: number; size?: number; q?: string; categoryId?: string }) {
    return this.http.get<ApiResponse<SpringPage<ProductSummary>>>(
      `${this.base}/products`, { params: { ...params } as any });
  }

  detail(id: string) {
    return this.http.get<ApiResponse<ProductDetail>>(`${this.base}/products/${id}`);
  }
}
```

Group services by area: `AuthApi`, `ProfileApi`, `CatalogApi`, `CartApi`, `OrderApi`,
`PaymentApi`, `SellerApi`, `InventoryApi`, `ShippingApi`, `NotificationApi`, `AdminApi`.

## 4. Interceptor: base URL, token, correlation

```ts
export const apiInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthStore);
  const base = environment.apiBaseUrl;

  let headers = req.headers
    .set('Accept', 'application/json')
    .set('X-Correlation-Id', crypto.randomUUID());

  const token = auth.accessToken();
  if (token && !req.url.startsWith('http')) {
    headers = headers.set('Authorization', `Bearer ${token}`);
  }

  const url = req.url.startsWith('http') ? req.url : `${base}${req.url}`;
  return next(req.clone({ url, headers }));
};
```

Register with `provideHttpClient(withInterceptors([apiInterceptor]))`.

Do not allow the browser to set `X-Caller-Service`, `X-Internal-Token` or `X-User-Id`; the
gateway strips them anyway.

## 5. Token storage and refresh

- Keep the access token in memory if possible; the refresh token in `sessionStorage` or a
  secure cookie managed by the backend (the backend does not set cookies today).
- Access token lifetime is 900 seconds.
- Refresh with `POST /api/v1/auth/refresh` and replace **both** tokens. The old refresh token
  is invalid after rotation.

```ts
@Injectable({ providedIn: 'root' })
export class AuthStore {
  private _access = signal<string | null>(null);
  private _refresh = signal<string | null>(sessionStorage.getItem('refreshToken'));
  private refreshing?: Observable<string>;

  accessToken() { return this._access(); }

  refreshAccess(): Observable<string> {
    if (this.refreshing) return this.refreshing;
    this.refreshing = this.http.post<ApiResponse<TokenResponse>>(
      `${environment.apiBaseUrl}/api/v1/auth/refresh`,
      { refreshToken: this._refresh() }
    ).pipe(
      tap(res => {
        this._access.set(res.data.accessToken);
        this._refresh.set(res.data.refreshToken);
        sessionStorage.setItem('refreshToken', res.data.refreshToken);
      }),
      map(res => res.data.accessToken),
      finalize(() => this.refreshing = undefined),
      shareReplay(1)
    );
    return this.refreshing;
  }
}
```

Retry a `401` once:

```ts
export const refreshInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthStore);
  const router = inject(Router);
  return next(req).pipe(
    catchError((err: HttpErrorResponse) => {
      if (err.status !== 401 || req.url.includes('/auth/refresh')) {
        return throwError(() => err);
      }
      return auth.refreshAccess().pipe(
        switchMap(token => next(req.clone({
          headers: req.headers.set('Authorization', `Bearer ${token}`)
        }))),
        catchError(refreshErr => {
          auth.logoutLocal();
          router.navigateByUrl('/login');
          return throwError(() => refreshErr);
        })
      );
    })
  );
};
```

Do not refresh on login, register, refresh, forgot and reset calls.

## 6. Route guards

```ts
export const authGuard: CanActivateFn = () => {
  const auth = inject(AuthStore);
  return auth.accessToken() ? true : inject(Router).createUrlTree(['/login']);
};

export const roleGuard = (roles: string[]): CanActivateFn => () => {
  const auth = inject(AuthStore);
  return roles.some(r => auth.roles().includes(r))
    ? true
    : inject(Router).createUrlTree(['/forbidden']);
};
```

Portal rules:

- Customer routes: `CUSTOMER` (SELLER users also have CUSTOMER in practice; gate on CUSTOMER).
- Seller routes: `SELLER` role **and** `GET /api/v1/sellers/me` returns `status: APPROVED`.
- Admin routes: `ADMIN`, `SUPER_ADMIN` or `SUPPORT`; hide money actions from SUPPORT.

## 7. Role-based navigation

```ts
const canSell = computed(() => this.auth.roles().includes('SELLER'));
const isStaff = computed(() => this.auth.roles().some(r => ['ADMIN','SUPER_ADMIN','SUPPORT'].includes(r)));
const isSuperAdmin = computed(() => this.auth.roles().includes('SUPER_ADMIN'));
```

Use permissions for buttons:

```ts
canModerate = computed(() => this.auth.permissions().includes('product.moderate'));
canDecideSeller = computed(() => this.auth.permissions().includes('seller.approve'));
canRefund = computed(() => this.auth.permissions().includes('refund.approve'));
```

Read permissions from `GET /api/v1/auth/me` after login and after a role change.

## 8. Error handling

```ts
export function extractError(err: unknown): string {
  const e = err as HttpErrorResponse;
  const body = e.error as ApiError | undefined;
  if (body?.errors?.length) return body.errors.map(x => `${x.field}: ${x.message}`).join('\n');
  return body?.message ?? e.message ?? 'Unexpected error';
}
```

Show `correlationId` in the support dialog and in the browser console. It is the fastest way
to find the server log line.

Special cases:

| Status | UI |
|---|---|
| 401 | Try one refresh, then go to login |
| 403 | "You do not have access" — do not retry |
| 404 | Empty state, not an error toast |
| 409 | Refresh the resource and show a conflict message |
| 422 | Show field errors next to the form fields |
| 429 | Show "Too many requests", respect `Retry-After` |
| 503 | "Service temporarily unavailable", offer retry |

## 9. Pagination

- Pages start at 0.
- Send `page` and `size`; maximum 100.
- Read totals from the envelope `meta` or the Spring page (`totalElements`, `totalPages`).
- Reset `page` to 0 when filters change.

```ts
load(page = 0) {
  this.catalog.browse({ page, size: 20, q: this.q })
    .subscribe(res => {
      this.items.set(res.data.content);
      this.total.set(res.data.totalElements);
    });
}
```

## 10. File and image uploads

There is **no** upload endpoint. The pattern is:

1. Get a pre-signed URL from your storage layer (not implemented in Slicko today).
2. Upload the file directly to object storage.
3. Send the returned object key to Slicko:
   - Product image: `POST /api/v1/seller/products/{id}/images` with `objectKey`, `contentType`,
     `sizeBytes`, `altText`, `sortOrder`, `primaryImage`.
   - Seller document: `POST /api/v1/sellers/me/documents` with `storageKey` and metadata.

Limits: product images `image/jpeg|png|webp`, max 5 MB. Keep the local preview until the
metadata call succeeds.

## 11. Checkout and payment

```ts
checkout(payload: CheckoutRequest, idempotencyKey: string) {
  return this.http.post<ApiResponse<CheckoutResponse>>(
    `${environment.apiBaseUrl}/api/v1/checkout`,
    payload,
    { headers: { 'Idempotency-Key': idempotencyKey } }
  );
}
```

Generate one idempotency key per checkout attempt and reuse it on retry. Do not generate a new
key for a network retry.

A replay returns the first `201` body. `status` stays `PAYMENT_PENDING` in that snapshot, even
after the order is `CONFIRMED`. Use the replay only to recover `orderId` and `payment` ids.
Read the live status from `GET /api/v1/orders/{orderId}`.

After checkout:

```ts
const options = {
  key: res.data.payment.checkoutKey,
  order_id: res.data.payment.gatewayOrderId,
  amount: res.data.payment.amountPaise,
  currency: res.data.payment.currency,
  name: 'Slicko',
  handler: (rzp: any) => {
    this.http.post(`${environment.apiBaseUrl}/api/v1/payments/${res.data.payment.paymentId}/verify`, {
      razorpayOrderId: rzp.razorpay_order_id,
      razorpayPaymentId: rzp.razorpay_payment_id,
      razorpaySignature: rzp.razorpay_signature
    }).subscribe(() => this.router.navigateByUrl(`/orders/${res.data.orderId}`));
  }
};
new (window as any).Razorpay(options).open();
```

Load the Razorpay script once, lazily, and handle the `payment.failed` callback by polling
`GET /api/v1/payments/{paymentId}`. Never send card data to Slicko.

## 12. Loading and empty states

- Use skeletons for lists, not spinners over the whole page.
- A `404` on a detail page shows "Not found", not a toast.
- An empty page shows a call to action (browse products, create a rule, etc.).
- Disable submit buttons while a request is in flight; checkout and refund buttons must be
  disabled after the first click until the response arrives.

## 13. Logout

```ts
logout() {
  const refreshToken = sessionStorage.getItem('refreshToken');
  this.http.post(`${environment.apiBaseUrl}/api/v1/auth/logout`, { refreshToken })
    .pipe(finalize(() => this.logoutLocal()))
    .subscribe({ error: () => {} });
}

logoutLocal() {
  sessionStorage.removeItem('refreshToken');
  this._access.set(null);
}
```

Call `/logout-all` from the "sign out of all devices" action. Clear cached user data,
permissions and paginated lists on logout.

## 14. Portal-specific gotchas

| Portal | Gotcha |
|---|---|
| Customer | Order list returns a raw Spring page, order detail returns an envelope |
| Customer | Cart validation must pass before checkout; show `blockingReasons` |
| Customer | A failed or timed-out checkout is compensated and the order is cancelled; read the order status before a retry (files 05, 07) |
| Customer | A checkout replay returns the original `PAYMENT_PENDING` snapshot, not the live `CONFIRMED` status; read `GET /api/v1/orders/{orderId}` |
| Seller | The JWT has no seller id; call `GET /api/v1/sellers/me` |
| Seller | Variants, images and attribute endpoints return raw JSON |
| Seller | Inventory stock `productId` is the catalog product UUID (same value the catalog returns); there is no seller stock list endpoint |
| Admin | Admin order queues return raw Spring pages |
| Admin | Admin payments return `{ items, page, size, totalElements }` inside `data` |
| Admin | `SUPPORT` can read but cannot approve, refund or cancel |
| All | `X-Correlation-Id` is echoed; keep it for support |
