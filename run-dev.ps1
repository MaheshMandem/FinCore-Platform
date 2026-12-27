param(
    [ValidateSet("test", "run", "docker")]
    [string]$Mode = "run",
    [ValidateSet("core", "payment", "gateway", "all")]
    [string]$Service = "core"
)

$ErrorActionPreference = "Stop"

# Ensure Maven uses Java 17 even if global Windows JAVA_HOME points to Java 8
$jdk17 = "C:\Program Files\Java\jdk-17"
if (Test-Path $jdk17) {
    $env:JAVA_HOME = $jdk17
    $env:Path = "$jdk17\bin;$env:Path"
}

Write-Host "Using JAVA_HOME=$env:JAVA_HOME" -ForegroundColor Cyan

if ($Mode -eq "test") {
    mvn test
    exit $LASTEXITCODE
}

$profileArg = if ($Mode -eq "docker") { "-Dspring-boot.run.profiles=docker" } else { "" }

switch ($Service) {
    "core" {
        Write-Host "Starting core-ledger-service on :8080 -> http://localhost:8080/swagger-ui.html" -ForegroundColor Green
        mvn -pl core-ledger-service spring-boot:run $profileArg
    }
    "payment" {
        Write-Host "Starting payment-orchestrator on :8081 -> http://localhost:8081/swagger-ui.html" -ForegroundColor Green
        mvn -pl payment-orchestrator spring-boot:run $profileArg
    }
    "gateway" {
        Write-Host "Starting api-gateway on :8082 -> http://localhost:8082/swagger-ui.html" -ForegroundColor Green
        mvn -pl api-gateway spring-boot:run $profileArg
    }
    "all" {
        Write-Host "Launching core-ledger-service (:8080), payment-orchestrator (:8081), and api-gateway (:8082)..." -ForegroundColor Green
        Start-Process powershell -ArgumentList "-NoExit", "-Command", "cd '$PWD'; .\run-dev.ps1 -Mode $Mode -Service core"
        Start-Process powershell -ArgumentList "-NoExit", "-Command", "cd '$PWD'; .\run-dev.ps1 -Mode $Mode -Service payment"
        Start-Process powershell -ArgumentList "-NoExit", "-Command", "cd '$PWD'; .\run-dev.ps1 -Mode $Mode -Service gateway"
    }
}
