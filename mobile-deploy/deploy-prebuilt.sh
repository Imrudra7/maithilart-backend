#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
RELEASE_BASE_URL="https://github.com/Imrudra7/maithilart-backend/releases/download/latest-build"

SERVICES=(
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
  api-gateway
)

echo "[deploy-prebuilt] Pulling latest scripts/config from main..."
git -C "$ROOT_DIR" pull --ff-only origin main

echo "[deploy-prebuilt] Downloading prebuilt JARs from GitHub Release (latest-build)..."
for svc in "${SERVICES[@]}"; do
  jar_name="${svc}-0.0.1-SNAPSHOT.jar"
  target_dir="${ROOT_DIR}/${svc}/target"
  mkdir -p "$target_dir"
  echo "  -> Downloading $jar_name..."
  curl -fsSL -o "${target_dir}/${jar_name}.tmp" "${RELEASE_BASE_URL}/${jar_name}"
  mv "${target_dir}/${jar_name}.tmp" "${target_dir}/${jar_name}"
done

echo "[deploy-prebuilt] Restarting services..."
if [ -x "$SCRIPT_DIR/stop-all.sh" ] && [ -x "$SCRIPT_DIR/start-all.sh" ]; then
  "$SCRIPT_DIR/stop-all.sh" || true
  "$SCRIPT_DIR/start-all.sh"
else
  echo "[deploy-prebuilt] JARs updated in target/. Run your start/restart script now."
fi
