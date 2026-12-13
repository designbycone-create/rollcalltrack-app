#!/usr/bin/env bash
# Checks a release APK for package identity, hardening flags, and banned SDKs.
set -euo pipefail

APK="${1:-/opt/cursor/artifacts/RollCallTrack-v1.1.0-public-unsigned.apk}"
SDK="${ANDROID_HOME:-$HOME/android-sdk}"
BUILD_TOOLS="$SDK/build-tools/35.0.0"
AAPT="$BUILD_TOOLS/aapt"
AAPT2="$BUILD_TOOLS/aapt2"
APKANALYZER="$SDK/cmdline-tools/latest/bin/apkanalyzer"

test -f "$APK"
test -x "$AAPT"
test -x "$AAPT2"
test -x "$APKANALYZER"

BADGING="$(mktemp)"
TREE="$(mktemp)"
MANIFEST="$(mktemp)"
trap 'rm -f "$BADGING" "$TREE" "$MANIFEST"' EXIT

"$AAPT" dump badging "$APK" > "$BADGING"
"$AAPT2" dump xmltree "$APK" --file AndroidManifest.xml > "$TREE"
"$APKANALYZER" manifest print "$APK" > "$MANIFEST"

echo "== package =="
grep -m1 "^package:" "$BADGING"
echo "== manifest flags =="
grep -E 'allowBackup|usesCleartextTraffic|debuggable|android:scheme' "$MANIFEST"

python3 - "$APK" "$BADGING" "$TREE" "$MANIFEST" << 'PY'
import sys, zipfile
apk, badging_path, tree_path, manifest_path = sys.argv[1:]
badging = open(badging_path, encoding="utf-8", errors="replace").read()
tree = open(tree_path, encoding="utf-8", errors="replace").read()
manifest = open(manifest_path, encoding="utf-8", errors="replace").read()

assert "package: name='com.rollcalltrack.app'" in badging
assert "versionName='1.1.0'" in badging
assert "versionCode='4'" in badging
assert "application-debuggable" not in badging, "release APK is debuggable"
assert 'android:debuggable="true"' not in manifest
assert 'android:allowBackup="false"' in manifest
assert 'android:usesCleartextTraffic="false"' in manifest
assert 'package="com.rollcalltrack.app"' in manifest
assert 'android:scheme="rollcalltrack"' in manifest
assert 'android:host="pro"' in manifest
assert 'android:path="/activate"' in manifest
assert "android.permission.POST_NOTIFICATIONS" in manifest
assert "com.rollcalltrack.app.fileprovider" in manifest
assert "androidx.core.content.FileProvider" in manifest
assert 'android:host="item"' in manifest
assert "usesCleartextTraffic" in tree and "=false" in tree.split("usesCleartextTraffic", 1)[1][:80]
assert "allowBackup" in tree and "=false" in tree.split("allowBackup", 1)[1][:40]

blob = bytearray()
with zipfile.ZipFile(apk) as zf:
    for name in zf.namelist():
        if name.startswith("META-INF/"):
            continue
        if name.endswith((".dex", ".xml", ".json", ".txt", ".properties")) or name == "AndroidManifest.xml":
            blob += zf.read(name)
low = bytes(blob).lower()
for needle in (
    b"ca-pub-",
    b"com/google/android/gms/ads",
    b"com.google.android.gms.ads",
    b"billingclient",
    b"com.android.vending.billing",
    b"admob",
):
    if needle in low:
        raise SystemExit(f"banned marker in APK: {needle.decode()}")
if b"adsbygoogle" not in low:
    raise SystemExit("ad-hide rules missing from the APK")
if b"rollcalltrack_alerts" not in low:
    raise SystemExit("notification channel missing from the APK")
print("APK checks passed")
PY

if [ -x "$BUILD_TOOLS/apksigner" ]; then
  echo "== signature =="
  sign_out="$(mktemp)"
  if "$BUILD_TOOLS/apksigner" verify --print-certs "$APK" >"$sign_out" 2>&1; then
    cat "$sign_out"
    echo "APK is signed"
  elif grep -q "DOES NOT VERIFY" "$sign_out"; then
    echo "APK is unsigned (expected when the release keystore is off-repo)"
  else
    cat "$sign_out" >&2
    rm -f "$sign_out"
    exit 1
  fi
  rm -f "$sign_out"
fi
stat -c "size_bytes %s" "$APK"
sha256sum "$APK"
