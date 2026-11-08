#!/usr/bin/env bash
set -euo pipefail

# One shell entry point: the emulator runner executes its script field via /bin/sh.
apk_folder="${1:?missing APK directory}"
feature_mode="${2:-false}"

bash .github/scripts/native-bilingual-smoke.sh "$apk_folder"
export DEDSEC_LAUNCHER_EDITION="${4:-lite}"
if [[ "$feature_mode" == "true" ]]; then
    python3 .github/scripts/native-bilingual-feature-test.py "${3:-all}"
fi
