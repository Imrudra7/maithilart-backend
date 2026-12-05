#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
if [[ -n "${MAITHIL_HOME:-}" ]]; then
  ROOT_DIR="$(cd "$MAITHIL_HOME" && pwd)"
elif [[ -f "$SCRIPT_DIR/../pom.xml" || -f "$SCRIPT_DIR/../.env" || -f "$SCRIPT_DIR/../.env.example" || -d "$SCRIPT_DIR/../init-db" ]]; then
  ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
else
  ROOT_DIR="$(pwd)"
fi

RUNTIME_DIR="$ROOT_DIR/runtime"
JAR_DIR="$RUNTIME_DIR/jars"
ENV_FILE="${ENV_FILE:-$ROOT_DIR/.env}"
PID_FILE="$RUNTIME_DIR/pids.csv"
JAVA_BIN="${JAVA_BIN:-java}"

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

read -r -d '' BOOTSTRAP_SQL <<'EOSQL' || true
CREATE SCHEMA IF NOT EXISTS auth;
CREATE SCHEMA IF NOT EXISTS users;
CREATE SCHEMA IF NOT EXISTS product;
CREATE SCHEMA IF NOT EXISTS pagebuilder;
CREATE SCHEMA IF NOT EXISTS communicator;
CREATE SCHEMA IF NOT EXISTS cart;
CREATE SCHEMA IF NOT EXISTS orders;
CREATE SCHEMA IF NOT EXISTS payment;
CREATE SCHEMA IF NOT EXISTS inventory;
CREATE SCHEMA IF NOT EXISTS notification;
CREATE SCHEMA IF NOT EXISTS batch;
CREATE SCHEMA IF NOT EXISTS batch_schema;

CREATE TABLE IF NOT EXISTS communicator.event (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(100) NOT NULL,
    entity_type VARCHAR(100),
    entity_id VARCHAR(100),
    payload JSONB NOT NULL,
    metadata JSONB,
    payload_version INTEGER NOT NULL DEFAULT 1,
    idempotency_key VARCHAR(150) UNIQUE,
    publisher VARCHAR(100) NOT NULL,
    correlation_id UUID,
    status VARCHAR(30) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS communicator.subscription (
    subscription_id UUID PRIMARY KEY,
    subscriber_name VARCHAR(100) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_communicator_subscription UNIQUE (subscriber_name, event_type)
);

CREATE TABLE IF NOT EXISTS communicator.delivery (
    delivery_id UUID PRIMARY KEY,
    event_id UUID NOT NULL REFERENCES communicator.event(event_id) ON DELETE CASCADE,
    subscription_id UUID NOT NULL REFERENCES communicator.subscription(subscription_id) ON DELETE CASCADE,
    status VARCHAR(30) NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    max_retry INTEGER NOT NULL DEFAULT 5,
    next_retry_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    last_attempted_at TIMESTAMP WITH TIME ZONE,
    processed_at TIMESTAMP WITH TIME ZONE,
    error_message TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_communicator_delivery UNIQUE (event_id, subscription_id)
);

CREATE INDEX IF NOT EXISTS idx_communicator_event_status_created ON communicator.event (status, created_at);
CREATE INDEX IF NOT EXISTS idx_communicator_delivery_poll ON communicator.delivery (status, next_retry_at, created_at);
EOSQL

log_ok()   { echo "[OK]   $1"; }
log_info() { echo "[INFO] $1"; }
log_warn() { echo "[WARN] $1" >&2; }
log_err()  { echo "[ERR]  $1" >&2; }

normalize_pg_url() {
  local raw="${SPRING_DATASOURCE_URL:-}"
  if [[ "$raw" =~ ^postgres(ql)?:// ]]; then
    local parsed
    parsed="$(python3 -c '
import os, urllib.parse
u = urllib.parse.urlparse(os.environ["SPRING_DATASOURCE_URL"])
q = urllib.parse.parse_qs(u.query, keep_blank_values=True)
q.pop("channel_binding", None)
qs = urllib.parse.urlencode(q, doseq=True)
host = u.hostname or "localhost"
port = f":{u.port}" if u.port else ""
db = u.path.lstrip("/")
jdbc = f"jdbc:postgresql://{host}{port}/{db}" + (f"?{qs}" if qs else "")
user = urllib.parse.unquote(u.username or "")
pw = urllib.parse.unquote(u.password or "")
print(jdbc)
print(user)
print(pw)
')"
    SPRING_DATASOURCE_URL="$(echo "$parsed" | sed -n '1p')"
    local u_from_url p_from_url
    u_from_url="$(echo "$parsed" | sed -n '2p')"
    p_from_url="$(echo "$parsed" | sed -n '3p')"
    export SPRING_DATASOURCE_URL
    [[ -z "${SPRING_DATASOURCE_USERNAME:-}" && -n "$u_from_url" ]] && export SPRING_DATASOURCE_USERNAME="$u_from_url"
    [[ -z "${SPRING_DATASOURCE_PASSWORD:-}" && -n "$p_from_url" ]] && export SPRING_DATASOURCE_PASSWORD="$p_from_url"
    log_warn "Auto-converted raw PostgreSQL URL to JDBC format."
  fi
}

load_env() {
  local require_valid="${1:-0}"
  if [[ ! -f "$ENV_FILE" ]]; then
    if [[ -f "$ROOT_DIR/.env.example" ]]; then
      cp "$ROOT_DIR/.env.example" "$ENV_FILE"
      log_err "Created $ENV_FILE from .env.example. Fill DB/secrets/GITHUB_REPO and re-run."
      exit 1
    elif [[ "$require_valid" == "1" ]]; then
      log_err "Env file not found at $ENV_FILE"
      exit 1
    else
      log_warn "Env file not found at $ENV_FILE (using existing shell env)"
    fi
  else
    set -a
    # shellcheck disable=SC1090
    source "$ENV_FILE"
    set +a
  fi

  local log_cfg="${MAITHIL_LOG_DIR:-$ROOT_DIR/logs}"
  if [[ "$log_cfg" != /* ]]; then
    log_cfg="$ROOT_DIR/$log_cfg"
  fi
  export MAITHIL_LOG_DIR="$log_cfg"
  mkdir -p "$RUNTIME_DIR" "$JAR_DIR" "$MAITHIL_LOG_DIR"
  normalize_pg_url

  if [[ "$require_valid" == "1" ]]; then
    local missing=()
    for k in SPRING_DATASOURCE_URL SPRING_DATASOURCE_USERNAME SPRING_DATASOURCE_PASSWORD JWT_SECRET GATEWAY_SECRET INTERNAL_SECRET COMMUNICATOR_SECRET BATCH_ENCRYPTION_KEY; do
      local v="${!k:-}"
      if [[ -z "$v" || "$v" == CHANGE_ME_* ]]; then
        missing+=("$k")
      fi
    done
    if (( ${#missing[@]} > 0 )); then
      log_err "Invalid/placeholder .env values for: ${missing[*]}. Update $ENV_FILE."
      exit 1
    fi
    if (( ${#JWT_SECRET} < 32 )); then
      log_err "JWT_SECRET must be at least 32 characters."
      exit 1
    fi
    log_ok ".env configuration validated"
  fi
}

check_java() {
  if ! command -v "$JAVA_BIN" >/dev/null 2>&1; then
    log_err "Java not found. Install Java 21+."
    exit 1
  fi
  local ver
  ver="$("$JAVA_BIN" -version 2>&1 | head -n 1 | sed -E 's/.*"([0-9]+).*/\1/')"
  if [[ -z "$ver" || ! "$ver" =~ ^[0-9]+$ || "$ver" -lt 21 ]]; then
    log_err "Java 21+ required (found: $("$JAVA_BIN" -version 2>&1 | head -n 1))"
    exit 1
  fi
  log_ok "Java $ver detected ($(command -v "$JAVA_BIN"))"
}

check_tcp() {
  local host="$1" port="$2"
  if command -v nc >/dev/null 2>&1; then
    nc -z -w3 "$host" "$port" >/dev/null 2>&1
  else
    timeout 3 bash -c "</dev/tcp/$host/$port" >/dev/null 2>&1
  fi
}

ensure_redis() {
  local host="${SPRING_REDIS_HOST:-localhost}"
  local port="${SPRING_REDIS_PORT:-6379}"
  if ! check_tcp "$host" "$port"; then
    if [[ "$host" == "localhost" || "$host" == "127.0.0.1" ]] && command -v systemctl >/dev/null 2>&1; then
      systemctl start redis-server 2>/dev/null || systemctl start redis 2>/dev/null || true
      sleep 1
    fi
  fi
  check_tcp "$host" "$port" || { log_err "Redis unreachable at $host:$port"; exit 1; }
  log_ok "Redis TCP reachable at $host:$port"

  if command -v redis-cli >/dev/null 2>&1; then
    local pong
    if [[ -n "${SPRING_REDIS_PASSWORD:-}" ]]; then
      pong="$(REDISCLI_AUTH="$SPRING_REDIS_PASSWORD" redis-cli -h "$host" -p "$port" PING 2>&1 || true)"
    else
      pong="$(redis-cli -h "$host" -p "$port" PING 2>&1 || true)"
    fi
    if [[ "$pong" != "PONG" ]]; then
      log_err "Redis PING failed: $pong"
      exit 1
    fi
    log_ok "Redis PING -> PONG verified"
  fi
}

ensure_database() {
  local url="${SPRING_DATASOURCE_URL:-jdbc:postgresql://localhost:5432/auth_db}"
  local db_host="localhost" db_port="5432" db_name="auth_db" ssl_mode="prefer"
  if [[ "$url" =~ jdbc:postgresql://([^:/?#]+)(:([0-9]+))?/([^?#]+)(\?(.*))?$ ]]; then
    db_host="${BASH_REMATCH[1]}"
    [[ -n "${BASH_REMATCH[3]:-}" ]] && db_port="${BASH_REMATCH[3]}"
    db_name="${BASH_REMATCH[4]}"
    local q="${BASH_REMATCH[6]:-}"
    if [[ "$q" =~ sslmode=([^&]+) ]]; then
      ssl_mode="${BASH_REMATCH[1]}"
    fi
  fi

  local db_ok=0
  for attempt in 1 2 3; do
    if check_tcp "$db_host" "$db_port"; then
      db_ok=1
      break
    fi
    if (( attempt == 1 )) && [[ "$db_host" == "localhost" || "$db_host" == "127.0.0.1" ]] && command -v systemctl >/dev/null 2>&1; then
      systemctl start postgresql 2>/dev/null || true
    fi
    sleep 2
  done
  (( db_ok == 1 )) || { log_err "PostgreSQL unreachable at $db_host:$db_port"; exit 1; }
  log_ok "PostgreSQL TCP reachable at $db_host:$db_port"

  if ! command -v psql >/dev/null 2>&1; then
    log_warn "psql not found; skipping automatic schema check/bootstrap."
    return
  fi

  local db_user="${SPRING_DATASOURCE_USERNAME:-auth_user}"
  local db_pass="${SPRING_DATASOURCE_PASSWORD:-auth123}"
  local check_sql="SELECT (SELECT count(*) FROM information_schema.schemata WHERE schema_name IN ('auth','users','product','pagebuilder','communicator','cart','orders','payment','inventory','notification','batch','batch_schema')) || '|' || COALESCE(to_regclass('communicator.event')::text,'') || '|' || COALESCE(to_regclass('communicator.subscription')::text,'') || '|' || COALESCE(to_regclass('communicator.delivery')::text,'');"
  local res
  if ! res="$(PGPASSWORD="$db_pass" PGSSLMODE="$ssl_mode" psql -h "$db_host" -p "$db_port" -U "$db_user" -d "$db_name" -t -A -c "$check_sql" 2>&1)"; then
    log_err "PostgreSQL auth/query failed on $db_host:$db_port/$db_name: $res"
    exit 1
  fi

  IFS='|' read -r schema_count has_event has_sub has_del <<< "$(echo "$res" | head -n 1)"
  if (( schema_count < 12 )) || [[ -z "$has_event" || -z "$has_sub" || -z "$has_del" ]]; then
    log_warn "Missing schemas ($schema_count/12) or communicator tables. Bootstrapping automatically..."
    echo "$BOOTSTRAP_SQL" | PGPASSWORD="$db_pass" PGSSLMODE="$ssl_mode" psql -h "$db_host" -p "$db_port" -U "$db_user" -d "$db_name" -v ON_ERROR_STOP=1 >/dev/null
    log_ok "Auto-created all 12 schemas and communicator.* tables in $db_name"
  else
    log_ok "PostgreSQL ready: all 12 schemas + communicator.* tables verified in $db_name"
  fi
}

verify_jars() {
  for entry in "${SERVICES[@]}"; do
    IFS=':' read -r name _port _phase _heap <<< "$entry"
    local jar="$JAR_DIR/${name}.jar"
    [[ -f "$jar" ]] || { log_err "Missing $jar (run download or build first)"; exit 1; }
    local sz
    sz="$(wc -c < "$jar")"
    (( sz > 1048576 )) || { log_err "Corrupt JAR ($sz bytes): $jar"; exit 1; }
  done
  if [[ -f "$JAR_DIR/SHA256SUMS.txt" ]]; then
    (cd "$JAR_DIR" && sha256sum -c SHA256SUMS.txt)
    log_ok "All 11 JARs passed SHA256 verification"
  else
    log_ok "All 11 JARs present (size verified)"
  fi
}

preflight() {
  local check_jars="${1:-1}"
  log_info "=== Running MaithilArt Preflight Checks ($ROOT_DIR) ==="
  load_env 1
  check_java
  ensure_redis
  ensure_database
  [[ "$check_jars" == "1" ]] && verify_jars
  log_ok "Preflight checks completed"
}

download_jars() {
  load_env 0
  local repo="${GITHUB_REPO:-}"
  local tag="${GITHUB_RELEASE_TAG:-latest}"
  if [[ -z "$repo" ]]; then
    log_err "GITHUB_REPO is empty. Set GITHUB_REPO=owner/repo in $ENV_FILE"
    exit 1
  fi

  local auth_header=()
  if [[ -n "${GITHUB_TOKEN:-}" ]]; then
    auth_header=(-H "Authorization: Bearer $GITHUB_TOKEN")
  fi

  local direct_base="https://github.com/$repo/releases/latest/download"
  if [[ "$tag" != "latest" ]]; then
    direct_base="https://github.com/$repo/releases/download/$tag"
  fi

  if [[ -n "${GITHUB_TOKEN:-}" ]]; then
    local api_url="https://api.github.com/repos/$repo/releases/latest"
    if [[ "$tag" != "latest" ]]; then
      api_url="https://api.github.com/repos/$repo/releases/tags/$tag"
    fi

    local json="" missing=0
    for try in 1 2 3 4; do
      log_info "Fetching release metadata from $api_url..."
      json="$(curl -fsSL "${auth_header[@]}" -H "User-Agent: MaithilArt-Deployer" "$api_url")"
      missing=0
      for entry in "${SERVICES[@]}"; do
        IFS=':' read -r name _port _phase _heap <<< "$entry"
        local check_url
        check_url="$(echo "$json" | python3 -c "import sys,json; data=json.load(sys.stdin); print(next((a['url'] for a in data.get('assets',[]) if a['name']=='${name}.jar'),''))")"
        if [[ -z "$check_url" ]]; then
          missing=1
          break
        fi
      done
      (( missing == 0 )) && break
      if (( try < 4 )); then
        log_warn "Release assets still uploading; retrying in 10s ($try/4)..."
        sleep 10
      fi
    done

    for entry in "${SERVICES[@]}"; do
      IFS=':' read -r name _port _phase _heap <<< "$entry"
      local asset_url
      asset_url="$(echo "$json" | python3 -c "import sys,json; data=json.load(sys.stdin); print(next((a['url'] for a in data.get('assets',[]) if a['name']=='${name}.jar'),''))")"
      [[ -n "$asset_url" ]] || { log_err "Asset ${name}.jar not found in release"; exit 1; }
      log_info "Downloading ${name}.jar..."
      curl -fSL "${auth_header[@]}" -H "Accept: application/octet-stream" -o "$JAR_DIR/${name}.jar.tmp" "$asset_url"
      mv -f "$JAR_DIR/${name}.jar.tmp" "$JAR_DIR/${name}.jar"
    done

    local sum_url
    sum_url="$(echo "$json" | python3 -c "import sys,json; data=json.load(sys.stdin); print(next((a['url'] for a in data.get('assets',[]) if a['name']=='SHA256SUMS.txt'),''))")"
    if [[ -n "$sum_url" ]]; then
      curl -fSL "${auth_header[@]}" -H "Accept: application/octet-stream" -o "$JAR_DIR/SHA256SUMS.txt" "$sum_url"
    fi
  else
    log_info "Downloading public release assets directly from $direct_base (no API rate limit)..."
    for entry in "${SERVICES[@]}"; do
      IFS=':' read -r name _port _phase _heap <<< "$entry"
      log_info "Downloading ${name}.jar..."
      curl -fSL -H "User-Agent: MaithilArt-Deployer" -o "$JAR_DIR/${name}.jar.tmp" "$direct_base/${name}.jar"
      mv -f "$JAR_DIR/${name}.jar.tmp" "$JAR_DIR/${name}.jar"
    done
    curl -fSL -H "User-Agent: MaithilArt-Deployer" -o "$JAR_DIR/SHA256SUMS.txt" "$direct_base/SHA256SUMS.txt" || true
  fi
  verify_jars
}

build_local() {
  load_env 0
  [[ -f "$ROOT_DIR/pom.xml" ]] || { log_err "No pom.xml in $ROOT_DIR"; exit 1; }
  cd "$ROOT_DIR"
  mvn -B -T 1C clean package -DskipTests
  for entry in "${SERVICES[@]}"; do
    IFS=':' read -r name _port _phase _heap <<< "$entry"
    local jar
    jar="$(find "$ROOT_DIR/$name/target" -maxdepth 1 -type f -name "*.jar" ! -name "*.original" ! -name "*-plain.jar" | head -n 1)"
    [[ -n "$jar" ]] || { log_err "Runnable JAR not found for $name"; exit 1; }
    cp -f "$jar" "$JAR_DIR/${name}.jar"
  done
  log_ok "Built and staged all 11 JARs in $JAR_DIR"
}

stop_all() {
  if [[ -f "$PID_FILE" ]]; then
    tail -n +2 "$PID_FILE" | while IFS=',' read -r name port pid _ts; do
      if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
        log_info "Stopping $name (PID $pid)..."
        kill "$pid" 2>/dev/null || true
        sleep 1
        kill -9 "$pid" 2>/dev/null || true
      fi
    done
    rm -f "$PID_FILE"
  fi
  log_ok "Stopped running services"
}

wait_phase_health() {
  local phase="$1"
  local timeout_sec="${HEALTH_TIMEOUT_SEC:-90}"
  for entry in "${SERVICES[@]}"; do
    IFS=':' read -r name port svc_phase _heap <<< "$entry"
    [[ "$svc_phase" == "$phase" ]] || continue
    local pid
    pid="$(awk -F',' -v n="$name" '$1==n {print $3}' "$PID_FILE" | tail -n 1)"
    local waited=0 ok=0
    while (( waited < timeout_sec )); do
      if [[ -n "$pid" ]] && ! kill -0 "$pid" 2>/dev/null; then
        log_err "$name exited prematurely! Last log lines:"
        tail -n 25 "$MAITHIL_LOG_DIR/${name}-console.err.log" "$MAITHIL_LOG_DIR/${name}.log" 2>/dev/null || true
        exit 1
      fi
      if curl -fsS "http://127.0.0.1:$port/actuator/health" 2>/dev/null | grep -q '"UP"'; then
        ok=1
        break
      fi
      sleep 2
      waited=$((waited + 2))
    done
    if (( ok == 1 )); then
      log_ok "$name UP on :$port"
    else
      log_warn "$name did not become UP within ${timeout_sec}s (check $MAITHIL_LOG_DIR/${name}.log)"
    fi
  done
}

start_all() {
  preflight 1
  echo "service,port,pid,started_at" > "$PID_FILE"

  for phase in 1 2 3 4; do
    echo ""
    echo "=== Starting Phase $phase ==="
    for entry in "${SERVICES[@]}"; do
      IFS=':' read -r name port svc_phase heap <<< "$entry"
      [[ "$svc_phase" == "$phase" ]] || continue
      if [[ "$name" == "api-gateway" && -n "${MAITHIL_HEAP_GATEWAY:-}" ]]; then
        heap="$MAITHIL_HEAP_GATEWAY"
      elif [[ -n "${MAITHIL_HEAP_DEFAULT:-}" ]]; then
        heap="$MAITHIL_HEAP_DEFAULT"
      fi
      local active_profile="${SPRING_PROFILES_ACTIVE:-${APP_ENV:-prod}}"
      log_info "Launching $name on :$port (profile=$active_profile)..."
      # shellcheck disable=SC2086
      nohup "$JAVA_BIN" $heap -Dfile.encoding=UTF-8 "-Dspring.profiles.active=$active_profile" "-Dmaithil.logging.file-path=$MAITHIL_LOG_DIR" \
        -jar "$JAR_DIR/${name}.jar" \
        > "$MAITHIL_LOG_DIR/${name}-console.out.log" \
        2> "$MAITHIL_LOG_DIR/${name}-console.err.log" &
      local pid=$!
      echo "${name},${port},${pid},$(date -Iseconds)" >> "$PID_FILE"
    done
    wait_phase_health "$phase"
  done

  echo ""
  log_ok "All MaithilArt services started! Gateway: http://localhost:8083 | Logs: $MAITHIL_LOG_DIR"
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
  doctor|preflight)
    if compgen -G "$JAR_DIR/*.jar" >/dev/null; then
      preflight 1
    else
      preflight 0
      log_info "JARs not downloaded yet - run '$0 deploy' to download and start."
    fi
    ;;
  init-db)          load_env 1; ensure_database ;;
  download)         download_jars ;;
  build)            build_local ;;
  start)            start_all ;;
  stop)             stop_all ;;
  restart)          stop_all; start_all ;;
  refresh|deploy)   download_jars; stop_all; start_all ;;
  status)           status_all ;;
  logs)
    load_env 0
    if [[ -n "${2:-}" ]]; then
      tail -n 120 -f "$MAITHIL_LOG_DIR/${2}.log"
    else
      tail -n 30 "$MAITHIL_LOG_DIR"/*-error.log 2>/dev/null || echo "No errors in $MAITHIL_LOG_DIR"
    fi
    ;;
  *)
    echo "Usage: $0 {deploy|refresh|download|build|start|stop|restart|status|logs [service]|doctor|init-db}" >&2
    exit 1
    ;;
esac
