u# MaithilArt Mobile / Linux Production Deployment

Run all 11 Spring Boot microservices cleanly on an Android phone (Termux) or low-RAM Linux VPS using the exact same folder structure (`maithilart-backend/`), Neon Cloud PostgreSQL, local Redis, and Cloudflare Tunnel (`server.maithilart.in`).

## 1. One-Time Termux Setup (Android)
Install Termux from **F-Droid**, then run:
```bash
pkg update && pkg upgrade -y
pkg install openjdk-21 git maven redis tmux cloudflared curl -y
git clone https://github.com/Imrudra7/maithilart-backend.git
cd maithilart-backend
chmod +x mobile-deploy/*.sh
```

## 2. Configure `.env`
Create `maithilart-backend/.env` with your **PROD Neon PostgreSQL** credentials, Brevo keys, Google OAuth client ID, and `MAITHIL_GRPC_ENABLED=true`.

> **Important:** Set Termux battery usage to **Unrestricted** in Android Settings so background Java processes are never killed when the screen turns off.

## 3. Build & Start
```bash
./mobile-deploy/build-all.sh
./mobile-deploy/start-all.sh
./mobile-deploy/status.sh
```

## 4. Expose Publicly via Cloudflare Tunnel
```bash
cloudflared tunnel run <your-tunnel-name>
```
Logs from all 11 services are automatically written to `maithilart-backend/logs/` and can be viewed live, zipped, downloaded, or cleared from **HaatManager → System & Logs (`/admin/logs`)** and **Monitoring (`/admin/monitoring`)**.

## 5. Stop All Services
```bash
./mobile-deploy/stop-all.sh
```
