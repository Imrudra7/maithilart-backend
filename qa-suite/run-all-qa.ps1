param(
    [string]$BaseUrl = "http://127.0.0.1:8083",
    [switch]$SkipThroughput
)

$ErrorActionPreference = "Continue"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path

Write-Host "=====================================================" -ForegroundColor Cyan
Write-Host "  MaithilArt QA, Resilience & Throughput Runner" -ForegroundColor Cyan
Write-Host "  Target: $BaseUrl" -ForegroundColor Gray
Write-Host "=====================================================" -ForegroundColor Cyan

$funcScripts = @(
    "01-functionality\test-auth-user.mjs",
    "01-functionality\test-catalog-discovery.mjs",
    "01-functionality\test-cart-lifecycle.mjs",
    "01-functionality\test-order-checkout-e2e.mjs",
    "01-functionality\test-payment-webhooks.mjs",
    "01-functionality\test-e2e-buying-journey.mjs",
    "01-functionality\test-notifications-preferences.mjs",
    "01-functionality\test-microservices-and-batch.mjs",
    "01-functionality\test-remaining-apis-and-db.mjs"
)

$resilScripts = @(
    "02-resilience\test-security-rbac.mjs",
    "02-resilience\test-concurrency-idempotency.mjs",
    "02-resilience\test-timeouts-fallbacks.mjs"
)

Write-Host "`n[1/3] Running Functionality Suites..." -ForegroundColor Yellow
foreach ($s in $funcScripts) {
    $p = Join-Path $root $s
    Write-Host "`n--- $s ---" -ForegroundColor White
    node $p
    if ($LASTEXITCODE -ne 0) {
        Write-Host "[ERROR] Functionality script $s exited with code $LASTEXITCODE" -ForegroundColor Red
    }
}

Write-Host "`n[2/3] Running Resilience, Security & Concurrency Suites..." -ForegroundColor Yellow
foreach ($s in $resilScripts) {
    $p = Join-Path $root $s
    Write-Host "`n--- $s ---" -ForegroundColor White
    node $p
}

if (-not $SkipThroughput) {
    Write-Host "`n[3/3] Running k6 Throughput & Data Scaling Suites..." -ForegroundColor Yellow
    & (Join-Path $root "03-throughput\run-k6-suite.ps1") -BaseUrl $BaseUrl
} else {
    Write-Host "`n[3/3] Skipping k6 Throughput Suites (-SkipThroughput set)" -ForegroundColor DarkGray
}

$genScript = Join-Path $root "04-reports\generate-reports.mjs"
if (Test-Path $genScript) {
    Write-Host "`n[Reports] Generating Excel (.xlsx) and TXT reports..." -ForegroundColor Green
    node $genScript
}

Write-Host "`nCompleted QA suite run. Reports saved under $root\04-reports\" -ForegroundColor Green
