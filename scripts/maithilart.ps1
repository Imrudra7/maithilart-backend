param(
    [Parameter(Position = 0)]
    [ValidateSet("deploy", "refresh", "download", "build", "start", "stop", "restart", "status", "logs", "doctor", "preflight", "init-db")]
    [string]$Action = "status",

    [Parameter(Position = 1)]
    [string]$TargetService = "",

    [string]$RootDir = "",
    [string]$EnvFile = "",
    [string]$Repo = "",
    [string]$Tag = "",
    [int]$HealthTimeoutSec = 90,
    [switch]$SkipDbBootstrap,
    [switch]$ForceKillPorts
)

$ErrorActionPreference = "Stop"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$ScriptDir = $PSScriptRoot
if (-not $RootDir) {
    if ($env:MAITHIL_HOME) {
        $RootDir = $env:MAITHIL_HOME
    } else {
        $parent = Split-Path -Parent $ScriptDir
        if ((Test-Path (Join-Path $parent "pom.xml")) -or (Test-Path (Join-Path $parent ".env")) -or (Test-Path (Join-Path $parent ".env.example")) -or (Test-Path (Join-Path $parent "init-db"))) {
            $RootDir = $parent
        } else {
            $RootDir = (Get-Location).Path
        }
    }
}
$RootDir = (Resolve-Path $RootDir).Path
$RuntimeDir = Join-Path $RootDir "runtime"
$JarDir = Join-Path $RuntimeDir "jars"
$LogDir = if ($env:MAITHIL_LOG_DIR) {
    if ([System.IO.Path]::IsPathRooted($env:MAITHIL_LOG_DIR)) { $env:MAITHIL_LOG_DIR } else { Join-Path $RootDir $env:MAITHIL_LOG_DIR }
} else {
    Join-Path $RootDir "logs"
}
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

$RequiredSchemas = @("auth","users","product","pagebuilder","communicator","cart","orders","payment","inventory","notification","batch","batch_schema")

$BootstrapSql = @"
CREATE SCHEMA IF NOT EXISTS auth;
CREATE SCHEMA IF NOT EXISTS users;
CREATE SCHEMA IF NOT EXISTS product;
CREATE SCHEMA IF NOT EXISTS pagebuilder;
CREATE SCHEMA IF NOT EXISTS communicator;
CREATE SCHEMA IF NOT EXISTS cart;
CREATE SCHEMA IF NOT EXISTS orders;
CREATE SCHEMA IF NOT EXISTS payment;
CREATE SCHEMA IF NOT EXISTS inventory;
CREATE SCHEMA IF NOT EXISTS notification;
CREATE SCHEMA IF NOT EXISTS batch;
CREATE SCHEMA IF NOT EXISTS batch_schema;

CREATE TABLE IF NOT EXISTS communicator.event (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(100) NOT NULL,
    entity_type VARCHAR(100),
    entity_id VARCHAR(100),
    payload JSONB NOT NULL,
    metadata JSONB,
    payload_version INTEGER NOT NULL DEFAULT 1,
    idempotency_key VARCHAR(150) UNIQUE,
    publisher VARCHAR(100) NOT NULL,
    correlation_id UUID,
    status VARCHAR(30) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS communicator.subscription (
    subscription_id UUID PRIMARY KEY,
    subscriber_name VARCHAR(100) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_communicator_subscription UNIQUE (subscriber_name, event_type)
);

CREATE TABLE IF NOT EXISTS communicator.delivery (
    delivery_id UUID PRIMARY KEY,
    event_id UUID NOT NULL REFERENCES communicator.event(event_id) ON DELETE CASCADE,
    subscription_id UUID NOT NULL REFERENCES communicator.subscription(subscription_id) ON DELETE CASCADE,
    status VARCHAR(30) NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    max_retry INTEGER NOT NULL DEFAULT 5,
    next_retry_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    last_attempted_at TIMESTAMP WITH TIME ZONE,
    processed_at TIMESTAMP WITH TIME ZONE,
    error_message TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_communicator_delivery UNIQUE (event_id, subscription_id)
);

CREATE INDEX IF NOT EXISTS idx_communicator_event_status_created ON communicator.event (status, created_at);
CREATE INDEX IF NOT EXISTS idx_communicator_delivery_poll ON communicator.delivery (status, next_retry_at, created_at);
"@

function Write-Ok([string]$Msg)   { Write-Host "[OK]   $Msg" -ForegroundColor Green }
function Write-Info([string]$Msg) { Write-Host "[INFO] $Msg" -ForegroundColor Cyan }
function Write-Warn([string]$Msg) { Write-Host "[WARN] $Msg" -ForegroundColor Yellow }

function Ensure-Directories {
    New-Item -ItemType Directory -Force -Path $RuntimeDir, $JarDir, $LogDir | Out-Null
    [Environment]::SetEnvironmentVariable("MAITHIL_LOG_DIR", $LogDir, "Process")
}

function Load-DotEnv {
    param([string]$Path, [switch]$RequireValid)

    if (-not (Test-Path $Path)) {
        $example = Join-Path $RootDir ".env.example"
        if (Test-Path $example) {
            Copy-Item -Force $example $Path
            throw "'.env' was missing, so a fresh template was created at $Path from .env.example. Fill DB/secrets/GITHUB_REPO in .env and re-run."
        }
        if ($RequireValid) {
            throw "Env file not found at $Path and no .env.example exists."
        }
        Write-Warn "Env file not found at $Path. Using defaults + current shell env."
        return
    }

    Write-Info "Loading environment from $Path"
    $hasProfileInEnv = $false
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
        if ($key -eq "SPRING_PROFILES_ACTIVE" -and $val) { $hasProfileInEnv = $true }
        [Environment]::SetEnvironmentVariable($key, $val, "Process")
    }
    if (-not $hasProfileInEnv) {
        $targetProfile = if ($env:APP_ENV) { $env:APP_ENV } else { "prod" }
        [Environment]::SetEnvironmentVariable("SPRING_PROFILES_ACTIVE", $targetProfile, "Process")
    }

    if ($env:MAITHIL_LOG_DIR) {
        $script:LogDir = if ([System.IO.Path]::IsPathRooted($env:MAITHIL_LOG_DIR)) { $env:MAITHIL_LOG_DIR } else { Join-Path $RootDir $env:MAITHIL_LOG_DIR }
        New-Item -ItemType Directory -Force -Path $script:LogDir | Out-Null
        [Environment]::SetEnvironmentVariable("MAITHIL_LOG_DIR", $script:LogDir, "Process")
    }

    Normalize-PostgresUrl

    if ($RequireValid) {
        Validate-EnvSecrets
    }
}

function Normalize-PostgresUrl {
    $raw = $env:SPRING_DATASOURCE_URL
    if (-not $raw) { return }
    if ($raw -match '^postgres(?:ql)?://') {
        $uri = [System.Uri]$raw
        if ($uri.UserInfo -and (-not $env:SPRING_DATASOURCE_USERNAME)) {
            $parts = $uri.UserInfo.Split(':', 2)
            [Environment]::SetEnvironmentVariable("SPRING_DATASOURCE_USERNAME", [System.Uri]::UnescapeDataString($parts[0]), "Process")
            if ($parts.Length -gt 1 -and (-not $env:SPRING_DATASOURCE_PASSWORD)) {
                [Environment]::SetEnvironmentVariable("SPRING_DATASOURCE_PASSWORD", [System.Uri]::UnescapeDataString($parts[1]), "Process")
            }
        }
        $portPart = if ($uri.Port -gt 0) { ":$($uri.Port)" } else { "" }
        $dbPath = $uri.AbsolutePath.TrimStart('/')
        $q = $uri.Query.TrimStart('?')
        if ($q) {
            $kept = ($q -split '&' | Where-Object { $_ -and ($_ -notmatch '^channel_binding=') }) -join '&'
            $q = if ($kept) { "?$kept" } else { "" }
        }
        $jdbc = "jdbc:postgresql://$($uri.Host)$portPart/$dbPath$q"
        [Environment]::SetEnvironmentVariable("SPRING_DATASOURCE_URL", $jdbc, "Process")
        Write-Warn "Auto-converted raw PostgreSQL URL to JDBC format for Spring Boot."
    }
}

function Validate-EnvSecrets {
    $requiredKeys = @("SPRING_DATASOURCE_URL", "SPRING_DATASOURCE_USERNAME", "SPRING_DATASOURCE_PASSWORD", "JWT_SECRET", "GATEWAY_SECRET", "INTERNAL_SECRET", "COMMUNICATOR_SECRET", "BATCH_ENCRYPTION_KEY")
    $bad = @()
    foreach ($k in $requiredKeys) {
        $v = [Environment]::GetEnvironmentVariable($k, "Process")
        if ([string]::IsNullOrWhiteSpace($v) -or $v -like "CHANGE_ME_*") {
            $bad += $k
        }
    }
    if ($bad.Count -gt 0) {
        throw "Invalid/placeholder .env values for: $($bad -join ', '). Update $EnvFile before starting."
    }
    if ($env:JWT_SECRET.Length -lt 32) {
        throw "JWT_SECRET must be at least 32 characters (currently $($env:JWT_SECRET.Length))."
    }
    if ($env:BATCH_ENCRYPTION_KEY.Length -ne 32 -and $env:BATCH_ENCRYPTION_KEY.Length -ne 16) {
        Write-Warn "BATCH_ENCRYPTION_KEY is $($env:BATCH_ENCRYPTION_KEY.Length) chars (32 chars recommended for AES-256)."
    }
    Write-Ok ".env configuration validated"
}

function Invoke-NativeCapture {
    param([scriptblock]$Command)
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $raw = & $Command 2>&1
        $code = $LASTEXITCODE
        $lines = @($raw | ForEach-Object { $_.ToString() })
        return @{
            ExitCode = $code
            Lines    = $lines
            Text     = ($lines -join "`n")
        }
    } finally {
        $ErrorActionPreference = $prevEap
    }
}

function Find-JavaExe {
    $cmd = Get-Command java -ErrorAction SilentlyContinue
    $candidates = @()
    if ($cmd) { $candidates += $cmd.Source }
    if ($env:JAVA_HOME) { $candidates += (Join-Path $env:JAVA_HOME "bin\java.exe") }
    $searchRoots = @("C:\Program Files\Java", "C:\Program Files\Eclipse Adoptium", "C:\Program Files\Microsoft", "C:\Program Files\Zulu")
    foreach ($sr in $searchRoots) {
        if (Test-Path $sr) {
            Get-ChildItem -Path $sr -Recurse -Filter "java.exe" -ErrorAction SilentlyContinue |
                Sort-Object FullName -Descending |
                ForEach-Object { $candidates += $_.FullName }
        }
    }
    foreach ($c in ($candidates | Select-Object -Unique)) {
        if (Test-Path $c) {
            $res = Invoke-NativeCapture { & $c -version }
            if ($res.Text -match 'version\s+"(\d+)') {
                $major = [int]$Matches[1]
                if ($major -ge 21) {
                    Write-Ok "Java $major detected ($c)"
                    return $c
                }
            }
        }
    }
    throw "Java 21+ not found. Install Eclipse Temurin / OpenJDK 21+ and add to PATH or JAVA_HOME."
}

function Find-PsqlExe {
    $cmd = Get-Command psql -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $searchRoots = @("C:\Program Files\PostgreSQL", "C:\Program Files (x86)\PostgreSQL")
    foreach ($sr in $searchRoots) {
        if (Test-Path $sr) {
            $found = Get-ChildItem -Path $sr -Recurse -Filter "psql.exe" -ErrorAction SilentlyContinue |
                Where-Object { $_.FullName -notmatch 'pgAdmin' } |
                Sort-Object FullName -Descending |
                Select-Object -ExpandProperty FullName -First 1
            if ($found) { return $found }
        }
    }
    return $null
}

function Test-TcpPort {
    param([string]$HostName, [int]$Port, [string]$Label, [int]$TimeoutMs = 3000)
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $async = $client.BeginConnect($HostName, $Port, $null, $null)
        $wait = $async.AsyncWaitHandle.WaitOne($TimeoutMs, $false)
        if (-not $wait -or -not $client.Connected) {
            throw "Timeout connecting to ${HostName}:${Port}"
        }
        $client.EndConnect($async)
        Write-Ok "$Label TCP reachable at ${HostName}:${Port}"
    } catch {
        return $false
    } finally {
        $client.Close()
    }
    return $true
}

function Ensure-RedisReady {
    $redisHost = if ($env:SPRING_REDIS_HOST) { $env:SPRING_REDIS_HOST } else { "localhost" }
    $redisPort = if ($env:SPRING_REDIS_PORT) { [int]$env:SPRING_REDIS_PORT } else { 6379 }

    $reachable = Test-TcpPort -HostName $redisHost -Port $redisPort -Label "Redis"
    if (-not $reachable -and ($redisHost -in @("localhost", "127.0.0.1", "::1"))) {
        foreach ($svcName in @("Redis", "Memurai")) {
            $svc = Get-Service -Name $svcName -ErrorAction SilentlyContinue
            if ($svc -and $svc.Status -ne "Running") {
                Write-Info "Attempting to start Windows service '$svcName'..."
                try {
                    Start-Service -Name $svcName
                    Start-Sleep -Seconds 2
                    $reachable = Test-TcpPort -HostName $redisHost -Port $redisPort -Label "Redis"
                    if ($reachable) { break }
                } catch {
                    Write-Warn "Could not auto-start $svcName (run elevated or start Redis manually)."
                }
            }
        }
        if (-not $reachable -and (Get-Command wsl.exe -ErrorAction SilentlyContinue)) {
            $wslRedis = Invoke-NativeCapture { & wsl.exe -e which redis-server }
            if ($wslRedis.ExitCode -eq 0 -and $wslRedis.Text.Trim()) {
                Write-Info "Starting Redis inside WSL with background keep-alive..."
                $wslPidFile = Join-Path $RuntimeDir "wsl-redis.pid"
                if (Test-Path $wslPidFile) {
                    $oldWslPid = Get-Content $wslPidFile -ErrorAction SilentlyContinue | Select-Object -First 1
                    if ($oldWslPid) { Stop-Process -Id ([int]$oldWslPid) -Force -ErrorAction SilentlyContinue }
                }
                $wslProc = Start-Process -FilePath "wsl.exe" `
                    -ArgumentList @("-u", "root", "--", "sh", "-c", "service redis-server start >/dev/null 2>&1 || redis-server --daemonize yes; exec sleep infinity") `
                    -WindowStyle Hidden `
                    -PassThru
                $wslProc.Id | Set-Content -Path $wslPidFile
                for ($i = 0; $i -lt 10; $i++) {
                    Start-Sleep -Seconds 1
                    $reachable = Test-TcpPort -HostName $redisHost -Port $redisPort -Label "Redis" -TimeoutMs 1500
                    if ($reachable) { break }
                }
            }
        }
    }
    if (-not $reachable) {
        throw "Redis is NOT reachable at ${redisHost}:${redisPort}. Start Redis (or Memurai/WSL Redis) first."
    }

    # Verify Redis RESP PING (+ optional AUTH)
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $client.ReceiveTimeout = 3000
        $client.SendTimeout = 3000
        $client.Connect($redisHost, $redisPort)
        $stream = $client.GetStream()
        $writer = New-Object System.IO.StreamWriter($stream, [System.Text.Encoding]::ASCII)
        $writer.AutoFlush = $true
        $reader = New-Object System.IO.StreamReader($stream, [System.Text.Encoding]::ASCII)

        if ($env:SPRING_REDIS_PASSWORD) {
            $passLen = [System.Text.Encoding]::UTF8.GetByteCount($env:SPRING_REDIS_PASSWORD)
            $writer.Write("*2`r`n`$4`r`nAUTH`r`n`$$passLen`r`n$($env:SPRING_REDIS_PASSWORD)`r`n")
            $authResp = $reader.ReadLine()
            if ($authResp -notlike "+OK*") {
                throw "Redis AUTH failed: $authResp"
            }
        }

        $writer.Write("*1`r`n`$4`r`nPING`r`n")
        $pingResp = $reader.ReadLine()
        if ($pingResp -eq "+PONG") {
            Write-Ok "Redis PING -> +PONG verified"
        } elseif ($pingResp -like "-NOAUTH*") {
            throw "Redis requires authentication. Set SPRING_REDIS_PASSWORD in $EnvFile."
        } else {
            throw "Unexpected Redis PING response: $pingResp"
        }
    } finally {
        $client.Close()
    }
}

function Parse-JdbcPostgres {
    $url = if ($env:SPRING_DATASOURCE_URL) { $env:SPRING_DATASOURCE_URL } else { "jdbc:postgresql://localhost:5432/auth_db" }
    if ($url -notmatch '^jdbc:postgresql://([^:/?#]+)(?::(\d+))?/([^?#]+)(?:\?(.*))?$') {
        throw "Invalid SPRING_DATASOURCE_URL format: $url"
    }
    return @{
        Host = $Matches[1]
        Port = if ($Matches[2]) { [int]$Matches[2] } else { 5432 }
        Db   = $Matches[3]
        Query = $Matches[4]
    }
}

function Ensure-DatabaseReady {
    $pg = Parse-JdbcPostgres
    $reachable = $false
    for ($attempt = 1; $attempt -le 3; $attempt++) {
        $reachable = Test-TcpPort -HostName $pg.Host -Port $pg.Port -Label "PostgreSQL" -TimeoutMs 6000
        if ($reachable) { break }
        if ($attempt -eq 1 -and ($pg.Host -in @("localhost", "127.0.0.1", "::1"))) {
            $pgSvc = Get-Service -Name "postgresql*" -ErrorAction SilentlyContinue | Select-Object -First 1
            if ($pgSvc -and $pgSvc.Status -ne "Running") {
                Write-Info "Attempting to start Windows service '$($pgSvc.Name)'..."
                try { Start-Service -Name $pgSvc.Name } catch { Write-Warn "Could not auto-start $($pgSvc.Name)." }
            }
        }
        if ($attempt -lt 3) {
            Write-Info "Waiting for PostgreSQL ($($pg.Host):$($pg.Port)) retry $attempt/3..."
            Start-Sleep -Seconds 2
        }
    }
    if (-not $reachable) {
        throw "PostgreSQL is NOT reachable at $($pg.Host):$($pg.Port)."
    }

    if ($SkipDbBootstrap) {
        Write-Warn "Skipping PostgreSQL schema verification (-SkipDbBootstrap set)."
        return
    }

    $psql = Find-PsqlExe
    if (-not $psql) {
        Write-Warn "psql.exe not found locally; skipping automatic schema check/bootstrap."
        return
    }

    $dbUser = if ($env:SPRING_DATASOURCE_USERNAME) { $env:SPRING_DATASOURCE_USERNAME } else { "auth_user" }
    $dbPass = if ($env:SPRING_DATASOURCE_PASSWORD) { $env:SPRING_DATASOURCE_PASSWORD } else { "auth123" }
    $sslMode = "prefer"
    if ($pg.Query -match 'sslmode=([^&]+)') { $sslMode = $Matches[1] }

    $prevPgPass = $env:PGPASSWORD
    $prevSsl = $env:PGSSLMODE
    try {
        $env:PGPASSWORD = $dbPass
        $env:PGSSLMODE = $sslMode

        $checkSql = "SELECT (SELECT count(*) FROM information_schema.schemata WHERE schema_name IN ('auth','users','product','pagebuilder','communicator','cart','orders','payment','inventory','notification','batch','batch_schema')) || '|' || COALESCE(to_regclass('communicator.event')::text,'') || '|' || COALESCE(to_regclass('communicator.subscription')::text,'') || '|' || COALESCE(to_regclass('communicator.delivery')::text,'');"
        $qRes = Invoke-NativeCapture { & $psql -h $pg.Host -p $pg.Port -U $dbUser -d $pg.Db -t -A -c $checkSql }
        if ($qRes.ExitCode -ne 0) {
            throw "PostgreSQL auth/query failed on $($pg.Host):$($pg.Port)/$($pg.Db) as '$dbUser': $($qRes.Text)"
        }

        $line = ($qRes.Lines | Where-Object { $_ -match '^\d+\|' } | Select-Object -First 1)
        if (-not $line) {
            throw "Unexpected schema check response from PostgreSQL: $($qRes.Text)"
        }
        $parts = $line.Split('|')
        $schemaCount = [int]$parts[0]
        $hasEvent = -not [string]::IsNullOrWhiteSpace($parts[1])
        $hasSub   = -not [string]::IsNullOrWhiteSpace($parts[2])
        $hasDel   = -not [string]::IsNullOrWhiteSpace($parts[3])

        if ($schemaCount -lt 12 -or -not ($hasEvent -and $hasSub -and $hasDel)) {
            Write-Warn "Missing schemas ($schemaCount/12) or communicator tables. Bootstrapping automatically..."
            $tmpSql = Join-Path $RuntimeDir "auto-bootstrap.sql"
            $utf8NoBom = New-Object System.Text.UTF8Encoding $false
            [System.IO.File]::WriteAllText($tmpSql, $BootstrapSql, $utf8NoBom)
            $bootRes = Invoke-NativeCapture { & $psql -h $pg.Host -p $pg.Port -U $dbUser -d $pg.Db -v ON_ERROR_STOP=1 -f $tmpSql }
            if ($bootRes.ExitCode -ne 0) {
                throw "Auto schema bootstrap failed: $($bootRes.Text)"
            }
            Write-Ok "Auto-created all 12 schemas and communicator.* tables in $($pg.Db)"
        } else {
            Write-Ok "PostgreSQL ready: all 12 schemas + communicator.* tables verified in $($pg.Db)"
        }
    } finally {
        $env:PGPASSWORD = $prevPgPass
        $env:PGSSLMODE = $prevSsl
    }
}

function Verify-JarIntegrity {
    param([string]$TargetDir = $JarDir)
    foreach ($svc in $Services) {
        $jarPath = Join-Path $TargetDir "$($svc.Name).jar"
        if (-not (Test-Path $jarPath)) {
            throw "Missing JAR: $jarPath. Run '.\scripts\maithilart.cmd deploy' (or 'download'/'build') first."
        }
        $len = (Get-Item $jarPath).Length
        if ($len -lt 1MB) {
            throw "Corrupt/incomplete JAR ($len bytes): $jarPath"
        }
    }
    $sumFile = Join-Path $TargetDir "SHA256SUMS.txt"
    if (Test-Path $sumFile) {
        foreach ($line in Get-Content $sumFile) {
            if ($line -match '^([a-fA-F0-9]{64})\s+\*?(.+)$') {
                $expected = $Matches[1].ToLowerInvariant()
                $file = Join-Path $TargetDir $Matches[2].Trim()
                if (Test-Path $file) {
                    $actual = (Get-FileHash -Algorithm SHA256 -Path $file).Hash.ToLowerInvariant()
                    if ($actual -ne $expected) {
                        throw "Checksum mismatch for $($Matches[2]): expected $expected, got $actual. Re-run 'download'."
                    }
                }
            }
        }
        Write-Ok "All 11 JARs passed SHA256 verification"
    } else {
        Write-Ok "All 11 JARs present (size verified)"
    }
}

function Test-PortConflicts {
    if (-not (Get-Command Get-NetTCPConnection -ErrorAction SilentlyContinue)) { return }
    $conflicts = @()
    foreach ($svc in $Services) {
        $conns = Get-NetTCPConnection -LocalPort $svc.Port -State Listen -ErrorAction SilentlyContinue
        foreach ($c in $conns) {
            $proc = Get-Process -Id $c.OwningProcess -ErrorAction SilentlyContinue
            $pname = if ($proc) { $proc.ProcessName } else { "unknown" }
            if ($ForceKillPorts -and ($pname -match '^java')) {
                Write-Warn "Stopping stale Java listener on :$($svc.Port) ($($svc.Name), PID $($c.OwningProcess))"
                Stop-Process -Id $c.OwningProcess -Force -ErrorAction SilentlyContinue
            } else {
                $conflicts += "$($svc.Name) (:$($svc.Port) used by $pname PID $($c.OwningProcess))"
            }
        }
    }
    if ($conflicts.Count -gt 0) {
        throw "Port conflict detected: $($conflicts -join '; '). Run 'stop' or pass '-ForceKillPorts'."
    }
    Write-Ok "All 11 service ports (8082-8091, 9000) are free"
}

function Invoke-Preflight {
    param([switch]$SkipJars, [switch]$CheckPorts)
    Ensure-Directories
    Write-Info "=== Running MaithilArt Preflight Checks ($RootDir) ==="
    Load-DotEnv -Path $EnvFile -RequireValid
    $script:JavaExe = Find-JavaExe
    $driveName = (Split-Path -Qualifier $RootDir).TrimEnd(':')
    $drive = Get-PSDrive -Name $driveName -ErrorAction SilentlyContinue
    if ($drive -and $drive.Free -lt 500MB) {
        Write-Warn "Low free disk space on ${driveName}: ($([math]::Round($drive.Free / 1MB, 0)) MB free)"
    }
    Ensure-RedisReady
    Ensure-DatabaseReady
    if (-not $SkipJars) {
        Verify-JarIntegrity
    }
    if ($CheckPorts) {
        Test-PortConflicts
    }
    Write-Ok "Preflight checks completed"
}

function Promote-StagedJars {
    $StagingDir = Join-Path $RuntimeDir "jars-staging"
    if (-not (Test-Path $StagingDir)) { return }
    Get-ChildItem -Path $JarDir -Filter "*.tmp" -ErrorAction SilentlyContinue | Remove-Item -Force -ErrorAction SilentlyContinue
    foreach ($item in (Get-ChildItem -Path $StagingDir -File)) {
        $dest = Join-Path $JarDir $item.Name
        if (Test-Path $dest) {
            Remove-Item -Force $dest
        }
        Move-Item -Force $item.FullName $dest
    }
    Remove-Item -Recurse -Force $StagingDir -ErrorAction SilentlyContinue
    Write-Ok "Activated newly staged JARs in $JarDir"
}

function Download-JarsFromGitHub {
    param([switch]$StageOnly)
    Ensure-Directories
    Load-DotEnv -Path $EnvFile

    $effectiveRepo = if ($Repo) { $Repo } elseif ($env:GITHUB_REPO) { $env:GITHUB_REPO } else { "" }
    $effectiveTag = if ($Tag) { $Tag } elseif ($env:GITHUB_RELEASE_TAG) { $env:GITHUB_RELEASE_TAG } else { "latest" }
    if (-not $effectiveRepo) {
        throw "GITHUB_REPO is not set. Pass -Repo 'owner/repo' or set GITHUB_REPO in $EnvFile"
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
    $directBaseUrl = if ($effectiveTag -eq "latest") {
        "https://github.com/$effectiveRepo/releases/latest/download"
    } else {
        "https://github.com/$effectiveRepo/releases/download/$effectiveTag"
    }

    $release = $null
    $useDirectDownload = $false
    if ($env:GITHUB_TOKEN) {
        for ($try = 1; $try -le 4; $try++) {
            Write-Info "Fetching release metadata from $apiUrl..."
            $release = Invoke-RestMethod -Uri $apiUrl -Headers $headers -Method Get
            $missing = @()
            foreach ($svc in $Services) {
                $assetName = "$($svc.Name).jar"
                if (-not ($release.assets | Where-Object { $_.name -eq $assetName } | Select-Object -First 1)) {
                    $missing += $assetName
                }
            }
            if ($missing.Count -eq 0) { break }
            if ($try -lt 4) {
                Write-Warn "Release '$($release.tag_name)' is missing $($missing.Count) asset(s) (GitHub Actions may still be uploading). Retrying in 10s ($try/4)..."
                Start-Sleep -Seconds 10
            } else {
                throw "Missing release asset(s) in release '$($release.tag_name)': $($missing -join ', ')"
            }
        }
    } else {
        $useDirectDownload = $true
        Write-Info "Downloading public release assets directly from $directBaseUrl (no API rate limit)..."
    }

    $StagingDir = Join-Path $RuntimeDir "jars-staging"
    if (Test-Path $StagingDir) { Remove-Item -Recurse -Force $StagingDir }
    New-Item -ItemType Directory -Force -Path $StagingDir | Out-Null

    $curlBin = Get-Command curl.exe -ErrorAction SilentlyContinue
    $prevProgress = $ProgressPreference
    $ProgressPreference = 'SilentlyContinue'
    try {
        foreach ($svc in $Services) {
            $assetName = "$($svc.Name).jar"
            $stageDest = Join-Path $StagingDir $assetName
            if ($useDirectDownload) {
                $dlUrl = "$directBaseUrl/$assetName"
                Write-Info "Downloading $assetName..."
                if ($curlBin) {
                    & $curlBin.Source -fSL --retry 3 -sS -A "MaithilArt-Deployer" -o $stageDest $dlUrl
                    if ($LASTEXITCODE -ne 0) { throw "Failed to download $dlUrl (curl exit $LASTEXITCODE)" }
                } else {
                    Invoke-WebRequest -Uri $dlUrl -Headers @{ "User-Agent" = "MaithilArt-Deployer" } -OutFile $stageDest
                }
            } else {
                $asset = $release.assets | Where-Object { $_.name -eq $assetName } | Select-Object -First 1
                Write-Info "Downloading $assetName ($([math]::Round($asset.size / 1MB, 1)) MB)..."
                $dlHeaders = @{ "User-Agent" = "MaithilArt-Deployer"; "Accept" = "application/octet-stream"; "Authorization" = "Bearer $($env:GITHUB_TOKEN)" }
                Invoke-WebRequest -Uri $asset.url -Headers $dlHeaders -OutFile $stageDest
            }
        }

        $sumFile = Join-Path $StagingDir "SHA256SUMS.txt"
        if ($useDirectDownload) {
            try {
                if ($curlBin) {
                    & $curlBin.Source -fSL --retry 2 -sS -A "MaithilArt-Deployer" -o $sumFile "$directBaseUrl/SHA256SUMS.txt"
                    if ($LASTEXITCODE -ne 0) { throw "curl exit $LASTEXITCODE" }
                } else {
                    Invoke-WebRequest -Uri "$directBaseUrl/SHA256SUMS.txt" -Headers @{ "User-Agent" = "MaithilArt-Deployer" } -OutFile $sumFile
                }
            } catch {
                Write-Warn "SHA256SUMS.txt not found on direct release URL ($($_.Exception.Message)); continuing with size check."
            }
        } else {
            $sumAsset = $release.assets | Where-Object { $_.name -eq "SHA256SUMS.txt" } | Select-Object -First 1
            if ($sumAsset) {
                $dlHeaders = @{ "User-Agent" = "MaithilArt-Deployer"; "Accept" = "application/octet-stream"; "Authorization" = "Bearer $($env:GITHUB_TOKEN)" }
                Invoke-WebRequest -Uri $sumAsset.url -Headers $dlHeaders -OutFile $sumFile
            }
        }
    } finally {
        $ProgressPreference = $prevProgress
    }
    Verify-JarIntegrity -TargetDir $StagingDir

    if (-not $StageOnly) {
        Promote-StagedJars
    }
}

function Build-LocalJars {
    Ensure-Directories
    if (-not (Test-Path (Join-Path $RootDir "pom.xml"))) {
        throw "No pom.xml in $RootDir. Use 'download' or 'deploy' for runtime-only folders."
    }
    Write-Info "Building all modules from source with Maven..."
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
        Write-Ok "Built and staged all 11 JARs in $JarDir"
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
                    Write-Info "Stopping $($row.service) (PID $($row.pid))..."
                    Stop-Process -Id ([int]$row.pid) -Force -ErrorAction SilentlyContinue
                }
            }
        }
        Remove-Item -Force $PidFile -ErrorAction SilentlyContinue
    }

    if (Get-Command Get-NetTCPConnection -ErrorAction SilentlyContinue) {
        foreach ($svc in $Services) {
            $conns = Get-NetTCPConnection -LocalPort $svc.Port -State Listen -ErrorAction SilentlyContinue
            foreach ($c in $conns) {
                $proc = Get-Process -Id $c.OwningProcess -ErrorAction SilentlyContinue
                if ($proc -and $proc.ProcessName -match '^java') {
                    Write-Info "Freeing port $($svc.Port) ($($svc.Name), PID $($c.OwningProcess))..."
                    Stop-Process -Id $c.OwningProcess -Force -ErrorAction SilentlyContinue
                }
            }
        }
    }
    Start-Sleep -Seconds 1
    Write-Ok "All MaithilArt services stopped"
}

function Wait-ForHealth {
    param([array]$Launched)
    $deadline = (Get-Date).AddSeconds($HealthTimeoutSec)
    foreach ($item in $Launched) {
        $svc = $item.Service
        $proc = $item.Process
        $url = "http://127.0.0.1:$($svc.Port)/actuator/health"
        $healthy = $false
        $lastBody = ""

        while ((Get-Date) -lt $deadline) {
            if ($proc.HasExited) {
                Write-Host ""
                Write-Host "[FAIL] $($svc.Name) exited prematurely (exit code $($proc.ExitCode)). Last log lines:" -ForegroundColor Red
                foreach ($lf in @((Join-Path $LogDir "$($svc.Name)-console.err.log"), (Join-Path $LogDir "$($svc.Name).log"), (Join-Path $LogDir "$($svc.Name)-console.out.log"))) {
                    if (Test-Path $lf) {
                        $tail = Get-Content $lf -Tail 20 -ErrorAction SilentlyContinue
                        if ($tail) {
                            Write-Host "--- $lf ---" -ForegroundColor Yellow
                            $tail | ForEach-Object { Write-Host $_ }
                        }
                    }
                }
                throw "$($svc.Name) crashed during startup. Fix the error above and retry."
            }
            try {
                $res = Invoke-RestMethod -Uri $url -TimeoutSec 3 -Method Get
                if ($res.status -eq "UP") {
                    $healthy = $true
                    break
                }
            } catch {
                if ($_.Exception.Response) {
                    try {
                        $sr = New-Object System.IO.StreamReader($_.Exception.Response.GetResponseStream())
                        $lastBody = $sr.ReadToEnd()
                        $sr.Close()
                    } catch { }
                }
                Start-Sleep -Seconds 2
            }
        }

        if ($healthy) {
            Write-Ok "$($svc.Name) UP on :$($svc.Port)"
        } else {
            Write-Warn "$($svc.Name) did not report UP within ${HealthTimeoutSec}s. Check $LogDir\$($svc.Name).log"
            if ($lastBody) { Write-Warn "$($svc.Name) health detail: $lastBody" }
        }
    }
}

function Start-AllServices {
    Invoke-Preflight -CheckPorts
    "service,port,pid,startedAt" | Set-Content -Path $PidFile

    $phases = $Services | Group-Object { $_.Phase } | Sort-Object Name
    foreach ($phaseGroup in $phases) {
        Write-Host ""
        Write-Host "=== Starting Phase $($phaseGroup.Name) ===" -ForegroundColor Cyan
        $launched = @()
        foreach ($svc in $phaseGroup.Group) {
            $jarPath = Join-Path $JarDir "$($svc.Name).jar"
            $outLog = Join-Path $LogDir "$($svc.Name)-console.out.log"
            $errLog = Join-Path $LogDir "$($svc.Name)-console.err.log"

            $heapStr = if ($svc.Name -eq "api-gateway" -and $env:MAITHIL_HEAP_GATEWAY) {
                $env:MAITHIL_HEAP_GATEWAY
            } elseif ($env:MAITHIL_HEAP_DEFAULT) {
                $env:MAITHIL_HEAP_DEFAULT
            } else {
                $svc.Heap
            }
            $heapParts = $heapStr -split "\s+"
            $activeProfile = if ($env:SPRING_PROFILES_ACTIVE) { $env:SPRING_PROFILES_ACTIVE } elseif ($env:APP_ENV) { $env:APP_ENV } else { "prod" }
            $javaArgs = @() + $heapParts + @(
                "-Dfile.encoding=UTF-8",
                "-Dspring.profiles.active=$activeProfile",
                "-Dmaithil.logging.file-path=$LogDir",
                "-jar", $jarPath
            )

            Write-Info "Launching $($svc.Name) on :$($svc.Port)..."
            $proc = Start-Process -FilePath $script:JavaExe `
                -ArgumentList $javaArgs `
                -WorkingDirectory $RootDir `
                -RedirectStandardOutput $outLog `
                -RedirectStandardError $errLog `
                -WindowStyle Hidden `
                -PassThru

            "$($svc.Name),$($svc.Port),$($proc.Id),$((Get-Date).ToString('o'))" | Add-Content -Path $PidFile
            $launched += @{ Service = $svc; Process = $proc }
        }
        Wait-ForHealth -Launched $launched
    }

    Write-Host ""
    Write-Ok "All MaithilArt backend services started!"
    Write-Host "API Gateway  : http://localhost:8083"
    Write-Host "Batch Engine : http://localhost:9000"
    Write-Host "Logs Folder  : $LogDir"
}

function Show-Status {
    $pidMap = @{}
    if (Test-Path $PidFile) {
        foreach ($r in Import-Csv $PidFile) { $pidMap[$r.service] = $r.pid }
    }
    foreach ($svc in $Services) {
        $svcPid = if ($pidMap.ContainsKey($svc.Name)) { $pidMap[$svc.Name] } else { "-" }
        $health = "DOWN"
        try {
            $res = Invoke-RestMethod -Uri "http://127.0.0.1:$($svc.Port)/actuator/health" -TimeoutSec 2 -Method Get
            if ($res.status) { $health = $res.status }
        } catch { }
        $color = if ($health -eq "UP") { "Green" } else { "Red" }
        Write-Host ("{0,-22} port={1,-5} pid={2,-7} health={3}" -f $svc.Name, $svc.Port, $svcPid, $health) -ForegroundColor $color
    }
}

function Show-Logs {
    Load-DotEnv -Path $EnvFile
    if ($TargetService) {
        $file = Join-Path $LogDir "$TargetService.log"
        if (-not (Test-Path $file)) { $file = Join-Path $LogDir "$TargetService-console.out.log" }
        if (-not (Test-Path $file)) { throw "Log file not found for $TargetService in $LogDir" }
        Get-Content -Path $file -Tail 120 -Wait
    } else {
        $errFiles = Get-ChildItem -Path $LogDir -Filter "*-error.log" -ErrorAction SilentlyContinue
        $found = $false
        foreach ($ef in $errFiles) {
            if ($ef.Length -gt 0) {
                $found = $true
                Write-Host "=== $($ef.Name) ===" -ForegroundColor Yellow
                Get-Content $ef.FullName -Tail 20
            }
        }
        if (-not $found) { Write-Ok "No errors recorded in $LogDir" }
    }
}

switch ($Action) {
    "doctor"    { $hasJars = @(Get-ChildItem -Path $JarDir -Filter "*.jar" -ErrorAction SilentlyContinue).Count -gt 0; Invoke-Preflight -SkipJars:(-not $hasJars); if (-not $hasJars) { Write-Info "JARs not downloaded yet - run 'maithilart.cmd deploy' to download and start." } }
    "preflight" { $hasJars = @(Get-ChildItem -Path $JarDir -Filter "*.jar" -ErrorAction SilentlyContinue).Count -gt 0; Invoke-Preflight -SkipJars:(-not $hasJars); if (-not $hasJars) { Write-Info "JARs not downloaded yet - run 'maithilart.cmd deploy' to download and start." } }
    "init-db"   { Ensure-Directories; Load-DotEnv -Path $EnvFile -RequireValid; Ensure-DatabaseReady }
    "download"  { Download-JarsFromGitHub }
    "build"     { Build-LocalJars }
    "start"     { Start-AllServices }
    "stop"      { Stop-AllServices }
    "restart"   { $ForceKillPorts = $true; Stop-AllServices; Start-AllServices }
    "refresh"   { $ForceKillPorts = $true; Download-JarsFromGitHub -StageOnly; Stop-AllServices; Promote-StagedJars; Start-AllServices }
    "deploy"    { $ForceKillPorts = $true; Download-JarsFromGitHub -StageOnly; Stop-AllServices; Promote-StagedJars; Start-AllServices }
    "status"    { Show-Status }
    "logs"      { Show-Logs }
}
