param(
    [Parameter(Position = 0)]
    [ValidateSet("start", "stop", "restart", "status", "logs", "test")]
    [string]$Action = "status",

    [switch]$Docker
)

$ErrorActionPreference = "Stop"

$RootDir = $PSScriptRoot
$StateDir = Join-Path $RootDir ".fincore"
$LogDir = Join-Path $StateDir "logs"
$PidFile = Join-Path $StateDir "pids.json"

$JavaServices = @(
    @{ Name = "core-ledger-service";  Port = 8080; Jar = "core-ledger-service\target\core-ledger-service-1.0.0-SNAPSHOT.jar"; Swagger = "swagger-ui.html" },
    @{ Name = "payment-orchestrator"; Port = 8081; Jar = "payment-orchestrator\target\payment-orchestrator-1.0.0-SNAPSHOT.jar"; Swagger = "swagger-ui.html" },
    @{ Name = "api-gateway";          Port = 8082; Jar = "api-gateway\target\api-gateway-1.0.0-SNAPSHOT.jar"; Swagger = "swagger-ui.html" }
)

$AllServicePorts = @(
    @{ Name = "core-ledger-service";  Port = 8080; Swagger = "swagger-ui.html" },
    @{ Name = "payment-orchestrator"; Port = 8081; Swagger = "swagger-ui.html" },
    @{ Name = "api-gateway";          Port = 8082; Swagger = "swagger-ui.html" },
    @{ Name = "risk-recon-service";   Port = 8083; Swagger = "docs" }
)

function Use-Java17 {
    $jdk17 = "C:\Program Files\Java\jdk-17"
    if (Test-Path $jdk17) {
        $env:JAVA_HOME = $jdk17
        $env:Path = "$jdk17\bin;$env:Path"
    }
}

function Get-PythonExe {
    $venvPy = Join-Path $RootDir "risk-recon-service\.venv\Scripts\python.exe"
    if (Test-Path $venvPy) { return $venvPy }
    return "python"
}

function Get-ListeningPid([int]$Port) {
    $conn = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($conn) { return [int]$conn.OwningProcess }
    return $null
}

function Stop-AllServices {
    Write-Host "Stopping FinCore platform..." -ForegroundColor Yellow

    if (Test-Path $PidFile) {
        $saved = Get-Content $PidFile -Raw | ConvertFrom-Json
        foreach ($prop in $saved.PSObject.Properties) {
            $procId = [int]$prop.Value
            $proc = Get-Process -Id $procId -ErrorAction SilentlyContinue
            if ($proc) {
                Stop-Process -Id $procId -Force -ErrorAction SilentlyContinue
                Write-Host "  Stopped $($prop.Name) (PID $procId)" -ForegroundColor Gray
            }
        }
        Remove-Item $PidFile -Force -ErrorAction SilentlyContinue
    }

    foreach ($svc in $AllServicePorts) {
        $pidOnPort = Get-ListeningPid $svc.Port
        if ($pidOnPort) {
            $proc = Get-Process -Id $pidOnPort -ErrorAction SilentlyContinue
            if ($proc -and ($proc.ProcessName -eq "java" -or $proc.ProcessName -eq "python")) {
                Stop-Process -Id $pidOnPort -Force -ErrorAction SilentlyContinue
                Write-Host "  Cleaned up $($proc.ProcessName) process on port $($svc.Port) (PID $pidOnPort)" -ForegroundColor Gray
            }
        }
    }

    if ($Docker) {
        Write-Host "Stopping Docker Compose containers..." -ForegroundColor Yellow
        docker compose -f (Join-Path $RootDir "docker-compose.yml") stop | Out-Null
    }

    Write-Host "FinCore stopped." -ForegroundColor Green
}

function Start-AllServices {
    Use-Java17
    New-Item -ItemType Directory -Path $LogDir -Force | Out-Null

    foreach ($svc in $AllServicePorts) {
        $existingPid = Get-ListeningPid $svc.Port
        if ($existingPid) {
            $proc = Get-Process -Id $existingPid -ErrorAction SilentlyContinue
            if ($proc -and ($proc.ProcessName -eq "java" -or $proc.ProcessName -eq "python")) {
                Write-Host "Port $($svc.Port) held by previous $($proc.ProcessName) process (PID $existingPid); restarting cleanly..." -ForegroundColor Yellow
                Stop-Process -Id $existingPid -Force -ErrorAction SilentlyContinue
                Start-Sleep -Milliseconds 500
            } else {
                throw "Port $($svc.Port) is already in use by '$($proc.ProcessName)' (PID $existingPid)."
            }
        }
    }

    if ($Docker) {
        Write-Host "Starting Docker infrastructure (Oracle Free, Redis, Kafka, Prometheus, Grafana)..." -ForegroundColor Cyan
        docker compose -f (Join-Path $RootDir "docker-compose.yml") up -d
    }

    Write-Host "Packaging FinCore Java services (Java 17)..." -ForegroundColor Cyan
    Push-Location $RootDir
    try {
        & mvn -q -DskipTests package
        if ($LASTEXITCODE -ne 0) { throw "Maven package failed." }
    } finally {
        Pop-Location
    }

    $pids = @{}
    $javaExe = Join-Path $env:JAVA_HOME "bin\java.exe"
    if (-not (Test-Path $javaExe)) { $javaExe = "java" }

    foreach ($svc in $JavaServices) {
        $outLog = Join-Path $LogDir "$($svc.Name).out.log"
        $errLog = Join-Path $LogDir "$($svc.Name).err.log"
        $args = @("-jar", "`"$($svc.Jar)`"")
        if ($Docker) { $args += "--spring.profiles.active=docker" }

        $proc = Start-Process -FilePath $javaExe -ArgumentList $args `
            -WorkingDirectory $RootDir `
            -RedirectStandardOutput $outLog `
            -RedirectStandardError $errLog `
            -WindowStyle Hidden -PassThru

        $pids[$svc.Name] = $proc.Id
        Write-Host "  Started $($svc.Name) (PID $($proc.Id)) on port $($svc.Port)" -ForegroundColor Gray
    }

    # Start Python FastAPI risk-recon-service (:8083)
    $pyExe = Get-PythonExe
    $riskDir = Join-Path $RootDir "risk-recon-service"
    $riskOut = Join-Path $LogDir "risk-recon-service.out.log"
    $riskErr = Join-Path $LogDir "risk-recon-service.err.log"
    $riskProc = Start-Process -FilePath $pyExe `
        -ArgumentList @("-m", "uvicorn", "risk_recon.main:app", "--host", "0.0.0.0", "--port", "8083") `
        -WorkingDirectory $riskDir `
        -RedirectStandardOutput $riskOut `
        -RedirectStandardError $riskErr `
        -WindowStyle Hidden -PassThru
    $pids["risk-recon-service"] = $riskProc.Id
    Write-Host "  Started risk-recon-service (PID $($riskProc.Id)) on port 8083" -ForegroundColor Gray

    $pids | ConvertTo-Json | Set-Content -Path $PidFile -Encoding UTF8

    Write-Host "Waiting for all 4 services to listen..." -ForegroundColor Cyan
    $deadline = (Get-Date).AddSeconds(180)
    foreach ($svc in $AllServicePorts) {
        while (-not (Get-ListeningPid $svc.Port)) {
            if ((Get-Date) -gt $deadline) {
                Write-Host "Timed out waiting for $($svc.Name) on port $($svc.Port). Check $LogDir\$($svc.Name).out.log" -ForegroundColor Red
                exit 1
            }
            $procAlive = Get-Process -Id $pids[$svc.Name] -ErrorAction SilentlyContinue
            if (-not $procAlive) {
                Write-Host "$($svc.Name) exited unexpectedly. Last log lines:" -ForegroundColor Red
                Get-Content (Join-Path $LogDir "$($svc.Name).out.log") -Tail 25 -ErrorAction SilentlyContinue
                Get-Content (Join-Path $LogDir "$($svc.Name).err.log") -Tail 25 -ErrorAction SilentlyContinue
                exit 1
            }
            Start-Sleep -Milliseconds 500
        }
    }

    Write-Host ""
    Write-Host "FinCore is LIVE (All 4 Microservices)!" -ForegroundColor Green
    Show-Status
}

function Show-Status {
    Write-Host ""
    foreach ($svc in $AllServicePorts) {
        $listeningPid = Get-ListeningPid $svc.Port
        if ($listeningPid) {
            Write-Host ("  [RUNNING] {0,-22} PID={1,-7} http://localhost:{2}/{3}" -f $svc.Name, $listeningPid, $svc.Port, $svc.Swagger) -ForegroundColor Green
        } else {
            Write-Host ("  [STOPPED] {0,-22} port={1}" -f $svc.Name, $svc.Port) -ForegroundColor DarkGray
        }
    }
    Write-Host ""
}

switch ($Action) {
    "start"   { Start-AllServices }
    "stop"    { Stop-AllServices }
    "restart" { Stop-AllServices; Start-AllServices }
    "status"  { Show-Status }
    "logs"    {
        foreach ($svc in $AllServicePorts) {
            $logPath = Join-Path $LogDir "$($svc.Name).out.log"
            if (Test-Path $logPath) {
                Write-Host "=== $($svc.Name) (last 15 lines) ===" -ForegroundColor Cyan
                Get-Content $logPath -Tail 15
            }
        }
    }
    "test"    {
        Use-Java17
        $pyExe = Get-PythonExe
        Push-Location $RootDir
        try {
            Write-Host "Running Java Spring Boot tests (mvn test)..." -ForegroundColor Cyan
            mvn test
            if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

            Write-Host "Running Python Risk & Reconciliation tests (pytest)..." -ForegroundColor Cyan
            Push-Location (Join-Path $RootDir "risk-recon-service")
            try {
                & $pyExe -m pytest
                exit $LASTEXITCODE
            } finally {
                Pop-Location
            }
        } finally {
            Pop-Location
        }
    }
}
