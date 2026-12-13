#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PIDS_DIR="$ROOT_DIR/pids"
LOGS_DIR="$ROOT_DIR/logs"
mkdir -p "$PIDS_DIR" "$LOGS_DIR"

TUNNEL_NAME="${TUNNEL_NAME:-maithil-tunnel}"
PID_FILE="$PIDS_DIR/cloudflared.pid"
LOG_FILE="$LOGS_DIR/cloudflared.log"

is_running() {
  [[ -f "$PID_FILE" ]] && kill -0 "$(cat "$PID_FILE")" 2>/dev/null
}

start_tunnel() {
  if is_running; then
    echo "[tunnel] $TUNNEL_NAME already running (PID $(cat "$PID_FILE"))."
    return 0
  fi

  if ! command -v cloudflared >/dev/null 2>&1; then
    echo "[tunnel] ERROR: cloudflared is not installed."
    exit 1
  fi

  if [[ ! -f "$HOME/.cloudflared/config.yml" ]]; then
    echo "[tunnel] ERROR: $HOME/.cloudflared/config.yml not found."
    exit 1
  fi

  echo "[tunnel] Starting Cloudflare tunnel '$TUNNEL_NAME'..."
  nohup cloudflared tunnel run "$TUNNEL_NAME" > "$LOG_FILE" 2>&1 &
  echo $! > "$PID_FILE"
  sleep 2

  if is_running; then
    echo "[tunnel] $TUNNEL_NAME UP (PID $(cat "$PID_FILE")). Logs: $LOG_FILE"
  else
    echo "[tunnel] ERROR: $TUNNEL_NAME failed to stay up. Check $LOG_FILE"
    exit 1
  fi
}

stop_tunnel() {
  if is_running; then
    local pid
    pid="$(cat "$PID_FILE")"
    echo "[tunnel] Stopping $TUNNEL_NAME (PID $pid)..."
    kill "$pid" 2>/dev/null || true
    for _ in {1..10}; do
      if ! kill -0 "$pid" 2>/dev/null; then
        rm -f "$PID_FILE"
        echo "[tunnel] Stopped."
        return 0
      fi
      sleep 1
    done
    kill -9 "$pid" 2>/dev/null || true
    rm -f "$PID_FILE"
    echo "[tunnel] Force stopped."
  else
    rm -f "$PID_FILE"
    echo "[tunnel] Not running."
  fi
}

status_tunnel() {
  if is_running; then
    echo "[tunnel] $TUNNEL_NAME: UP (PID $(cat "$PID_FILE"))"
  else
    echo "[tunnel] $TUNNEL_NAME: DOWN"
  fi
}

case "${1:-}" in
  start)   start_tunnel ;;
  stop)    stop_tunnel ;;
  restart) stop_tunnel; start_tunnel ;;
  status)  status_tunnel ;;
  logs)    tail -n 40 -f "$LOG_FILE" ;;
  *)
    echo "Usage: $0 {start|stop|restart|status|logs}"
    exit 1
    ;;
esac
