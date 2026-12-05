#!/usr/bin/env bash
set -Eeuo pipefail

# android-emulator-runner executes each script line independently, so keep
# shell control flow in this dedicated script rather than inline YAML.
serial="emulator-5554"
timeout 30s adb -s "$serial" wait-for-device

boot_status=""
for attempt in $(seq 1 60); do
    device_state="$(adb -s "$serial" get-state 2>/dev/null || true)"
    if [[ "$device_state" == "device" ]]; then
        boot_status="$(adb -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
        if [[ "$boot_status" == "1" ]]; then
            break
        fi
    fi
    sleep 2
done

if [[ "$boot_status" != "1" ]]; then
    echo "::error::Android emulator did not reach sys.boot_completed=1."
    adb devices -l || true
    adb -s "$serial" logcat -d -t 300 || true
    exit 1
fi

sdk="$(adb -s "$serial" shell getprop ro.build.version.sdk | tr -d '\r')"
echo "Android emulator booted successfully (API $sdk)."
