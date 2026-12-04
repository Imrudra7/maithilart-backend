$ErrorActionPreference = "Stop"

$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
$PidFile = Join-Path $RepoRoot ".local\pids.csv"
$ServicePorts = @(8082, 8083, 8084, 8085, 8090)

function Stop-PortOwners {
    param([int]$Port)

    if (Get-Command Get-NetTCPConnection -ErrorAction SilentlyContinue) {
        $Connections = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
        foreach ($Conn in $Connections) {
            $ProcessId = $Conn.OwningProcess
            $Process = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
            if ($Process) {
                Write-Host "Stopping process $($Process.ProcessName) ($ProcessId) listening on port $Port..."
                Stop-Process -Id $ProcessId -Force
            }
        }
    }
    else {
        $Netstat = netstat -ano | Select-String ":$Port\s"
        foreach ($Line in $Netstat) {
            if ($Line -match '\s+(\d+)$') {
                $ProcessId = [int]$Matches[1]
                $Process = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
                if ($Process) {
                    Write-Host "Stopping process $($Process.ProcessName) ($ProcessId) listening on port $Port..."
                    Stop-Process -Id $ProcessId -Force
                }
            }
        }
    }
}

if (Test-Path $PidFile) {
    $Rows = Import-Csv $PidFile
    foreach ($Row in $Rows) {
        $PidNumber = [int]$Row.pid
        $Process = Get-Process -Id $PidNumber -ErrorAction SilentlyContinue
        if ($Process) {
            Write-Host "Stopping $($Row.service) ($PidNumber)..."
            Stop-Process -Id $PidNumber -Force
        }
    }
    Remove-Item -LiteralPath $PidFile -Force
}
else {
    Write-Host "No local pid file found."
}

foreach ($Port in $ServicePorts) {
    Stop-PortOwners -Port $Port
}

Write-Host "Stopped local services and cleared ports: $($ServicePorts -join ', ') ."
