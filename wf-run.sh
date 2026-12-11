#!/usr/bin/env bash
set -u
export MSYS2_ARG_CONV_EXCL='*'
AUTH=http://localhost:8081
USER=http://localhost:8082
SELLER=http://localhost:8083
CATALOG=http://localhost:8084
INVENTORY=http://localhost:8085
CART=http://localhost:8086
ORDER=http://localhost:8087
PAYMENT=http://localhost:8088
PASS='StubPass12345!Xy'
TS=$(date +%s)
CUST_EMAIL="wf1cust.$TS@test.local"
SELL_EMAIL="wf1seller.$TS@test.local"
ADMIN_EMAIL="wf1admin.$TS@test.local"
LOG=wf-results.jsonl
: > "$LOG"
rec() { printf '%s %s %s %s\n' "$1" "$2" "$3" "$4" | tee -a "$LOG"; }
jget() { python pyjq.py "$1"; }
call() { # label method url token body expect
  local label=$1 method=$2 url=$3 tok=$4 body=${5:-} expect=${6:-}
  local out code resp
  if [ -n "$body" ]; then
    out=$(curl -s -m 40 -X "$method" "$url" -H "Content-Type: application/json" ${tok:+-H "Authorization: Bearer $tok"} -d "$body" -w $'\n%{http_code}')
  else
    out=$(curl -s -m 40 -X "$method" "$url" ${tok:+-H "Authorization: Bearer $tok"} -w $'\n%{http_code}')
  fi
  code=$(printf '%s' "$out" | tail -n1)
  resp=$(printf '%s' "$out" | sed '$d')
  LAST_RESP=$resp; LAST_CODE=$code
  local has_token=no; case "$resp" in *accessToken*) has_token=yes;; esac
  if [ -n "$expect" ] && [ "$code" != "$expect" ]; then
    rec "$label" "$method" "$code" "MISMATCH expect=$expect body=${resp:0:260}"
  else
    rec "$label" "$method" "$code" "tok=$has_token body=${resp:0:260}"
  fi
}
data() { printf '%s' "$LAST_RESP" | python pyjq.py "$1"; }

echo "=== WF-1 customer ==="
call AUTH-API-001 POST $AUTH/api/v1/auth/register "" "{\"email\":\"$CUST_EMAIL\",\"password\":\"$PASS\",\"firstName\":\"Asha\",\"lastName\":\"Test\"}" 201
CUST_TOKEN=$(data data.accessToken); CUST_ID=$(data data.userId); CUST_STATUS=$(data data.status)
echo "cust status=$CUST_STATUS id=$CUST_ID"
# resend verification issues a new token (log carries only first 3 keys of the mail line)
call AUTH-API-011 POST $AUTH/api/v1/auth/verify/email/resend "$CUST_TOKEN" "" 204
sleep 2
TOK=""
for i in 1 2 3 4 5 6 7 8 9 10; do
  TOK=$(timeout 20 docker logs slicko-auth-service-1 --since 3m 2>/dev/null | grep -F "would send email to $CUST_EMAIL" | tail -1 | grep -oE 'token=[0-9a-f-]{36}' | tail -1 | cut -d= -f2)
  [ -n "$TOK" ] && break; sleep 3
done
echo "verify-token-found=$([ -n "$TOK" ] && echo yes || echo no)"
if [ -n "$TOK" ]; then call AUTH-API-010 POST $AUTH/api/v1/auth/verify/email "" "{\"token\":\"$TOK\"}" 200; fi
call AUTH-API-002 POST $AUTH/api/v1/auth/login "" "{\"email\":\"$CUST_EMAIL\",\"password\":\"$PASS\"}" 200
CUST_TOKEN=$(data data.accessToken)
call AUTH-API-003 GET $AUTH/api/v1/auth/me "$CUST_TOKEN" "" 200
echo "me verified=$(data data.emailVerified) status=$(data data.status) roles=$(data data.roles)"
call USER-API-001 GET $USER/api/v1/users/me "$CUST_TOKEN" "" 200
if [ "$LAST_CODE" = "200" ]; then
  PDATA=$(printf '%s' "$LAST_RESP" | python pyjq.py data)
  case "$PDATA" in *firstName*) echo "profile-exists=yes";; *) echo "profile-exists=no";; esac
else
  call USER-API-002 PUT $USER/api/v1/users/me "$CUST_TOKEN" '{"firstName":"Asha","lastName":"Test","displayName":"Asha Test","phone":"9876543210","marketingOptIn":true}' 200
fi
call USER-API-005 POST $USER/api/v1/users/me/addresses "$CUST_TOKEN" '{"recipientName":"Asha Test","phone":"9876543210","line1":"12 MG Road","city":"Pune","state":"Maharashtra","postalCode":"411001","makeDefault":true}' 201
ADDR_ID=$(data data.addressId); [ -z "$ADDR_ID" ] && ADDR_ID=$(data data.id)
echo "addressId=$ADDR_ID"

echo "=== WF-2 seller ==="
call AUTH-API-001-seller POST $AUTH/api/v1/auth/register "" "{\"email\":\"$SELL_EMAIL\",\"password\":\"$PASS\",\"firstName\":\"Ravi\",\"lastName\":\"Seller\"}" 201
SELLER_TOKEN=$(data data.accessToken); SELLER_USER_ID=$(data data.userId)
call SELLER-API-001 POST $SELLER/api/v1/sellers/apply "$SELLER_TOKEN" "{\"businessName\":\"Asha Stores\",\"legalName\":\"Asha Stores Pvt Ltd\",\"businessType\":\"PRIVATE_LIMITED\",\"contactEmail\":\"$SELL_EMAIL\",\"contactPhone\":\"+919876543210\",\"gstin\":\"27ABCDE1234F1Z5\",\"address\":{\"line1\":\"1 Market Street\",\"city\":\"Pune\",\"state\":\"Maharashtra\",\"postalCode\":\"411001\",\"countryCode\":\"IN\"},\"documents\":[{\"documentType\":\"GST_CERTIFICATE\",\"storageKey\":\"sellers/test/gst.pdf\",\"fileName\":\"gst.pdf\",\"contentType\":\"application/pdf\",\"sizeBytes\":10240}]}" 201
SELLER_ID=$(data data.sellerId); APP_ID=$(data data.applicationId); DOC_ID=$(data data.documents.0.documentId)
echo "sellerId=$SELLER_ID applicationId=$APP_ID docId=$DOC_ID"
call SELLER-API-005 POST $SELLER/api/v1/sellers/me/documents "$SELLER_TOKEN" '{"documentType":"PAN_CARD","storageKey":"sellers/test/pan.pdf","fileName":"pan.pdf","contentType":"application/pdf","sizeBytes":8192}' 201
DOC2_ID=$(data data.documentId); [ -z "$DOC2_ID" ] && DOC2_ID=$(data data.id)
echo "doc2Id=$DOC2_ID"

echo "=== admin bootstrap (local DB only) ==="
HASH=$(python -c "import bcrypt;print(bcrypt.hashpw(b'StubPass12345!Xy',bcrypt.gensalt(rounds=12)).decode())")
echo "hash-len=${#HASH}"
timeout 30 docker exec slicko-postgres-1 psql -U postgres -d auth_db -v ON_ERROR_STOP=1 -At -c "
WITH u AS (INSERT INTO users(email,password_hash,status,email_verified) VALUES ('$ADMIN_EMAIL','$HASH','ACTIVE',true) ON CONFLICT (email) DO UPDATE SET password_hash=EXCLUDED.password_hash, status='ACTIVE', email_verified=true RETURNING id)
INSERT INTO user_roles(user_id,role_id) SELECT id,1 FROM u ON CONFLICT DO NOTHING;
SELECT id FROM users WHERE email='$ADMIN_EMAIL';" 2>&1 | tail -2
call AUTH-API-002-admin POST $AUTH/api/v1/auth/login "" "{\"email\":\"$ADMIN_EMAIL\",\"password\":\"$PASS\"}" 200
ADMIN_TOKEN=$(data data.accessToken)
call AUTH-API-003-admin GET $AUTH/api/v1/auth/me "$ADMIN_TOKEN" "" 200
echo "admin roles=$(data data.roles)"

echo "=== WF-2 approval ==="
call SELLER-API-012 PUT $SELLER/api/v1/admin/sellers/$SELLER_ID/documents/$DOC_ID/review "$ADMIN_TOKEN" '{"status":"VERIFIED"}' 200
call SELLER-API-013 POST $SELLER/api/v1/admin/sellers/$SELLER_ID/approve "$ADMIN_TOKEN" '{"note":"Documents verified"}' 200
sleep 3
call AUTH-API-002-seller POST $AUTH/api/v1/auth/login "" "{\"email\":\"$SELL_EMAIL\",\"password\":\"$PASS\"}" 200
SELLER_TOKEN=$(data data.accessToken)
call AUTH-API-003-seller GET $AUTH/api/v1/auth/me "$SELLER_TOKEN" "" 200
echo "seller roles after approval=$(data data.roles)"
call SELLER-API-018 GET $SELLER/api/v1/admin/sellers/$SELLER_ID/history "$ADMIN_TOKEN" "" 200

echo "=== WF-3 product ==="
SLUG="wf$TS"
call CATALOG-API-005 POST $CATALOG/api/v1/admin/categories "$ADMIN_TOKEN" "{\"name\":\"Test Shoes $TS\",\"slug\":\"test-shoes-$TS\",\"description\":\"Local test category\"}" 201
CAT_ID=$(data data.categoryId)
call CATALOG-API-007 POST $CATALOG/api/v1/admin/brands "$ADMIN_TOKEN" "{\"name\":\"TestBrand $TS\",\"slug\":\"testbrand-$TS\",\"description\":\"Local test brand\"}" 201
BRAND_ID=$(data data.brandId)
call CATALOG-API-034 POST $CATALOG/api/v1/admin/product-attributes "$ADMIN_TOKEN" "{\"name\":\"Shoe Size\",\"code\":\"shoe_size\",\"dataType\":\"TEXT\",\"categoryId\":\"$CAT_ID\",\"filterable\":true}" 201
ATTR_ID=$(data data.attributeId); [ -z "$ATTR_ID" ] && ATTR_ID=$(data data.id)
echo "cat=$CAT_ID brand=$BRAND_ID attr=$ATTR_ID"
call CATALOG-API-013 POST $CATALOG/api/v1/seller/products "$SELLER_TOKEN" "{\"categoryId\":\"$CAT_ID\",\"brandId\":\"$BRAND_ID\",\"name\":\"Test Runner Shoes $TS\",\"slug\":\"test-runner-$TS\",\"shortDescription\":\"Lightweight runner\",\"description\":\"Local test product description\",\"taxRateBps\":1200,\"taxCode\":\"GST12\",\"isReturnable\":true}" 201
PRODUCT_ID=$(data data.productId); PROD_SELLER=$(data data.sellerId); PROD_STATUS=$(data data.status)
echo "productId=$PRODUCT_ID sellerId-field=$PROD_SELLER status=$PROD_STATUS"
SELLER_UUID_RULE="$PROD_SELLER"
call CATALOG-API-019 POST $CATALOG/api/v1/seller/products/$PRODUCT_ID/variants "$SELLER_TOKEN" '{"sku":"STUB-SKU-RED","variantName":"Red / UK 9","pricePaise":10000,"mrpPaise":12000,"currency":"INR","taxRateBps":1200,"weightGrams":800,"defaultVariant":true}' 201
VARIANT_ID=$(data data.variantId); [ -z "$VARIANT_ID" ] && VARIANT_ID=$(data data.id)
echo "variantId=$VARIANT_ID"
call CATALOG-API-025 POST $CATALOG/api/v1/seller/products/$PRODUCT_ID/images "$SELLER_TOKEN" "{\"objectKey\":\"products/wf$TS/red.jpg\",\"altText\":\"Red runner\",\"sortOrder\":0,\"primaryImage\":true,\"contentType\":\"image/jpeg\",\"sizeBytes\":20480}" 201
call CATALOG-API-030 POST $CATALOG/api/v1/seller/products/$PRODUCT_ID/attributes "$SELLER_TOKEN" "{\"attributeId\":\"$ATTR_ID\",\"value\":\"UK 9\"}" ""
echo "attr-save code=$LAST_CODE body=${LAST_RESP:0:200}"
call CATALOG-API-017 POST $CATALOG/api/v1/seller/products/$PRODUCT_ID/submit "$SELLER_TOKEN" '{}' 200
call CATALOG-API-041 POST $CATALOG/api/v1/admin/products/$PRODUCT_ID/approve "$ADMIN_TOKEN" '{"note":"Approved for local test"}' 200
echo "approve status=$(data data.status)"
call CATALOG-API-010 GET $CATALOG/api/v1/products/$PRODUCT_ID "" "" 200
echo "detail sellerId=$(data data.sellerId) minPrice=$(data data.minPricePaise)"
call CATALOG-API-009 GET "$CATALOG/api/v1/products?categoryId=$CAT_ID" "" "" 200
call CATALOG-API-044 GET $CATALOG/api/v1/admin/products/$PRODUCT_ID/moderation-history "$ADMIN_TOKEN" "" 200

echo "=== WF-4 inventory ==="
call INVENTORY-API-001 POST $INVENTORY/api/v1/inventory "$SELLER_TOKEN" "{\"productId\":\"$PRODUCT_ID\",\"sellerId\":\"$SELLER_UUID_RULE\",\"sku\":\"STUB-SKU-RED\",\"initialQuantity\":10,\"lowStockThreshold\":2}" 201
INV_ID=$(data data.id); echo "inventoryId=$INV_ID total=$(data data.totalQuantity) avail=$(data data.availableQuantity)"
call INVENTORY-API-004 GET "$INVENTORY/api/v1/inventory/availability?productId=$PRODUCT_ID&sellerId=$SELLER_UUID_RULE&quantity=1" "$SELLER_TOKEN" "" 200
echo "availability available=$(data data.available) qty=$(data data.availableQuantity)"
call INVENTORY-API-006 GET $INVENTORY/api/v1/inventory/movements/inventory/$INV_ID "$SELLER_TOKEN" "" 200

echo "=== WF-5 cart + checkout ==="
call CART-API-002 POST $CART/api/v1/cart/items "$CUST_TOKEN" '{"sku":"STUB-SKU-RED","quantity":1}' ""
echo "cart-add code=$LAST_CODE ok=$(case "$LAST_CODE" in 2*) echo yes;; *) echo no;; esac)"
call CART-API-006 POST $CART/api/v1/cart/validate "$CUST_TOKEN" '{}' ""
echo "validate checkoutAllowed=$(data data.checkoutAllowed)"
IDEKEY="wf$TS-checkout-1"
OUT=$(curl -s -m 60 -X POST $ORDER/api/v1/checkout -H "Authorization: Bearer $CUST_TOKEN" -H "Content-Type: application/json" -H "Idempotency-Key: $IDEKEY" -d "{\"addressId\":\"$ADDR_ID\",\"lines\":[{\"sku\":\"STUB-SKU-RED\",\"quantity\":1,\"sellerId\":\"$SELLER_UUID_RULE\"}],\"paymentMethod\":\"RAZORPAY\"}" -w $'\n%{http_code}')
CODE=$(printf '%s' "$OUT" | tail -n1); RESP=$(printf '%s' "$OUT" | sed '$d')
rec "ORDER-API-001" "POST /api/v1/checkout" "$CODE" "expect=201 body=${RESP:0:320}"
LAST_RESP=$RESP; LAST_CODE=$CODE
ORDER_ID=$(data data.orderId); PAY_ID=$(data data.payment.paymentId); [ -z "$PAY_ID" ] && PAY_ID=$(data data.paymentId)
GW_ORDER=$(data data.payment.gatewayOrderId); [ -z "$GW_ORDER" ] && GW_ORDER=$(data data.gatewayOrderId)
ORDER_STATUS=$(data data.status); AMOUNT=$(data data.amountPaise)
echo "orderId=$ORDER_ID paymentId=$PAY_ID gwOrder=$GW_ORDER status=$ORDER_STATUS amount=$AMOUNT"
call ORDER-API-008 GET $ORDER/api/v1/orders/$ORDER_ID "$CUST_TOKEN" "" 200
echo "order detail status=$(data data.status)"
SO_RESP=$(printf '%s' "$LAST_RESP" | python pyjq.py data.sellerOrders)
echo "sellerOrders=$SO_RESP"
SELLER_ORDER_ID=$(printf '%s' "$SO_RESP" | python pyjq.py 0.sellerOrderId)
[ -z "$SELLER_ORDER_ID" ] && SELLER_ORDER_ID=$(printf '%s' "$SO_RESP" | python pyjq.py 0.id)
echo "sellerOrderId=$SELLER_ORDER_ID"
call INVENTORY-API-004-after GET "$INVENTORY/api/v1/inventory/availability?productId=$PRODUCT_ID&sellerId=$SELLER_UUID_RULE&quantity=1" "$SELLER_TOKEN" "" 200
echo "after-checkout availQty=$(data data.availableQuantity)"

echo "=== WF-6 payment verify ==="
read PAYID SIG <<< $(python - "$GW_ORDER" <<'PY'
import sys,hashlib,hmac
gw=sys.argv[1]
pay="pay_"+hashlib.sha256(gw.encode()).hexdigest()[:14]
sig=hmac.new(b"local-stub-key-secret",(gw+"|"+pay).encode(),hashlib.sha256).hexdigest()
print(pay,sig)
PY
)
echo "payId=$PAYID"
call PAYMENT-API-002 POST $PAYMENT/api/v1/payments/$PAY_ID/verify "$CUST_TOKEN" "{\"razorpayOrderId\":\"$GW_ORDER\",\"razorpayPaymentId\":\"$PAYID\",\"razorpaySignature\":\"$SIG\"}" 200
echo "verify status=$(data data.status)"
sleep 3
call PAYMENT-API-001 GET $PAYMENT/api/v1/payments/$PAY_ID "$CUST_TOKEN" "" 200
echo "payment1 status=$(data data.status)"
call ORDER-API-008-final GET $ORDER/api/v1/orders/$ORDER_ID "$CUST_TOKEN" "" 200
echo "order final status=$(data data.status)"
call INVENTORY-API-004-final GET "$INVENTORY/api/v1/inventory/availability?productId=$PRODUCT_ID&sellerId=$SELLER_UUID_RULE&quantity=1" "$SELLER_TOKEN" "" 200
echo "final availQty=$(data data.availableQuantity)"
call INVENTORY-API-002 GET $INVENTORY/api/v1/inventory/$INV_ID "$SELLER_TOKEN" "" 200
echo "stock total=$(data data.totalQuantity) reserved=$(data data.reservedQuantity) available=$(data data.availableQuantity)"
call ORDER-API-012 GET $ORDER/api/v1/seller-orders/$SELLER_ORDER_ID "$SELLER_TOKEN" "" 200
echo "seller order status=$(data data.status)"

cat > wf-ids.txt <<EOF
CUST_EMAIL=$CUST_EMAIL
CUST_ID=$CUST_ID
SELL_EMAIL=$SELL_EMAIL
SELLER_USER_ID=$SELLER_USER_ID
SELLER_UUID_RULE=$SELLER_UUID_RULE
SELLER_ID=$SELLER_ID
ADMIN_EMAIL=$ADMIN_EMAIL
ADDR_ID=$ADDR_ID
CAT_ID=$CAT_ID
BRAND_ID=$BRAND_ID
ATTR_ID=$ATTR_ID
PRODUCT_ID=$PRODUCT_ID
VARIANT_ID=$VARIANT_ID
INV_ID=$INV_ID
ORDER_ID=$ORDER_ID
PAY_ID=$PAY_ID
GW_ORDER=$GW_ORDER
SELLER_ORDER_ID=$SELLER_ORDER_ID
IDEKEY=$IDEKEY
EOF
echo "=== DONE ==="
