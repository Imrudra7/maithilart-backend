#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$ROOT_DIR"

if [[ "${1:-}" != "--no-pull" ]]; then
  echo "[build-all] Pulling latest main..."
  git pull origin main || true
fi

echo "[build-all] Building all MaithilArt modules (skipping tests)..."
mvn clean package -DskipTests -T 2

echo "[build-all] Build complete! JARs ready under <service>/target/*.jar"
