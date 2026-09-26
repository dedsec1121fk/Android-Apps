#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_ROOT="$ROOT/app/src/main/jniLibs"
TAG="${CLOUDFLARED_TAG:-2026.9.3}"
NDK_ROOT="${ANDROID_NDK_HOME:-${ANDROID_HOME:-}/ndk/27.1.12297006}"

command -v git >/dev/null
command -v go >/dev/null
command -v python3 >/dev/null
command -v gofmt >/dev/null

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
SRC="$WORK/cloudflared"

git clone --quiet --depth 1 --branch "$TAG" https://github.com/cloudflare/cloudflared.git "$SRC"

# Android does not expose a normal /etc/resolv.conf to app processes. Inject
# Android-only DNS resolver shims instead of applying a fragile source patch.
cat > "$SRC/cmd/cloudflared/dns_android.go" <<'EOF'
//go:build android

package main

import (
    "context"
    "net"
    "time"
)

var androidNameservers = []string{
    "1.1.1.1:53",
    "1.0.0.1:53",
    "8.8.8.8:53",
}

func init() {
    net.DefaultResolver = &net.Resolver{
        PreferGo: true,
        Dial: func(ctx context.Context, network, _ string) (net.Conn, error) {
            var lastErr error
            for _, ns := range androidNameservers {
                d := net.Dialer{Timeout: 5 * time.Second}
                conn, err := d.DialContext(ctx, network, ns)
                if err == nil {
                    return conn, nil
                }
                lastErr = err
                if ctx.Err() != nil {
                    break
                }
            }
            return nil, lastErr
        },
    }
}
EOF

python3 - "$SRC/ingress/origins/dns.go" <<'PY'
from pathlib import Path
import sys

p = Path(sys.argv[1])
s = p.read_text()

old = '''	defaultResolverAddr = netip.AddrPortFrom(netip.MustParseAddr("127.0.0.1"), defaultResolverPort)
)'''
new = '''	defaultResolverAddr = netip.AddrPortFrom(netip.MustParseAddr("127.0.0.1"), defaultResolverPort)

	resolverDialFunc netDial = net.Dial
)'''
if old not in s:
    raise SystemExit("cloudflared dns.go resolver var layout changed")
s = s.replace(old, new, 1)

old = '&resolver{dialFunc: net.Dial}'
new = '&resolver{dialFunc: resolverDialFunc}'
if old not in s:
    raise SystemExit("cloudflared dns.go resolver constructor layout changed")
s = s.replace(old, new, 1)

p.write_text(s)
PY

cat > "$SRC/ingress/origins/dns_android.go" <<'EOF'
//go:build android

package origins

import (
    "net"
    "net/netip"
)

func init() {
    defaultResolverAddr = netip.AddrPortFrom(
        netip.MustParseAddr("1.1.1.1"),
        defaultResolverPort,
    )
    resolverDialFunc = func(network, address string) (net.Conn, error) {
        if isUnusableAndroidResolver(address) {
            address = defaultResolverAddr.String()
        }
        return net.Dial(network, address)
    }
}

func isUnusableAndroidResolver(address string) bool {
    host, _, err := net.SplitHostPort(address)
    if err != nil {
        return true
    }
    addr, err := netip.ParseAddr(host)
    if err != nil {
        return true
    }
    return addr.IsLoopback() || addr.IsUnspecified()
}
EOF

gofmt -w   "$SRC/cmd/cloudflared/dns_android.go"   "$SRC/ingress/origins/dns.go"   "$SRC/ingress/origins/dns_android.go"

build_android() {
  local abi="$1"
  local goarch="$2"
  local cc_name="$3"
  local goarm="${4:-}"
  local out="$OUT_ROOT/$abi/libcloudflared.so"
  local host_tag="linux-x86_64"
  local cc="$NDK_ROOT/toolchains/llvm/prebuilt/$host_tag/bin/$cc_name"

  test -x "$cc" || { echo "Android NDK compiler not found: $cc" >&2; exit 1; }
  mkdir -p "$(dirname "$out")"

  (
    cd "$SRC"
    if [ -n "$goarm" ]; then
      GOOS=android GOARCH="$goarch" GOARM="$goarm" CGO_ENABLED=1 CC="$cc" \
        go build -trimpath -ldflags="-s -w" -o "$out" ./cmd/cloudflared
    else
      GOOS=android GOARCH="$goarch" CGO_ENABLED=1 CC="$cc" \
        go build -trimpath -ldflags="-s -w" -o "$out" ./cmd/cloudflared
    fi
  )

  chmod 0755 "$out"
  test -s "$out"
}

rm -rf "$OUT_ROOT/arm64-v8a" "$OUT_ROOT/armeabi-v7a" "$OUT_ROOT/x86" "$OUT_ROOT/x86_64"

build_android arm64-v8a   arm64 aarch64-linux-android26-clang
build_android armeabi-v7a arm   armv7a-linux-androideabi26-clang 7
build_android x86         386   i686-linux-android26-clang
build_android x86_64      amd64 x86_64-linux-android26-clang

echo "Built Android cloudflared $TAG:"
for f in "$OUT_ROOT"/*/libcloudflared.so; do
  ls -lh "$f"
  file "$f"
done
