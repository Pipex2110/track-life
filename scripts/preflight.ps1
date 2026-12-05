$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
Set-Location $Root
$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
New-Item -ItemType Directory -Force -Path "artifacts/preflight" | Out-Null
$log = "artifacts/preflight/preflight-$stamp.log"
$report = "artifacts/preflight/report-$stamp.txt"
Start-Transcript -Path $log
try {
  "=== Life Track preflight 0.32.1-dev ===" | Tee-Object -FilePath $report
  python -m compileall -q backend/app backend/tests
  if (Test-Path "backend/.venv/Scripts/python.exe") { Push-Location backend; & .venv/Scripts/python.exe -m pytest -q --junitxml=../artifacts/preflight/backend-junit.xml; Pop-Location } else { "SKIP: backend/.venv no existe; ejecuta scripts/bootstrap.sh en Git Bash/WSL" | Tee-Object -FilePath $report -Append }
  & .\gradlew.bat :app:testDebugUnitTest --stacktrace
  & .\gradlew.bat :app:assembleDebug --stacktrace
  if (Get-Command docker -ErrorAction SilentlyContinue) { docker compose config -q } else { "SKIP: Docker no instalado" | Tee-Object -FilePath $report -Append }
  "PREFLIGHT COMPLETADO" | Tee-Object -FilePath $report -Append
} finally { Stop-Transcript }
