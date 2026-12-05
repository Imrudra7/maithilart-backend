# MaithilArt End-to-End QA, Resilience & Throughput Test Suite

Structured, re-runnable automated QA & Performance verification suite covering all microservices behind `api-gateway` (`http://127.0.0.1:8083`).

## Folder Structure

- `config/env.json` — Target URLs, microservice health ports, SLO latency/error thresholds.
- `lib/http-client.mjs` — Shared HTTP client (cookie jar, timing, payload byte sizes, test assertion ledger).
- `lib/xlsx-writer.mjs` — Dependency-free multi-sheet `.xlsx` generator.
- `01-functionality/` — Feature, Business Flow, Positive/Negative, Boundary & Error-handling tests:
  - `test-auth-user.mjs` — Registration, validation, login, refresh, logout/blacklist, profile, wishlist.
  - `test-catalog-discovery.mjs` — Public categories, product listing/slug/UUID lookups, merchants, bad UUID handling.
  - `test-cart-lifecycle.mjs` — Cart creation, add/increase/decrease/delete/clear, negative quantity, invalid methods, cross-user IDOR.
  - `test-order-checkout-e2e.mjs` — Checkout pending-order reuse, address sync/update, cart-change cancellation, stock checks, idempotency keys.
  - `test-payment-webhooks.mjs` — Webhook signature checks, Razorpay/UPI failure/retry behavior, COD confirmation, owner authorization.
  - `test-e2e-buying-journey.mjs` — End-to-end buying journey (`BUY-01..16`): register/login, slug/id product detail, cart qty & stock guard, checkout reuse/cancel-rebuy, COD confirm, concurrent payment lock, orders & empty cart verification, repeat purchase.
  - `test-notifications-preferences.mjs` — Notification preferences, `/my` ledger, newsletter subscribe/unsubscribe, invalid tokens.
- `02-resilience/` — Security, RBAC, Concurrency, Fallbacks, Timeouts:
  - `test-security-rbac.mjs` — Unauthenticated blocks, `USER` → `/admin/**` RBAC matrix, forged `X-User-Id`/`X-Gateway-Secret` header stripping, internal endpoint leaks, actuator exposure.
  - `test-concurrency-idempotency.mjs` — Concurrent identical idempotency key storm, parallel `placeOrder`, parallel `addToCart`, parallel wishlist toggles.
  - `test-timeouts-fallbacks.mjs` — Latency SLOs, malformed JSON, SQLi/XSS sanitization probes, oversized inputs, rate limiter check, exposed debug endpoints.
- `03-throughput/` — k6 Scalability & Throughput Scenarios:
  - `k6-01-baseline-dawn.js` — Base / Dawn load (`5` VUs steady).
  - `k6-02-dawn-to-dusk-ramp.js` — Dawn-to-Dusk traffic wave (`5 -> 25 -> 60 -> 120 -> 200 -> 20` VUs).
  - `k6-03-peak-spike-authenticated.js` — Peak surge (`250` VUs mixed browse + authenticated read/write simulation).
  - `k6-04-data-scaling-small-vs-large.js` — Small vs Large response payload & bulk variant latency comparison.
- `04-reports/` — Generated `.xlsx`, `.txt`, and `.json` audit & test reports.

## How to Re-Run Anytime

Run everything (Functionality + Resilience + k6 Throughput + Excel/TXT Reports):
```powershell
powershell -ExecutionPolicy Bypass -File .\qa-suite\run-all-qa.ps1
```

Skip k6 load tests (quick functional + security smoke check):
```powershell
powershell -ExecutionPolicy Bypass -File .\qa-suite\run-all-qa.ps1 -SkipThroughput
```

Run a single category script:
```powershell
node .\qa-suite\01-functionality\test-cart-lifecycle.mjs
node .\qa-suite\02-resilience\test-security-rbac.mjs
```
