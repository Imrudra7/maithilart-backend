#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$REPO_ROOT"

DB_NAME="${1:-${DB_NAME:-auth_db}}"
DB_USER="${2:-${DB_USER:-auth_user}}"
DB_PASS="${3:-${DB_PASS:-auth123}}"
PG_HOST="${PG_HOST:-localhost}"
PG_PORT="${PG_PORT:-5432}"
PG_SUPERUSER="${PG_SUPERUSER:-postgres}"

if ! command -v psql >/dev/null 2>&1; then
  echo "ERROR: psql not found. Install postgresql / postgresql-client first." >&2
  exit 1
fi

echo "Bootstrapping PostgreSQL database '$DB_NAME' (owner '$DB_USER') on $PG_HOST:$PG_PORT..."
if [[ "$PG_HOST" == "localhost" && "$(id -u)" -eq 0 ]]; then
  su - postgres -c "psql -v db_name='$DB_NAME' -v db_user='$DB_USER' -v db_pass='$DB_PASS' -f '$REPO_ROOT/init-db/prod-bootstrap.psql'"
else
  psql -h "$PG_HOST" -p "$PG_PORT" -U "$PG_SUPERUSER" \
    -v "db_name=$DB_NAME" \
    -v "db_user=$DB_USER" \
    -v "db_pass=$DB_PASS" \
    -f "$REPO_ROOT/init-db/prod-bootstrap.psql"
fi

echo "Done. Database '$DB_NAME' and all 12 schemas + communicator tables are ready."
