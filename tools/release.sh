#!/usr/bin/env bash
# Makes the app file that can be given to other people.
#   tools/release.sh key   once: creates the signing key
#   tools/release.sh       tests, builds and signs the current commit
# The password is typed into keytool or apksigner. It is never stored, passed as an argument or given to Gradle.
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."

key="${QURBPAY_KEY:-$HOME/qurbpay-signing/qurbpay.p12}"
case "$(realpath -m "$key")" in "$PWD"/*) echo "Keep the key outside the project." >&2; exit 1 ;; esac

if [[ "${1:-}" == key ]]; then
    [[ ! -e "$key" ]] || { echo "There is already a key at $key. It was not changed." >&2; exit 1; }
    mkdir -p "$(dirname "$key")"
    keytool -genkeypair -alias qurbpay -keyalg RSA -keysize 4096 -validity 10000 \
        -storetype PKCS12 -dname "CN=QurbPay" -keystore "$key"
    echo "Key created: $key"
    echo "Back up this file and its password in two separate places. Without them the app can never be updated."
    exit
fi
[[ $# -eq 0 ]] || { echo "Usage: tools/release.sh [key]" >&2; exit 1; }
[[ -f "$key" ]] || { echo "No key yet. Run: tools/release.sh key" >&2; exit 1; }
[[ -z "$(git status --porcelain)" ]] || { echo "Commit or undo your changes first." >&2; exit 1; }

sdk="$(sed -n 's/^sdk\.dir=//p' local.properties)"
tools="$sdk/build-tools/$(sed -n 's/.*buildToolsVersion = "\(.*\)".*/\1/p' app/build.gradle.kts)"
version="$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)"
out="out/QurbPay-$version.apk"

echo "Testing and building QurbPay $version. This takes a few minutes."
./gradlew --quiet :payment-core:test :app:testDebugUnitTest :app:lintRelease :app:assembleRelease

mkdir -p out
rm -f "$out" "$out.tmp"
"$tools/apksigner" sign --ks "$key" --ks-key-alias qurbpay --v4-signing-enabled false \
    --out "$out.tmp" app/build/outputs/apk/release/app-release-unsigned.apk
"$tools/apksigner" verify --print-certs "$out.tmp" | grep 'certificate SHA-256'
mv "$out.tmp" "$out"
chmod 644 "$out"
echo "File SHA-256: $(sha256sum "$out" | cut -d' ' -f1)"
echo "Commit: $(git rev-parse --short HEAD)"
echo "Ready: $out"
