#!/usr/bin/env bash
set -Eeuo pipefail
SERIAL="${1:-emulator-5554}"
DURATION="${2:-3600}"
PACKAGE="${3:-com.lifetrack.app}"
OUT="${4:-artifacts/performance/$(date +%Y%m%d-%H%M%S)}"
mkdir -p "$OUT"
ADB=(adb -s "$SERIAL")
"${ADB[@]}" get-state >/dev/null
if ! [[ "$DURATION" =~ ^[0-9]+$ ]] || (( DURATION < 1 )); then echo "Duration must be positive seconds" >&2; exit 2; fi
capture() {
  local phase="$1"
  "${ADB[@]}" shell dumpsys battery > "$OUT/battery-$phase.txt"
  "${ADB[@]}" shell dumpsys batterystats > "$OUT/batterystats-$phase.txt"
  "${ADB[@]}" shell dumpsys meminfo "$PACKAGE" > "$OUT/meminfo-$phase.txt" || true
  "${ADB[@]}" shell dumpsys gfxinfo "$PACKAGE" framestats > "$OUT/gfxinfo-$phase.txt" || true
  "${ADB[@]}" shell dumpsys activity services "$PACKAGE" > "$OUT/services-$phase.txt" || true
  "${ADB[@]}" shell top -b -n 1 > "$OUT/top-$phase.txt" 2>&1 || true
}
echo "Device: $SERIAL | package: $PACKAGE | duration: ${DURATION}s" | tee "$OUT/README.txt"
echo "Keep the same screen state and tracking scenario for the full measurement." >> "$OUT/README.txt"
"${ADB[@]}" shell dumpsys batterystats --reset
capture start
START="$(date +%s)"
echo "Measurement started at $(date -Is); waiting ${DURATION}s..."
sleep "$DURATION"
capture end
END="$(date +%s)"
printf 'elapsed_seconds=%s\n' "$((END-START))" >> "$OUT/README.txt"
echo "Results: $OUT"
echo "Note: this is a device snapshot, not a lab-grade energy measurement. Compare equal-duration screen-on and screen-off runs on the same phone."
