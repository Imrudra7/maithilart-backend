#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
PIDS_DIR="$ROOT_DIR/pids"

SERVICES=(
  api-gateway
  auth-service
  user-service
  product-service
  cart-service
  order-service
  payment-service
  inventory-service
  notification-service
  maithil-eventbus
  batch-service
)

echo "[stop-all] Stopping all MaithilArt microservices..."
for svc in "${SERVICES[@]}"; do
  pid_file="$PIDS_DIR/$svc.pid"
  if [[ -f "$pid_file" ]]; then
    pid="$(cat "$pid_file")"
    if kill -0 "$pid" 2>/dev/null; then
      echo "  -> Stopping $svc (PID $pid)"
      kill "$pid" 2>/dev/null || true
    fi
    rm -f "$pid_file"
  fi
done

sleep 3

# Force-kill any remaining Java processes belonging to this workspace
PORTS=(8082 8083 8084 8085 8086 8087 8088 8089 8090 8091 9000 9084 9085 9086 9087 9089)
for port in "${PORTS[@]}"; do
  if command -v lsof >/dev/null 2>&1; then
    pids="$(lsof -t -i:"$port" 2>/dev/null || true)"
    for p in $pids; do
      kill -9 "$p" 2>/dev/null || true
    done
  elif command -v fuser >/dev/null 2>&1; then
    fuser -k "${port}/tcp" >/dev/null 2>&1 || true
  fi
done

if command -v termux-wake-unlock >/dev/null 2>&1; then
  termux-wake-unlock || true
fi

echo "[stop-all] All microservice ports stopped."
