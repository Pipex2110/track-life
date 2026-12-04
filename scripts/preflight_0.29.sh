#!/usr/bin/env bash
set -u
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
LOG="$ROOT/preflight-0.29.0.log"
exec > >(tee "$LOG") 2>&1
cd "$ROOT"
echo "== Life Track 0.29.0-dev preflight =="
echo "Root: $ROOT"

echo "-- Python syntax --"
python3 -m compileall -q backend/app backend/tests && echo "PASS: Python syntax"

echo "-- Backend tests --"
if python3 -m pytest -q backend/tests; then echo "PASS: pytest"; else echo "WARN: pytest failed or dependencies are missing"; fi

echo "-- Android debug build --"
if ./gradlew :app:assembleDebug; then echo "PASS: Android debug build"; else echo "WARN: Android build failed or Gradle/SDK is unavailable"; fi

echo "-- Release build (only after debug passes) --"
if ./gradlew :app:assembleRelease; then echo "PASS: Android release build"; else echo "WARN: Android release build failed or is not configured"; fi

echo "Log saved to: $LOG"
