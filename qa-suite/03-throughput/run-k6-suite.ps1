param(
    [string]$BaseUrl = "http://127.0.0.1:8083"
)

$ErrorActionPreference = "Stop"
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$reportDir = Resolve-Path (Join-Path $scriptDir "..\04-reports")
$k6Exe = "C:\Program Files\k6\k6.exe"
if (!(Test-Path $k6Exe)) {
    $cmd = Get-Command k6 -ErrorAction SilentlyContinue
    if ($cmd) { $k6Exe = $cmd.Source } else { throw "k6 executable not found" }
}

$tests = @(
    @{ Name = "k6-01-baseline-dawn"; File = "k6-01-baseline-dawn.js" },
    @{ Name = "k6-02-dawn-to-dusk-ramp"; File = "k6-02-dawn-to-dusk-ramp.js" },
    @{ Name = "k6-03-peak-spike-authenticated"; File = "k6-03-peak-spike-authenticated.js" },
    @{ Name = "k6-04-data-scaling-small-vs-large"; File = "k6-04-data-scaling-small-vs-large.js" }
)

foreach ($t in $tests) {
    $scriptPath = Join-Path $scriptDir $t.File
    $summaryPath = Join-Path $reportDir "$($t.Name)-summary.json"
    Write-Host ""
    Write-Host "=== Running $($t.Name) ===" -ForegroundColor Cyan
    & $k6Exe run -e "BASE_URL=$BaseUrl" "--summary-export=$summaryPath" $scriptPath
    Write-Host "Saved summary: $summaryPath (exit=$LASTEXITCODE)" -ForegroundColor Gray
}
