#!/usr/bin/env bash
set -euo pipefail

case "$1" in
  30)
    PREVIOUS_LAUNCHER_VERSION=3.3.95 bash .github/scripts/test-signed-arm64-install.sh /tmp/verify/AndroidAppLauncher-arm64-v8a-debug.apk /tmp/verify/previous.apk
    failed=0
    python3 .github/scripts/test-drawer-return.py || failed=1
    python3 .github/scripts/test-portable-layout-backup.py || failed=1
    exit "$failed"
    ;;
  33)
    ln -s /tmp/verify /tmp/dedsec-native-apks
    failed=0
    python3 .github/scripts/test-launcher-home-memory.py /tmp/verify/AndroidAppLauncher-debug.apk || failed=1
    bash .github/scripts/native-bilingual-ci-entry.sh /tmp/verify true requested_features integrated || failed=1
    exit "$failed"
    ;;
  *) exit 2 ;;
esac
