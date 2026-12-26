# MaithilArt Free Services Integration Guide

All integrations below are **100% free tier** and **opt-in via environment variables** (Brevo email remains completely untouched).

---

## 1. Telegram Admin Alerts (`notification-service`)
1. Open `@BotFather` on Telegram -> `/newbot` -> copy `BOT_TOKEN`.
2. Message your new bot, then open `https://api.telegram.org/bot<BOT_TOKEN>/getUpdates` to copy your `chat.id`.
3. Add to `.env`:
   ```env
   MAITHIL_TELEGRAM_ENABLED=true
   MAITHIL_TELEGRAM_BOT_TOKEN=123456:ABC-DEF...
   MAITHIL_TELEGRAM_CHAT_ID=987654321
   ```

## 2. Android SIM SMS Gateway (100 Free Daily SMS)
1. On your Android phone in Termux:
   ```bash
   pkg install termux-api python -y
   SMS_GATEWAY_TOKEN=mysecret python3 ~/maithilart-backend/mobile-deploy/sms-gateway.py
   ```
2. Add to backend `.env`:
   ```env
   NOTIFICATION_SMS_PROVIDER=webhook
   NOTIFICATION_SMS_WEBHOOK_URL=http://<PHONE_OR_TUNNEL_URL>:8099
   NOTIFICATION_SMS_WEBHOOK_TOKEN=mysecret
   ```

## 3. Cloudflare Turnstile (Free CAPTCHA)
1. Cloudflare Dashboard -> **Turnstile** -> **Add site** (`maithilart.in`).
2. Add to backend `.env`:
   ```env
   MAITHIL_TURNSTILE_ENABLED=true
   MAITHIL_TURNSTILE_SECRET_KEY=0x4AAA...
   ```
3. Add to `maithilhaat/.env.local`:
   ```env
   NEXT_PUBLIC_TURNSTILE_SITE_KEY=0x4AAA...
   ```

## 4. Cloudflare R2 Object Storage (10 GB Free, Zero Egress)
1. Cloudflare Dashboard -> **R2** -> Create bucket `maithilart-backups` -> Create **API Token** (Object Read & Write).
2. Add to backend `.env`:
   ```env
   MAITHIL_R2_ENABLED=true
   MAITHIL_R2_ACCOUNT_ID=your_cf_account_id
   MAITHIL_R2_ACCESS_KEY_ID=your_r2_access_key
   MAITHIL_R2_SECRET_ACCESS_KEY=your_r2_secret_key
   MAITHIL_R2_BUCKET=maithilart-backups
   ```

## 5. Cloudflare Web Analytics, Email Routing & WAF
- **Web Analytics:** Cloudflare Dashboard -> **Web Analytics** -> Add `maithilart.in` -> set `NEXT_PUBLIC_CF_ANALYTICS_TOKEN=<token>` in `maithilhaat/.env.local`.
- **Email Routing:** Cloudflare Dashboard -> **Email** -> **Email Routing** -> route `support@maithilart.in` and `orders@maithilart.in` to your Gmail.
- **Rate Limiting (Free 1 rule):** Cloudflare Dashboard -> **Security -> WAF -> Rate limiting rules** -> protect `/auth/login` and `/auth/register` (e.g., 10 req / 1 min).

## 6. UptimeRobot (Free 50 Monitors)
- Add HTTP monitor for `https://server.maithilart.in/actuator/health` (5-min interval) + `https://maithilart.in` -> connect Telegram/Email alert.
