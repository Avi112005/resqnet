# Starts the three parts of ResQNet, each in its own window:
#   AI service (Flask, :5000)  ->  backend (Spring Boot, :8080)  ->  frontend (React, :5173)
# Usage:  .\start-all.ps1            (backend uses PostgreSQL, see backend\db\setup.sql)
#         .\start-all.ps1 -H2        (backend uses the in-memory H2 database, no PostgreSQL needed)
param([switch]$H2)

$root = $PSScriptRoot
$java = @('C:\Program Files\Java\jdk-17', $env:JAVA_HOME) | Where-Object { $_ -and (Test-Path "$_\bin\java.exe") } | Select-Object -First 1
if (-not $java) { Write-Error 'JDK 17 not found. Install it or set JAVA_HOME.'; exit 1 }

if (-not (Test-Path "$root\ai-service\model\priority_model.pkl")) {
  Write-Host 'Training the priority model (first run only)...'
  python "$root\ai-service\model\train_priority_model.py" | Out-Null
}
Start-Process powershell -ArgumentList '-NoExit', '-Command', "Set-Location '$root\ai-service'; python app.py"

$profileArg = if ($H2) { '"-Dspring-boot.run.profiles=h2"' } else { '' }
Start-Process powershell -ArgumentList '-NoExit', '-Command',
  "`$env:JAVA_HOME='$java'; Set-Location '$root\backend'; .\mvnw.cmd spring-boot:run $profileArg"

if (-not (Test-Path "$root\frontend\node_modules")) { npm --prefix "$root\frontend" install }
Start-Process powershell -ArgumentList '-NoExit', '-Command',
  "`$env:VITE_API_URL='http://localhost:8080'; Set-Location '$root\frontend'; npm run dev"

Write-Host 'Starting... open http://localhost:5173 once the backend window shows "Started ResqnetApplication".'
