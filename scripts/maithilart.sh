#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
RUNTIME_DIR="$ROOT_DIR/runtime"
JAR_DIR="$RUNTIME_DIR/jars"
ENV_FILE="${ENV_FILE:-$ROOT_DIR/.env}"
PID_FILE="$RUNTIME_DIR/pids.csv"

SERVICES=(
  "maithil-eventbus:8091:1:-Xms128m -Xmx384m"
  "auth-service:8082:1:-Xms128m -Xmx384m"
  "user-service:8084:2:-Xms128m -Xmx384m"
  "product-service:8085:2:-Xms128m -Xmx384m"
  "inventory-service:8089:2:-Xms128m -Xmx384m"
  "cart-service:8086:2:-Xms128m -Xmx384m"
  "order-service:8087:3:-Xms128m -Xmx384m"
  "payment-service:8088:3:-Xms128m -Xmx384m"
  "notification-service:8090:3:-Xms128m -Xmx384m"
  "batch-service:9000:3:-Xms128m -Xmx384m"
  "api-gateway:8083:4:-Xms192m -Xmx512m"
)

load_env() {
  if [[ -f "$ENV_FILE" ]]; then
    set -a
    # shellcheck disable=SC1090
    source "$ENV_FILE"
    set +a
  else
    echo "WARN: Env file not found at $ENV_FILE (using existing shell env & defaults)" >&2
  fi
  export MAITHIL_LOG_DIR="${MAITHIL_LOG_DIR:-$ROOT_DIR/logs}"
  mkdir -p "$RUNTIME_DIR" "$JAR_DIR" "$MAITHIL_LOG_DIR"
}

check_tcp() {
  local host="$1" port="$2" label="$3"
  if command -v nc >/dev/null 2>&1; then
    nc -z -w2 "$host" "$port" >/dev/null 2>&1 || { echo "ERROR: $label unreachable at $host:$port" >&2; exit 1; }
  else
    timeout 2 bash -c "</dev/tcp/$host/$port" >/dev/null 2>&1 || { echo "ERROR: $label unreachable at $host:$port" >&2; exit 1; }
  fi
  echo "[OK] $label reachable at $host:$port"
}

download_jars() {
  load_env
  local repo="${GITHUB_REPO:-}"
  local tag="${GITHUB_RELEASE_TAG:-latest}"
  if [[ -z "$repo" ]]; then
    echo "ERROR: GITHUB_REPO is empty. Set GITHUB_REPO=owner/repo in .env" >&2
    exit 1
  fi

  local auth_header=()
  if [[ -n "${GITHUB_TOKEN:-}" ]]; then
    auth_header=(-H "Authorization: Bearer $GITHUB_TOKEN")
  fi

  local api_url="https://api.github.com/repos/$repo/releases/latest"
  if [[ "$tag" != "latest" ]]; then
    api_url="https://api.github.com/repos/$repo/releases/tags/$tag"
  fi

  echo "Fetching release metadata from $api_url..."
  local json
  json="$(curl -fsSL "${auth_header[@]}" -H "User-Agent: MaithilArt-Deployer" "$api_url")"

  for entry in "${SERVICES[@]}"; do
    IFS=':' read -r name _port _phase _heap <<< "$entry"
    local asset_url
    asset_url="$(echo "$json" | python3 -c "import sys,json; data=json.load(sys.stdin); print(next((a['url'] for a in data.get('assets',[]) if a['name']=='${name}.jar'),''))")"
    if [[ -z "$asset_url" ]]; then
      echo "ERROR: Asset ${name}.jar not found in release" >&2
      exit 1
    fi
    echo "Downloading ${name}.jar..."
    curl -fSL "${auth_header[@]}" -H "Accept: application/octet-stream" -o "$JAR_DIR/${name}.jar.tmp" "$asset_url"
    mv -f "$JAR_DIR/${name}.jar.tmp" "$JAR_DIR/${name}.jar"
  done

  local sum_url
  sum_url="$(echo "$json" | python3 -c "import sys,json; data=json.load(sys.stdin); print(next((a['url'] for a in data.get('assets',[]) if a['name']=='SHA256SUMS.txt'),''))")"
  if [[ -n "$sum_url" ]]; then
    curl -fSL "${auth_header[@]}" -H "Accept: application/octet-stream" -o "$JAR_DIR/SHA256SUMS.txt" "$sum_url"
    (cd "$JAR_DIR" && sha256sum -c SHA256SUMS.txt)
  fi
  echo "[OK] All JARs downloaded and verified in $JAR_DIR"
}

build_local() {
  load_env
  cd "$ROOT_DIR"
  mvn -B -T 1C clean package -DskipTests
  for entry in "${SERVICES[@]}"; do
    IFS=':' read -r name _port _phase _heap <<< "$entry"
    local jar
    jar="$(find "$ROOT_DIR/$name/target" -maxdepth 1 -type f -name "*.jar" ! -name "*.original" ! -name "*-plain.jar" | head -n 1)"
    if [[ -z "$jar" ]]; then
      echo "ERROR: Runnable JAR not found for $name" >&2
      exit 1
    fi
    cp -f "$jar" "$JAR_DIR/${name}.jar"
  done
  echo "[OK] Built and staged all 11 JARs in $JAR_DIR"
}

stop_all() {
  if [[ -f "$PID_FILE" ]]; then
    tail -n +2 "$PID_FILE" | while IFS=',' read -r name port pid _ts; do
      if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
        echo "Stopping $name (PID $pid)..."
        kill "$pid" 2>/dev/null || true
        sleep 1
        kill -9 "$pid" 2>/dev/null || true
      fi
    done
    rm -f "$PID_FILE"
  fi
  echo "[OK] Stopped running services."
}

wait_phase_health() {
  local phase="$1"
  local timeout_sec="${HEALTH_TIMEOUT_SEC:-90}"
  for entry in "${SERVICES[@]}"; do
    IFS=':' read -r name port svc_phase _heap <<< "$entry"
    [[ "$svc_phase" == "$phase" ]] || continue
    local waited=0
    local ok=0
    while (( waited < timeout_sec )); do
      if curl -fsS "http://127.0.0.1:$port/actuator/health" 2>/dev/null | grep -q '"UP"'; then
        ok=1
        break
      fi
      sleep 2
      waited=$((waited + 2))
    done
    if (( ok == 1 )); then
      echo "[UP] $name on :$port"
    else
      echo "[WARN] $name did not become UP within ${timeout_sec}s (check $MAITHIL_LOG_DIR/${name}.log)" >&2
    fi
  done
}

start_all() {
  load_env
  command -v java >/dev/null 2>&1 || { echo "ERROR: java not installed (Java 21 required)" >&2; exit 1; }

  local db_host="localhost" db_port="5432"
  if [[ "${SPRING_DATASOURCE_URL:-}" =~ jdbc:postgresql://([^:/]+)(:([0-9]+))?/ ]]; then
    db_host="${BASH_REMATCH[1]}"
    [[ -n "${BASH_REMATCH[3]:-}" ]] && db_port="${BASH_REMATCH[3]}"
  fi
  check_tcp "$db_host" "$db_port" "PostgreSQL"
  check_tcp "${SPRING_REDIS_HOST:-localhost}" "${SPRING_REDIS_PORT:-6379}" "Redis"

  for entry in "${SERVICES[@]}"; do
    IFS=':' read -r name _port _phase _heap <<< "$entry"
    [[ -f "$JAR_DIR/${name}.jar" ]] || { echo "ERROR: Missing $JAR_DIR/${name}.jar (run download or build first)" >&2; exit 1; }
  done

  echo "service,port,pid,started_at" > "$PID_FILE"

  for phase in 1 2 3 4; do
    echo ""
    echo "=== Starting Phase $phase ==="
    for entry in "${SERVICES[@]}"; do
      IFS=':' read -r name port svc_phase heap <<< "$entry"
      [[ "$svc_phase" == "$phase" ]] || continue
      echo "Launching $name on :$port..."
      # shellcheck disable=SC2086
      nohup java $heap -Dfile.encoding=UTF-8 "-Dmaithil.logging.file-path=$MAITHIL_LOG_DIR" \
        -jar "$JAR_DIR/${name}.jar" \
        > "$MAITHIL_LOG_DIR/${name}-console.out.log" \
        2> "$MAITHIL_LOG_DIR/${name}-console.err.log" &
      local pid=$!
      echo "${name},${port},${pid},$(date -Iseconds)" >> "$PID_FILE"
    done
    wait_phase_health "$phase"
  done

  echo ""
  echo "All MaithilArt services started! Gateway: http://localhost:8083 | Logs: $MAITHIL_LOG_DIR"
}

status_all() {
  for entry in "${SERVICES[@]}"; do
    IFS=':' read -r name port _phase _heap <<< "$entry"
    local health="DOWN"
    if curl -fsS "http://127.0.0.1:$port/actuator/health" 2>/dev/null | grep -q '"UP"'; then
      health="UP"
    fi
    printf "%-22s port=%-5s health=%s\n" "$name" "$port" "$health"
  done
}

case "${1:-status}" in
  download) download_jars ;;
  build)    build_local ;;
  start)    start_all ;;
  stop)     stop_all ;;
  restart)  stop_all; start_all ;;
  refresh|deploy) download_jars; stop_all; start_all ;;
  status)   status_all ;;
  logs)
    load_env
    if [[ -n "${2:-}" ]]; then
      tail -n 120 -f "$MAITHIL_LOG_DIR/${2}.log"
    else
      tail -n 30 "$MAITHIL_LOG_DIR"/*-error.log 2>/dev/null || echo "No errors in $MAITHIL_LOG_DIR"
    fi
    ;;
  *)
    echo "Usage: $0 {deploy|refresh|download|build|start|stop|restart|status|logs [service]}" >&2
    exit 1
    ;;
esac
