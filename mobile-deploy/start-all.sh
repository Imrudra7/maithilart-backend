#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
ENV_FILE="$ROOT_DIR/.env"
LOGS_DIR="$ROOT_DIR/logs"
PIDS_DIR="$ROOT_DIR/pids"
PROFILE="${SPRING_PROFILES_ACTIVE:-prod}"

mkdir -p "$LOGS_DIR" "$PIDS_DIR"

if command -v termux-wake-lock >/dev/null 2>&1; then
  termux-wake-lock || true
  echo "[start-all] Termux wake-lock acquired."
fi

if [[ ! -f "$ENV_FILE" ]]; then
  echo "[start-all] ERROR: .env not found at $ENV_FILE"
  exit 1
fi

while IFS= read -r raw_line || [[ -n "$raw_line" ]]; do
  line="${raw_line%$'\r'}"
  [[ -z "${line//[[:space:]]/}" || "${line#\#}" != "$line" ]] && continue
  if [[ "$line" == *=* ]]; then
    key="${line%%=*}"
    val="${line#*=}"
    key="${key// /}"
    # Strip matching surrounding single or double quotes if present
    if [[ "$val" =~ ^\"(.*)\"$ ]]; then
      val="${BASH_REMATCH[1]}"
    elif [[ "$val" =~ ^\'(.*)\'$ ]]; then
      val="${BASH_REMATCH[1]}"
    fi
    export "$key=$val"
  fi
done < "$ENV_FILE"

# Ensure every service writes rotating logs into the unified logs/ folder for HaatManager (/admin/logs)
export MAITHIL_LOG_DIR="$LOGS_DIR"
export MAITHIL_LOGS_DIR="$LOGS_DIR"

# Start local Redis if installed and not already listening on 6379
if command -v redis-server >/dev/null 2>&1; then
  if ! (command -v redis-cli >/dev/null 2>&1 && redis-cli ping >/dev/null 2>&1); then
    echo "[start-all] Starting local Redis..."
    redis-server --daemonize yes || true
    sleep 1
  fi
fi

find_jar() {
  local svc="$1"
  find "$ROOT_DIR/$svc/target" -maxdepth 1 -type f -name "*.jar" ! -name "*.original" | head -n 1
}

start_service() {
  local svc="$1"
  local port="$2"
  local xmx="${3:-192m}"
  local pid_file="$PIDS_DIR/$svc.pid"

  if [[ -f "$pid_file" ]] && kill -0 "$(cat "$pid_file")" 2>/dev/null; then
    echo "[start-all] $svc already running (PID $(cat "$pid_file"))."
    return 0
  fi

  local jar
  jar="$(find_jar "$svc")"
  if [[ -z "$jar" ]]; then
    echo "[start-all] ERROR: JAR not found for $svc. Run ./mobile-deploy/build-all.sh first."
    return 1
  fi

  local out_log="$LOGS_DIR/${svc}-stdout.log"
  echo "[start-all] Starting $svc on :$port (-Xmx$xmx, SerialGC, profile=$PROFILE)..."
  nohup java \
    -Xms32m \
    -Xmx"$xmx" \
    -XX:+UseSerialGC \
    -XX:MaxMetaspaceSize=160m \
    -XX:ReservedCodeCacheSize=48m \
    -Xss256k \
    -Dspring.profiles.active="$PROFILE" \
    -Dmaithil.logging.file-path="$LOGS_DIR" \
    -jar "$jar" > "$out_log" 2>&1 &

  echo $! > "$pid_file"
}

wait_health() {
  local svc="$1"
  local port="$2"
  local retries="${3:-60}"
  for ((i = 1; i <= retries; i++)); do
    if curl -fsS "http://127.0.0.1:$port/actuator/health" >/dev/null 2>&1; then
      echo "[start-all] $svc UP on :$port"
      return 0
    fi
    sleep 2
  done
  echo "[start-all] WARN: $svc did not report UP on :$port within $((retries * 2))s (check $LOGS_DIR/${svc}.log)"
  return 0
}

# Wave 1: Core identity & catalog
start_service "auth-service"         8082 112m
start_service "user-service"         8084 112m
start_service "product-service"      8085 112m
start_service "inventory-service"    8089 112m
echo "[start-all] Waiting for Wave 1 health checks before starting Wave 2..."
wait_health "auth-service"      8082 60
wait_health "user-service"      8084 45
wait_health "product-service"   8085 45
wait_health "inventory-service" 8089 45

# Wave 2: Commerce, async & notifications
start_service "cart-service"         8086 112m
start_service "order-service"        8087 144m
start_service "payment-service"      8088 112m
start_service "notification-service" 8090 112m
start_service "maithil-eventbus"     8091 112m
echo "[start-all] Waiting for Wave 2 health checks before starting Wave 3..."
wait_health "cart-service"         8086 60
wait_health "order-service"        8087 60
wait_health "payment-service"      8088 45
wait_health "notification-service" 8090 45
wait_health "maithil-eventbus"     8091 45

# Wave 3: Batch/Telemetry & API Gateway (last so upstreams are warm)
start_service "batch-service"        9000 160m
start_service "api-gateway"          8083 160m

echo "[start-all] Waiting for Wave 3 health checks..."
wait_health "api-gateway"   8083 60
wait_health "batch-service" 9000 60

echo "[start-all] Done! Run ./mobile-deploy/status.sh to inspect all 11 services."
