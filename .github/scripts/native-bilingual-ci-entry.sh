#!/usr/bin/env bash
set -euo pipefail

# One shell entry point: the emulator runner executes its script field via /bin/sh.
apk_folder="${1:?missing APK directory}"
feature_mode="${2:-false}"

bash .github/scripts/native-bilingual-smoke.sh "$apk_folder"
export DEDSEC_LAUNCHER_EDITION="${4:-lite}"
if [[ "$feature_mode" == "true" ]]; then
    if [[ "${3:-all}" == "regression" ]]; then
        failures=0
        for scope in home widget_canvas layout fk_transfer; do
            echo "[ANDROID REGRESSION] Running $scope"
            python3 .github/scripts/native-bilingual-feature-test.py "$scope" || failures=$((failures + 1))
        done
        test "$failures" -eq 0
    elif [[ "${3:-all}" == "compat_full" ]]; then
        failures=0
        # One emulator can exercise the highest-value native features together;
        # this avoids repeated Android boot/download costs for separate runs.
        for scope in specs modules offline home widget_canvas personalization advanced layout updates fk_transfer; do
            echo "[ANDROID COMPAT] Running scope $scope"
            python3 .github/scripts/native-bilingual-feature-test.py "$scope" || failures=$((failures + 1))
        done
        test "$failures" -eq 0
    else
        python3 .github/scripts/native-bilingual-feature-test.py "${3:-all}"
    fi
fi
