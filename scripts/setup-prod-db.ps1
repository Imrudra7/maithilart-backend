param(
    [string]$DbName = "auth_db",
    [string]$DbUser = "auth_user",
    [string]$DbPass = "auth123",
    [string]$PgSuperUser = "postgres",
    [string]$PgHost = "localhost",
    [int]$PgPort = 5432
)

$ErrorActionPreference = "Stop"
$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
Set-Location $RepoRoot

$PsqlCommand = Get-Command psql -ErrorAction SilentlyContinue
$PsqlPath = if ($PsqlCommand) { $PsqlCommand.Source } else { $null }

if (-not $PsqlPath) {
    $PsqlPath = Get-ChildItem -Path "C:\Program Files\PostgreSQL","C:\Program Files (x86)\PostgreSQL","$env:LOCALAPPDATA\Programs" -Recurse -Filter psql.exe -ErrorAction SilentlyContinue |
        Select-Object -ExpandProperty FullName -First 1
}

if (-not $PsqlPath) {
    throw "psql.exe not found. Install PostgreSQL or add its bin directory to PATH."
}

Write-Host "Using psql: $PsqlPath"
Write-Host "Bootstrapping PostgreSQL database '$DbName' for owner '$DbUser' on ${PgHost}:${PgPort}..."

& $PsqlPath -h $PgHost -p $PgPort -U $PgSuperUser `
    -v "db_name=$DbName" `
    -v "db_user=$DbUser" `
    -v "db_pass=$DbPass" `
    -f "init-db/prod-bootstrap.psql"

if ($LASTEXITCODE -ne 0) {
    throw "PostgreSQL bootstrap failed."
}

Write-Host "Database '$DbName' and all 12 schemas + communicator tables are ready."
