#!/usr/bin/env bash
set -euo pipefail
repo="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
cd "$repo"
python3 Desktop/prepare_desktop.py --check >/dev/null 2>&1 || python3 Desktop/prepare_desktop.py
exec python3 Desktop/dedsec_desktop.py "$@"
