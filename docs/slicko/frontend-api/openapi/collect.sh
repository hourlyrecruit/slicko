#!/usr/bin/env bash
# Download each service OpenAPI document into this folder.
# Start the 11 services first (SWAGGER_ENABLED=true).
set -u

here="$(cd "$(dirname "$0")" && pwd)"
declare -A services=(
  [auth]=8081
  [user]=8082
  [seller]=8083
  [catalog]=8084
  [inventory]=8085
  [cart]=8086
  [order]=8087
  [payment]=8088
  [commission]=8089
  [shipping]=8090
  [notification]=8091
)

for name in "${!services[@]}"; do
  port="${services[$name]}"
  out="$here/$name.json"
  if curl -fsS "http://localhost:$port/v3/api-docs" -o "$out"; then
    echo "ok   $name -> $out"
  else
    echo "FAIL $name (port $port)"; rm -f "$out"
  fi
done
