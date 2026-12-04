#!/usr/bin/env bash
set -Eeuo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
PYTHON_BIN="${PYTHON_BIN:-python3}"
VENV="${VENV:-$ROOT/backend/.venv}"

echo "=== Life Track bootstrap 0.32.1-dev ==="
command -v "$PYTHON_BIN" >/dev/null || { echo "ERROR: Python no encontrado"; exit 1; }
"$PYTHON_BIN" --version
"$PYTHON_BIN" -m venv "$VENV"
"$VENV/bin/python" -m pip install --upgrade pip
"$VENV/bin/python" -m pip install -r backend/requirements-dev.txt

echo "Bootstrap completado. Ejecuta: ./scripts/preflight.sh"
