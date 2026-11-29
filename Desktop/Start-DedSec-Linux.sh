#!/usr/bin/env bash
set -euo pipefail
repo="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
cd "$repo"
${PYTHON:-python3.12} Desktop/prepare_desktop.py --check >/dev/null 2>&1 || ${PYTHON:-python3.12} Desktop/prepare_desktop.py
${PYTHON:-python3.12} Desktop/prepare_survival.py --check >/dev/null 2>&1 || ${PYTHON:-python3.12} Desktop/prepare_survival.py
exec ${PYTHON:-python3.12} Desktop/dedsec_desktop.py "$@"
