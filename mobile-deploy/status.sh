#!/usr/bin/env bash
set -euo pipefail

SERVICES=(
  "api-gateway:8083"
  "auth-service:8082"
  "user-service:8084"
  "product-service:8085"
  "cart-service:8086"
  "order-service:8087"
  "payment-service:8088"
  "inventory-service:8089"
  "notification-service:8090"
  "maithil-eventbus:8091"
  "batch-service:9000"
)

printf "%-22s %-8s %-10s\n" "SERVICE" "PORT" "STATUS"
printf "%-22s %-8s %-10s\n" "----------------------" "--------" "----------"

for entry in "${SERVICES[@]}"; do
  svc="${entry%%:*}"
  port="${entry##*:}"
  if curl -fsS --max-time 2 "http://127.0.0.1:$port/actuator/health" >/dev/null 2>&1; then
    printf "%-22s %-8s \033[32mUP\033[0m\n" "$svc" "$port"
  else
    printf "%-22s %-8s \033[31mDOWN\033[0m\n" "$svc" "$port"
  fi
done

if command -v free >/dev/null 2>&1; then
  echo ""
  free -h
fi
