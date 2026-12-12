#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$ROOT_DIR"

if [[ "${1:-}" != "--no-pull" ]]; then
  echo "[build-all] Pulling latest main..."
  git pull origin main || true
fi

EXTRA_ARGS=()
ARCH="$(uname -m || true)"
if [[ "$ARCH" == armv* || "$ARCH" == arm ]]; then
  echo "[build-all] Detected 32-bit ARM ($ARCH) — using prebuilt-proto profile."
  EXTRA_ARGS+=("-Pprebuilt-proto")
fi

echo "[build-all] Building all MaithilArt modules (skipping tests)..."
mvn clean package -DskipTests -T 2 "${EXTRA_ARGS[@]}"

echo "[build-all] Build complete! JARs ready under <service>/target/*.jar"
