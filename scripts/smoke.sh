#!/usr/bin/env bash
# End-to-end check against a running `docker compose up`:
# place an order, see stock go down, see the notification arrive, and see an oversized order rejected.
set -euo pipefail

wait_up() {
  for _ in $(seq 1 90); do
    curl -fs "http://localhost:$1/actuator/health" > /dev/null && return 0
    sleep 2
  done
  echo "service on port $1 did not come up" >&2
  return 1
}
wait_up 8082; wait_up 8081; wait_up 8083

stock() { curl -fs localhost:8082/products | python3 -c "import json,sys; print(next(p['available'] for p in json.load(sys.stdin) if p['sku']=='$1'))"; }

before=$(stock HELMET-M)
code=$(curl -s -o /tmp/order.json -w '%{http_code}' localhost:8081/orders -H 'content-type: application/json' \
  -d '{"customerId":"smoke","lines":[{"sku":"HELMET-M","quantity":2},{"sku":"LIGHT-SET","quantity":1}]}')
cat /tmp/order.json; echo
[ "$code" = 201 ] || { echo "expected 201, got $code" >&2; exit 1; }
[ "$(stock HELMET-M)" = $((before - 2)) ] || { echo "stock did not go down" >&2; exit 1; }

code=$(curl -s -o /dev/null -w '%{http_code}' localhost:8081/orders -H 'content-type: application/json' \
  -d '{"customerId":"smoke","lines":[{"sku":"PUMP-FLOOR","quantity":99}]}')
[ "$code" = 400 ] || [ "$code" = 409 ] || { echo "expected rejection, got $code" >&2; exit 1; }

for _ in $(seq 1 30); do
  if curl -fs "localhost:8083/notifications?customerId=smoke" | grep -q "confirmed"; then
    curl -fs "localhost:8083/notifications?customerId=smoke"; echo
    echo "smoke test passed"
    exit 0
  fi
  sleep 1
done
echo "no notification arrived" >&2
exit 1
