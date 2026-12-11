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
. ./wf-ids.txt
LOG=wf-tail-results.jsonl
: > "$LOG"
rec() { printf '%s %s %s %s\n' "$1" "$2" "$3" "$4" | tee -a "$LOG"; }
call() {
  local label=$1 method=$2 url=$3 tok=$4 body=${5:-} expect=${6:-}
  local out code resp
  if [ -n "$body" ]; then
    out=$(curl -s -m 60 -X "$method" "$url" -H "Content-Type: application/json" ${tok:+-H "Authorization: Bearer $tok"} -d "$body" -w $'\n%{http_code}')
  else
    out=$(curl -s -m 60 -X "$method" "$url" ${tok:+-H "Authorization: Bearer $tok"} -w $'\n%{http_code}')
  fi
  code=$(printf '%s' "$out" | tail -n1); resp=$(printf '%s' "$out" | sed '$d')
  LAST_RESP=$resp; LAST_CODE=$code
  if [ -n "$expect" ] && [ "$code" != "$expect" ]; then
    rec "$label" "$method" "$code" "MISMATCH expect=$expect body=${resp:0:300}"
  else
    rec "$label" "$method" "$code" "body=${resp:0:300}"
  fi
}
data() { printf '%s' "$LAST_RESP" | python pyjq.py "$1"; }

echo "=== re-login (fresh tokens) ==="
call AUTH-API-002-cust POST $AUTH/api/v1/auth/login "" "{\"email\":\"$CUST_EMAIL\",\"password\":\"$PASS\"}" 200
CUST_TOKEN=$(data data.accessToken)
call AUTH-API-002-seller POST $AUTH/api/v1/auth/login "" "{\"email\":\"$SELL_EMAIL\",\"password\":\"$PASS\"}" 200
SELLER_TOKEN=$(data data.accessToken)
call AUTH-API-003-seller GET $AUTH/api/v1/auth/me "$SELLER_TOKEN" "" 200
echo "seller roles now=$(data data.roles) sellerStatus=$(data data.sellerStatus)"

echo "=== WF-5 cart ==="
call CART-API-002 POST $CART/api/v1/cart/items "$CUST_TOKEN" '{"sku":"STUB-SKU-RED","quantity":1}' ''
echo "cart-add code=$LAST_CODE"
call CART-API-006 POST $CART/api/v1/cart/validate "$CUST_TOKEN" '{}' 200
echo "validate checkoutAllowed=$(data data.checkoutAllowed) lines=$(data data.lines)"

echo "=== WF-5 checkout ==="
OUT=$(curl -s -m 90 -X POST $ORDER/api/v1/checkout -H "Authorization: Bearer $CUST_TOKEN" -H "Content-Type: application/json" -H "Idempotency-Key: $IDEKEY" -d "{\"addressId\":\"$ADDR_ID\",\"lines\":[{\"sku\":\"STUB-SKU-RED\",\"quantity\":1,\"sellerId\":\"$SELLER_UUID_RULE\"}],\"paymentMethod\":\"RAZORPAY\"}" -w $'\n%{http_code}')
CODE=$(printf '%s' "$OUT" | tail -n1); RESP=$(printf '%s' "$OUT" | sed '$d')
rec "ORDER-API-001" "POST /api/v1/checkout" "$CODE" "expect=201 body=${RESP:0:380}"
LAST_RESP=$RESP; LAST_CODE=$CODE
ORDER_ID=$(data data.orderId); PAY_ID=$(data data.payment.paymentId)
GW_ORDER=$(data data.payment.gatewayOrderId)
ORDER_STATUS=$(data data.status); AMOUNT=$(data data.amountPaise)
echo "orderId=$ORDER_ID paymentId=$PAY_ID gwOrder=$GW_ORDER status=$ORDER_STATUS amount=$AMOUNT"
[ -n "$ORDER_ID" ] && sed -i "s/^ORDER_ID=.*/ORDER_ID=$ORDER_ID/" wf-ids.txt
[ -n "$PAY_ID" ] && sed -i "s/^PAY_ID=.*/PAY_ID=$PAY_ID/" wf-ids.txt
[ -n "$GW_ORDER" ] && sed -i "s/^GW_ORDER=.*/GW_ORDER=$GW_ORDER/" wf-ids.txt
call ORDER-API-008 GET $ORDER/api/v1/orders/$ORDER_ID "$CUST_TOKEN" "" 200
echo "order detail status=$(data data.status)"
SO_RESP=$(printf '%s' "$LAST_RESP" | python pyjq.py data.sellerOrders)
echo "sellerOrders=$SO_RESP"
SELLER_ORDER_ID=$(printf '%s' "$SO_RESP" | python pyjq.py 0.sellerOrderId)
[ -z "$SELLER_ORDER_ID" ] && SELLER_ORDER_ID=$(printf '%s' "$SO_RESP" | python pyjq.py 0.id)
echo "sellerOrderId=$SELLER_ORDER_ID"
[ -n "$SELLER_ORDER_ID" ] && sed -i "s/^SELLER_ORDER_ID=.*/SELLER_ORDER_ID=$SELLER_ORDER_ID/" wf-ids.txt
call INVENTORY-API-002-after GET $INVENTORY/api/v1/inventory/$INV_ID "$SELLER_TOKEN" "" 200
echo "after-checkout total=$(data data.totalQuantity) reserved=$(data data.reservedQuantity) available=$(data data.availableQuantity)"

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
sleep 4
call PAYMENT-API-001 GET $PAYMENT/api/v1/payments/$PAY_ID "$CUST_TOKEN" "" 200
echo "payment1 status=$(data data.status) capturedAt=$(data data.capturedAt) gwPayId=$(data data.gatewayPaymentId)"
call ORDER-API-008-final GET $ORDER/api/v1/orders/$ORDER_ID "$CUST_TOKEN" "" 200
echo "order final status=$(data data.status) confirmedAt=$(data data.confirmedAt)"
call INVENTORY-API-002-final GET $INVENTORY/api/v1/inventory/$INV_ID "$SELLER_TOKEN" "" 200
echo "stock final total=$(data data.totalQuantity) reserved=$(data data.reservedQuantity) available=$(data data.availableQuantity)"
call ORDER-API-012 GET $ORDER/api/v1/seller-orders/$SELLER_ORDER_ID "$SELLER_TOKEN" "" 200
echo "seller order status=$(data data.status)"
echo "=== TAIL DONE ==="
