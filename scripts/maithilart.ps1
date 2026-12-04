param(
    [Parameter(Position = 0)]
    [ValidateSet("deploy", "refresh", "download", "build", "start", "stop", "restart", "status", "logs")]
    [string]$Action = "status",

    [Parameter(Position = 1)]
    [string]$TargetService = "",

    [string]$EnvFile = "",
    [string]$Repo = "",
    [string]$Tag = "",
    [int]$HealthTimeoutSec = 90
)

$ErrorActionPreference = "Stop"

$ScriptDir = $PSScriptRoot
$RootDir = Resolve-Path (Join-Path $ScriptDir "..")
$RuntimeDir = Join-Path $RootDir "runtime"
$JarDir = Join-Path $RuntimeDir "jars"
$LogDir = if ($env:MAITHIL_LOG_DIR) { $env:MAITHIL_LOG_DIR } else { Join-Path $RootDir "logs" }
$PidFile = Join-Path $RuntimeDir "pids.csv"

if (-not $EnvFile) {
    $EnvFile = Join-Path $RootDir ".env"
}

$Services = @(
    @{ Name = "maithil-eventbus";     Port = 8091; Phase = 1; Heap = "-Xms128m -Xmx384m" },
    @{ Name = "auth-service";         Port = 8082; Phase = 1; Heap = "-Xms128m -Xmx384m" },
    @{ Name = "user-service";         Port = 8084; Phase = 2; Heap = "-Xms128m -Xmx384m" },
    @{ Name = "product-service";      Port = 8085; Phase = 2; Heap = "-Xms128m -Xmx384m" },
    @{ Name = "inventory-service";    Port = 8089; Phase = 2; Heap = "-Xms128m -Xmx384m" },
    @{ Name = "cart-service";         Port = 8086; Phase = 2; Heap = "-Xms128m -Xmx384m" },
    @{ Name = "order-service";        Port = 8087; Phase = 3; Heap = "-Xms128m -Xmx384m" },
    @{ Name = "payment-service";      Port = 8088; Phase = 3; Heap = "-Xms128m -Xmx384m" },
    @{ Name = "notification-service"; Port = 8090; Phase = 3; Heap = "-Xms128m -Xmx384m" },
    @{ Name = "batch-service";        Port = 9000; Phase = 3; Heap = "-Xms128m -Xmx384m" },
    @{ Name = "api-gateway";          Port = 8083; Phase = 4; Heap = "-Xms192m -Xmx512m" }
)

function Load-DotEnv {
    param([string]$Path)
    if (-not (Test-Path $Path)) {
        Write-Warning "Env file not found at $Path. Using defaults + current shell env."
        return
    }
    Write-Host "Loading environment from $Path..."
    foreach ($line in Get-Content $Path) {
        $trimmed = $line.Trim()
        if (-not $trimmed -or $trimmed.StartsWith("#")) { continue }
        $idx = $trimmed.IndexOf("=")
        if ($idx -lt 1) { continue }
        $key = $trimmed.Substring(0, $idx).Trim()
        $val = $trimmed.Substring($idx + 1).Trim()
        if (($val.StartsWith('"') -and $val.EndsWith('"')) -or ($val.StartsWith("'") -and $val.EndsWith("'"))) {
            $val = $val.Substring(1, $val.Length - 2)
        }
        [Environment]::SetEnvironmentVariable($key, $val, "Process")
    }
}

function Test-TcpPort {
    param([string]$HostName, [int]$Port, [string]$Label)
    try {
        $client = New-Object System.Net.Sockets.TcpClient
        $async = $client.BeginConnect($HostName, $Port, $null, $null)
        $wait = $async.AsyncWaitHandle.WaitOne(2000, $false)
        if (-not $wait -or -not $client.Connected) {
            $client.Close()
            throw "Cannot reach $Label at ${HostName}:${Port}"
        }
        $client.EndConnect($async)
        $client.Close()
        Write-Host "[OK] $Label reachable at ${HostName}:${Port}" -ForegroundColor Green
    } catch {
        throw "Prerequisite check failed: $Label is NOT reachable at ${HostName}:${Port}. Start PostgreSQL/Redis first."
    }
}

function Ensure-Directories {
    New-Item -ItemType Directory -Force -Path $RuntimeDir, $JarDir, $LogDir | Out-Null
    [Environment]::SetEnvironmentVariable("MAITHIL_LOG_DIR", $LogDir, "Process")
}

function Download-JarsFromGitHub {
    Ensure-Directories
    Load-DotEnv -Path $EnvFile

    $effectiveRepo = if ($Repo) { $Repo } elseif ($env:GITHUB_REPO) { $env:GITHUB_REPO } else { "" }
    $effectiveTag = if ($Tag) { $Tag } elseif ($env:GITHUB_RELEASE_TAG) { $env:GITHUB_RELEASE_TAG } else { "latest" }
    if (-not $effectiveRepo) {
        throw "GITHUB_REPO is not set. Pass -Repo 'owner/repo' or set GITHUB_REPO in .env"
    }

    $headers = @{ "User-Agent" = "MaithilArt-Deployer" }
    if ($env:GITHUB_TOKEN) {
        $headers["Authorization"] = "Bearer $($env:GITHUB_TOKEN)"
    }

    $apiUrl = if ($effectiveTag -eq "latest") {
        "https://api.github.com/repos/$effectiveRepo/releases/latest"
    } else {
        "https://api.github.com/repos/$effectiveRepo/releases/tags/$effectiveTag"
    }

    Write-Host "Fetching release metadata from $apiUrl..."
    $release = Invoke-RestMethod -Uri $apiUrl -Headers $headers -Method Get

    foreach ($svc in $Services) {
        $assetName = "$($svc.Name).jar"
        $asset = $release.assets | Where-Object { $_.name -eq $assetName } | Select-Object -First 1
        if (-not $asset) {
            throw "Missing release asset: $assetName in release '$($release.tag_name)'"
        }
        $dest = Join-Path $JarDir $assetName
        $tmpDest = "$dest.tmp"
        Write-Host "Downloading $assetName ($([math]::Round($asset.size / 1MB, 1)) MB)..."
        $dlHeaders = @{ "User-Agent" = "MaithilArt-Deployer"; "Accept" = "application/octet-stream" }
        if ($env:GITHUB_TOKEN) {
            $dlHeaders["Authorization"] = "Bearer $($env:GITHUB_TOKEN)"
        }
        Invoke-WebRequest -Uri $asset.url -Headers $dlHeaders -OutFile $tmpDest
        Move-Item -Force $tmpDest $dest
    }

    $sumAsset = $release.assets | Where-Object { $_.name -eq "SHA256SUMS.txt" } | Select-Object -First 1
    if ($sumAsset) {
        $sumFile = Join-Path $JarDir "SHA256SUMS.txt"
        $dlHeaders = @{ "User-Agent" = "MaithilArt-Deployer"; "Accept" = "application/octet-stream" }
        if ($env:GITHUB_TOKEN) { $dlHeaders["Authorization"] = "Bearer $($env:GITHUB_TOKEN)" }
        Invoke-WebRequest -Uri $sumAsset.url -Headers $dlHeaders -OutFile $sumFile

        Write-Host "Verifying SHA256 checksums..."
        foreach ($line in Get-Content $sumFile) {
            if ($line -match '^([a-fA-F0-9]{64})\s+\*?(.+)$') {
                $expected = $Matches[1].ToLowerInvariant()
                $file = Join-Path $JarDir $Matches[2].Trim()
                if (Test-Path $file) {
                    $actual = (Get-FileHash -Algorithm SHA256 -Path $file).Hash.ToLowerInvariant()
                    if ($actual -ne $expected) {
                        throw "Checksum mismatch for $($Matches[2]): expected $expected, got $actual"
                    }
                }
            }
        }
        Write-Host "[OK] All JAR checksums verified." -ForegroundColor Green
    }
}

function Build-LocalJars {
    Ensure-Directories
    Write-Host "Building all modules from source with Maven..."
    Push-Location $RootDir
    try {
        & mvn -B -T 1C clean package -DskipTests
        if ($LASTEXITCODE -ne 0) { throw "Maven build failed with exit code $LASTEXITCODE" }
        foreach ($svc in $Services) {
            $targetDir = Join-Path (Join-Path $RootDir $svc.Name) "target"
            $jar = Get-ChildItem -Path $targetDir -Filter "*.jar" |
                Where-Object { $_.Name -notmatch '\.original$|-plain\.jar$' } |
                Select-Object -First 1
            if (-not $jar) { throw "Runnable JAR not found in $targetDir" }
            Copy-Item -Force $jar.FullName (Join-Path $JarDir "$($svc.Name).jar")
        }
        Write-Host "[OK] Built and staged all 11 JARs in $JarDir" -ForegroundColor Green
    } finally {
        Pop-Location
    }
}

function Stop-AllServices {
    if (Test-Path $PidFile) {
        $rows = Import-Csv $PidFile
        foreach ($row in $rows) {
            if ($row.pid) {
                $p = Get-Process -Id ([int]$row.pid) -ErrorAction SilentlyContinue
                if ($p) {
                    Write-Host "Stopping $($row.service) (PID $($row.pid))..."
                    Stop-Process -Id ([int]$row.pid) -Force -ErrorAction SilentlyContinue
                }
            }
        }
        Remove-Item -Force $PidFile -ErrorAction SilentlyContinue
    }

    foreach ($svc in $Services) {
        if (Get-Command Get-NetTCPConnection -ErrorAction SilentlyContinue) {
            $conns = Get-NetTCPConnection -LocalPort $svc.Port -State Listen -ErrorAction SilentlyContinue
            foreach ($c in $conns) {
                Write-Host "Freeing port $($svc.Port) ($($svc.Name), PID $($c.OwningProcess))..."
                Stop-Process -Id $c.OwningProcess -Force -ErrorAction SilentlyContinue
            }
        }
    }
    Write-Host "[OK] All services stopped." -ForegroundColor Green
}

function Wait-ForHealth {
    param([array]$PhaseServices)
    $deadline = (Get-Date).AddSeconds($HealthTimeoutSec)
    foreach ($svc in $PhaseServices) {
        $url = "http://127.0.0.1:$($svc.Port)/actuator/health"
        $healthy = $false
        while ((Get-Date) -lt $deadline) {
            try {
                $res = Invoke-RestMethod -Uri $url -TimeoutSec 3 -Method Get
                if ($res.status -eq "UP") {
                    $healthy = $true
                    break
                }
            } catch {
                Start-Sleep -Seconds 2
            }
        }
        if ($healthy) {
            Write-Host "[UP] $($svc.Name) on :$($svc.Port)" -ForegroundColor Green
        } else {
            Write-Warning "$($svc.Name) did not report UP within ${HealthTimeoutSec}s. Check $LogDir\$($svc.Name).log"
        }
    }
}

function Start-AllServices {
    Ensure-Directories
    Load-DotEnv -Path $EnvFile

    if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
        throw "java not found in PATH. Install Java 21 first."
    }

    $redisHost = if ($env:SPRING_REDIS_HOST) { $env:SPRING_REDIS_HOST } else { "localhost" }
    $redisPort = if ($env:SPRING_REDIS_PORT) { [int]$env:SPRING_REDIS_PORT } else { 6379 }
    $dbHost = "localhost"
    $dbPort = 5432
    if ($env:SPRING_DATASOURCE_URL -match 'jdbc:postgresql://([^:/]+)(?::(\d+))?/') {
        $dbHost = $Matches[1]
        if ($Matches[2]) { $dbPort = [int]$Matches[2] }
    }

    Test-TcpPort -HostName $dbHost -Port $dbPort -Label "PostgreSQL"
    Test-TcpPort -HostName $redisHost -Port $redisPort -Label "Redis"

    foreach ($svc in $Services) {
        $jarPath = Join-Path $JarDir "$($svc.Name).jar"
        if (-not (Test-Path $jarPath)) {
            throw "Missing $jarPath. Run '.\scripts\maithilart.ps1 download' or '.\scripts\maithilart.ps1 build' first."
        }
    }

    "service,port,pid,startedAt" | Set-Content -Path $PidFile

    $phases = $Services | Group-Object { $_.Phase } | Sort-Object Name
    foreach ($phaseGroup in $phases) {
        Write-Host ""
        Write-Host "=== Starting Phase $($phaseGroup.Name) ===" -ForegroundColor Cyan
        foreach ($svc in $phaseGroup.Group) {
            $jarPath = Join-Path $JarDir "$($svc.Name).jar"
            $outLog = Join-Path $LogDir "$($svc.Name)-console.out.log"
            $errLog = Join-Path $LogDir "$($svc.Name)-console.err.log"

            $heapParts = $svc.Heap -split "\s+"
            $javaArgs = @() + $heapParts + @(
                "-Dfile.encoding=UTF-8",
                "-Dmaithil.logging.file-path=$LogDir",
                "-jar", $jarPath
            )

            Write-Host "Launching $($svc.Name) on :$($svc.Port)..."
            $proc = Start-Process -FilePath "java" `
                -ArgumentList $javaArgs `
                -WorkingDirectory $RootDir `
                -RedirectStandardOutput $outLog `
                -RedirectStandardError $errLog `
                -WindowStyle Hidden `
                -PassThru

            "$($svc.Name),$($svc.Port),$($proc.Id),$((Get-Date).ToString('o'))" | Add-Content -Path $PidFile
        }
        Wait-ForHealth -PhaseServices $phaseGroup.Group
    }

    Write-Host ""
    Write-Host "All MaithilArt backend services started!" -ForegroundColor Green
    Write-Host "API Gateway: http://localhost:8083"
    Write-Host "Batch Engine: http://localhost:9000"
    Write-Host "Logs Directory: $LogDir"
}

function Show-Status {
    $pidMap = @{}
    if (Test-Path $PidFile) {
        foreach ($r in Import-Csv $PidFile) { $pidMap[$r.service] = $r.pid }
    }
    foreach ($svc in $Services) {
        $pId = if ($pidMap.ContainsKey($svc.Name)) { $pidMap[$svc.Name] } else { "-" }
        $health = "DOWN"
        try {
            $res = Invoke-RestMethod -Uri "http://127.0.0.1:$($svc.Port)/actuator/health" -TimeoutSec 2 -Method Get
            if ($res.status) { $health = $res.status }
        } catch { }
        $color = if ($health -eq "UP") { "Green" } else { "Red" }
        Write-Host ("{0,-22} port={1,-5} pid={2,-7} health={3}" -f $svc.Name, $svc.Port, $pId, $health) -ForegroundColor $color
    }
}

function Show-Logs {
    if ($TargetService) {
        $file = Join-Path $LogDir "$TargetService.log"
        if (-not (Test-Path $file)) { $file = Join-Path $LogDir "$TargetService-console.out.log" }
        if (-not (Test-Path $file)) { throw "Log file not found for $TargetService in $LogDir" }
        Get-Content -Path $file -Tail 120 -Wait
    } else {
        Get-ChildItem -Path $LogDir -Filter "*-error.log" -ErrorAction SilentlyContinue | ForEach-Object {
            if ($_.Length -gt 0) {
                Write-Host "=== $($_.Name) ===" -ForegroundColor Yellow
                Get-Content $_.FullName -Tail 20
            }
        }
    }
}

switch ($Action) {
    "download" { Download-JarsFromGitHub }
    "build"    { Build-LocalJars }
    "start"    { Start-AllServices }
    "stop"     { Stop-AllServices }
    "restart"  { Stop-AllServices; Start-AllServices }
    "refresh"  { Download-JarsFromGitHub; Stop-AllServices; Start-AllServices }
    "deploy"   { Download-JarsFromGitHub; Stop-AllServices; Start-AllServices }
    "status"   { Show-Status }
    "logs"     { Show-Logs }
}
