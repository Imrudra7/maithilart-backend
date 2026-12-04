$ErrorActionPreference = "Stop"

$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
$LocalDir = Join-Path $RepoRoot ".local"
$LogDir = Join-Path $LocalDir "logs"
$PidFile = Join-Path $LocalDir "pids.csv"

New-Item -ItemType Directory -Force -Path $LogDir | Out-Null
"service,pid" | Set-Content -Path $PidFile

$Services = @(
    @{ Name = "auth-service"; Path = "auth-service" },
    @{ Name = "user-service"; Path = "user-service" },
    @{ Name = "product-service"; Path = "product-service" },
    @{ Name = "pagebuilder-service"; Path = "pagebuilder-service" },
    @{ Name = "api-gateway"; Path = "api-gateway" }
)

foreach ($Service in $Services) {
    $WorkDir = Join-Path $RepoRoot $Service.Path
    $StdOut = Join-Path $LogDir "$($Service.Name).out.log"
    $StdErr = Join-Path $LogDir "$($Service.Name).err.log"

    Write-Host "Starting $($Service.Name)..."
    $Process = Start-Process `
        -FilePath (Join-Path $WorkDir "mvnw.cmd") `
        -ArgumentList @("spring-boot:run", "-Dspring-boot.run.profiles=local") `
        -WorkingDirectory $WorkDir `
        -RedirectStandardOutput $StdOut `
        -RedirectStandardError $StdErr `
        -WindowStyle Hidden `
        -PassThru

    "$($Service.Name),$($Process.Id)" | Add-Content -Path $PidFile
    Start-Sleep -Seconds 4
}

Write-Host ""
Write-Host "Started local services. Logs: $LogDir"
Write-Host "Gateway: http://localhost:8083"
Write-Host "Auth: http://localhost:8082"
Write-Host "User: http://localhost:8084"
Write-Host "Product: http://localhost:8085"
Write-Host "Pagebuilder: http://localhost:8090/api"
Write-Host ""
Write-Host "Stop them with: .\scripts\stop-local.ps1"
