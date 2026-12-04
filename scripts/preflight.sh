#!/usr/bin/env bash
set -Eeuo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
mkdir -p artifacts/preflight
STAMP="$(date +%Y%m%d-%H%M%S)"
LOG="artifacts/preflight/preflight-$STAMP.log"
REPORT="artifacts/preflight/report-$STAMP.txt"
exec > >(tee "$LOG") 2>&1
PASS=0; FAIL=0; SKIP=0
run_check() {
  local name="$1"; shift
  echo "\n>>> $name"
  if "$@"; then echo "PASS: $name" | tee -a "$REPORT"; PASS=$((PASS+1)); else echo "FAIL: $name" | tee -a "$REPORT"; FAIL=$((FAIL+1)); fi
}
skip_check() { echo "SKIP: $1" | tee -a "$REPORT"; SKIP=$((SKIP+1)); }

echo "=== Life Track preflight 0.32.11-dev ===" | tee "$REPORT"
run_check "Python syntax" python3 -m compileall -q backend/app backend/alembic backend/tests scripts/replay-gpx.py
if [[ -x backend/.venv/bin/python ]]; then
  run_check "Backend pytest" bash -lc 'cd backend && .venv/bin/python -m pytest -q --junitxml=../artifacts/preflight/backend-junit.xml'
else
  skip_check "Backend pytest: falta backend/.venv; ejecuta ./scripts/bootstrap.sh"
fi
if [[ -x ./gradlew ]]; then
  run_check "Gradle unit tests" ./gradlew :app:testDebugUnitTest --stacktrace
  run_check "Android debug APK" ./gradlew :app:assembleDebug --stacktrace
  run_check "Android instrumentation APK" ./gradlew :app:assembleDebugAndroidTest --stacktrace
else
  skip_check "Gradle wrapper no disponible"
fi
if command -v docker >/dev/null 2>&1; then
  run_check "Docker compose config" docker compose config -q
else
  skip_check "Docker no instalado"
fi
run_check "ZIP/project hygiene" bash -lc 'test -f README.md && test -f CHANGELOG.md && test -f .gitignore && ! grep -RInE "(AIza[0-9A-Za-z_-]{20,}|-----BEGIN (RSA|EC|OPENSSH|PRIVATE) KEY-----)" --exclude-dir=.git --exclude="*.md" . >/tmp/lifetrack-secret-scan.txt'

echo "\n=== RESULTADO ===" | tee -a "$REPORT"
echo "PASS=$PASS FAIL=$FAIL SKIP=$SKIP" | tee -a "$REPORT"
echo "Log: $LOG" | tee -a "$REPORT"
echo "Reporte: $REPORT" | tee -a "$REPORT"
if (( FAIL > 0 )); then exit 1; fi
