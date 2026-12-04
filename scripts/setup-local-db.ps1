$ErrorActionPreference = "Stop"

$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
Set-Location $RepoRoot

$PsqlCommand = Get-Command psql -ErrorAction SilentlyContinue
$PsqlPath = if ($PsqlCommand) { $PsqlCommand.Source } else { $null }

if (-not $PsqlPath) {
    $PsqlPath = Get-ChildItem -Path "C:\Program Files\PostgreSQL" -Recurse -Filter psql.exe -ErrorAction SilentlyContinue |
        Select-Object -ExpandProperty FullName -First 1
}

if (-not $PsqlPath) {
    $PsqlPath = Get-ChildItem -Path "C:\Program Files (x86)\PostgreSQL" -Recurse -Filter psql.exe -ErrorAction SilentlyContinue |
        Select-Object -ExpandProperty FullName -First 1
}

if (-not $PsqlPath) {
    $PsqlPath = Get-ChildItem -Path "$env:LOCALAPPDATA\Programs" -Recurse -Filter psql.exe -ErrorAction SilentlyContinue |
        Select-Object -ExpandProperty FullName -First 1
}

if (-not $PsqlPath) {
    $PsqlPath = Get-ChildItem -Path "$env:ProgramFiles" -Recurse -Filter psql.exe -ErrorAction SilentlyContinue |
        Select-Object -ExpandProperty FullName -First 1
}

if (-not $PsqlPath) {
    throw "psql.exe not found. Install PostgreSQL client tools or add PostgreSQL bin folder to PATH."
}

Write-Host "Using psql: $PsqlPath"
Write-Host "Bootstrapping local PostgreSQL database auth_db..."
& $PsqlPath -U postgres -f "init-db/local-bootstrap.psql"
if ($LASTEXITCODE -ne 0) {
    throw "PostgreSQL bootstrap failed. Check the postgres password and rerun this script."
}

Write-Host "Done. Local database auth_db/auth_user is ready."
