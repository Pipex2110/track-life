#!/usr/bin/env bash
# Retry Gradle only for transient dependency/network failures (e.g. Maven Central 429).
# Test, lint, compilation and configuration failures are never retried.
set -Eeuo pipefail

if [[ $# -eq 0 ]]; then
  echo "Usage: $0 <gradle arguments...>" >&2
  exit 64
fi

attempt=1
max_attempts=4
delay=15
log_file="$(mktemp)"
trap 'rm -f "$log_file"' EXIT

while true; do
  : >"$log_file"
  set +e
  ./gradlew "$@" --no-daemon 2>&1 | tee "$log_file"
  status=${PIPESTATUS[0]}
  set -e

  if [[ $status -eq 0 ]]; then
    exit 0
  fi

  if [[ $attempt -ge $max_attempts ]] || ! grep -Eqi \
    'HTTP[^0-9]*(429|500|502|503|504)|status code[[:space:]]+(429|500|502|503|504)|Too Many Requests|rate limit exceeded|Connection reset|Read timed out|Temporary failure in name resolution|UnknownHostException|ConnectException' \
    "$log_file"; then
    exit "$status"
  fi

  echo "::warning::Transient dependency/network failure during Gradle execution (attempt $attempt/$max_attempts). Retrying in ${delay}s."
  sleep "$delay"
  attempt=$((attempt + 1))
  delay=$((delay * 2))
done
