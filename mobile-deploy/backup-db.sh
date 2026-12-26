#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="$ROOT_DIR/.env"
BACKUP_DIR="$ROOT_DIR/backups"
mkdir -p "$BACKUP_DIR"

if [[ -f "$ENV_FILE" ]]; then
  set -a
  while IFS= read -r line || [[ -n "$line" ]]; do
    [[ -z "$line" || "$line" =~ ^[[:space:]]*# ]] && continue
    if [[ "$line" =~ ^[A-Za-z_][A-Za-z0-9_]*= ]]; then
      export "$line"
    fi
  done < "$ENV_FILE"
  set +a
fi

if ! command -v pg_dump >/dev/null 2>&1; then
  echo "[backup-db] ERROR: pg_dump not installed. Run: sudo apt install -y postgresql-client"
  exit 1
fi

DB_URL="${SPRING_DATASOURCE_URL:-${DB_URL:-}}"
if [[ -z "$DB_URL" ]]; then
  echo "[backup-db] ERROR: SPRING_DATASOURCE_URL / DB_URL not set in .env"
  exit 1
fi

# Strip jdbc: prefix if present
PG_URL="${DB_URL#jdbc:}"
STAMP="$(date +%Y%m%d-%H%M%S)"
OUT_FILE="$BACKUP_DIR/maithilart-db-$STAMP.sql.gz"

echo "[backup-db] Dumping database to $OUT_FILE..."
PGPASSWORD="${SPRING_DATASOURCE_PASSWORD:-${DB_PASSWORD:-}}" pg_dump "$PG_URL" | gzip -9 > "$OUT_FILE"

# Keep only last 7 days locally
find "$BACKUP_DIR" -type f -name "maithilart-db-*.sql.gz" -mtime +7 -delete
echo "[backup-db] Backup complete: $OUT_FILE ($(du -h "$OUT_FILE" | cut -f1))"
