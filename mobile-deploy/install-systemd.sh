#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RUN_USER="${SUDO_USER:-$USER}"
TUNNEL_NAME="${TUNNEL_NAME:-maithil-tunnel}"
CF_BIN="$(command -v cloudflared || echo /usr/bin/cloudflared)"

echo "[install-systemd] Installing systemd services for user=$RUN_USER root=$ROOT_DIR..."

sudo tee /etc/systemd/system/maithilart-backend.service >/dev/null <<EOF
[Unit]
Description=MaithilArt 11 Microservices Fleet
After=network-online.target redis-server.service
Wants=network-online.target

[Service]
Type=forking
User=$RUN_USER
WorkingDirectory=$ROOT_DIR
ExecStart=/usr/bin/env bash $ROOT_DIR/mobile-deploy/start-all.sh
ExecStop=/usr/bin/env bash $ROOT_DIR/mobile-deploy/stop-all.sh
Restart=on-failure
RestartSec=15
TimeoutStartSec=300

[Install]
WantedBy=multi-user.target
EOF

sudo tee /etc/systemd/system/maithilart-tunnel.service >/dev/null <<EOF
[Unit]
Description=MaithilArt Cloudflare Tunnel ($TUNNEL_NAME)
After=network-online.target maithilart-backend.service
Wants=network-online.target

[Service]
Type=simple
User=$RUN_USER
ExecStart=$CF_BIN tunnel run $TUNNEL_NAME
Restart=always
RestartSec=10

[Install]
WantedBy=multi-user.target
EOF

sudo systemctl daemon-reload
sudo systemctl enable maithilart-backend.service maithilart-tunnel.service
echo "[install-systemd] Done! Services enabled for auto-start on boot."
echo "  Start now: sudo systemctl start maithilart-backend maithilart-tunnel"
echo "  Check:     sudo systemctl status maithilart-backend maithilart-tunnel"
