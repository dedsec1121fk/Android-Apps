#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_ROOT="$ROOT/app/src/main/jniLibs"
PATCH_FILE="$ROOT/cloudflared/android-dns.patch"
TAG="${CLOUDFLARED_TAG:-2026.9.3}"
NDK_ROOT="${ANDROID_NDK_HOME:-${ANDROID_HOME:-}/ndk/27.1.12297006}"

command -v git >/dev/null
command -v go >/dev/null

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
SRC="$WORK/cloudflared"

git clone --quiet --depth 1 --branch "$TAG" https://github.com/cloudflare/cloudflared.git "$SRC"
git -C "$SRC" apply --3way "$PATCH_FILE"

build_pure() {
  local abi="$1"
  local goarch="$2"
  local out="$OUT_ROOT/$abi/libcloudflared.so"
  mkdir -p "$(dirname "$out")"
  (
    cd "$SRC"
    GOOS=android GOARCH="$goarch" CGO_ENABLED=0       go build -trimpath -ldflags="-s -w" -o "$out" ./cmd/cloudflared
  )
  chmod 0755 "$out"
  test -s "$out"
}

build_armv7() {
  local out="$OUT_ROOT/armeabi-v7a/libcloudflared.so"
  local host_tag="linux-x86_64"
  local cc="$NDK_ROOT/toolchains/llvm/prebuilt/$host_tag/bin/armv7a-linux-androideabi26-clang"
  test -x "$cc" || { echo "Android NDK compiler not found: $cc" >&2; exit 1; }
  mkdir -p "$(dirname "$out")"
  (
    cd "$SRC"
    GOOS=android GOARCH=arm GOARM=7 CGO_ENABLED=1 CC="$cc"       go build -trimpath -ldflags="-s -w" -o "$out" ./cmd/cloudflared
  )
  chmod 0755 "$out"
  test -s "$out"
}

rm -rf "$OUT_ROOT/arm64-v8a" "$OUT_ROOT/armeabi-v7a" "$OUT_ROOT/x86" "$OUT_ROOT/x86_64"

build_pure arm64-v8a arm64
build_armv7
build_pure x86 386
build_pure x86_64 amd64

echo "Built Android cloudflared $TAG:"
for f in "$OUT_ROOT"/*/libcloudflared.so; do
  ls -lh "$f"
  file "$f"
done
