#!/usr/bin/env bash
# Research-only: no Android SDK, Gradle, Keystore, device or GitHub Actions.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
LAB="$ROOT/cell-research/android-memory"
SRC="$LAB/src/ExperienceJournal.kt"
TEST="$LAB/tests/GcmCryptoRegressionJvmTest.kt"
command -v kotlinc >/dev/null || { echo "BLOCKED: kotlinc not installed" >&2; exit 3; }
command -v java >/dev/null || { echo "BLOCKED: java not installed" >&2; exit 3; }
[[ -f "$SRC" && -f "$TEST" ]] || { echo "BLOCKED: missing source or test" >&2; exit 3; }
# Ordinary JVM JCE tolerates a caller IV; AndroidKeyStore with the configured
# randomized-encryption requirement does not. This explicit source guard
# catches a regression that JVM crypto roundtrip tests alone cannot detect.
segment="$(sed -n '/private fun encrypt(clear: ByteArray)/,/private fun decrypt(blob: ByteArray)/p' "$SRC")"
[[ "$segment" == *'cipher.init(Cipher.ENCRYPT_MODE, key)'* ]] ||
    { echo "FAIL: GCM encrypt must let provider choose IV" >&2; exit 2; }
[[ "$segment" == *'val iv = cipher.iv'* ]] ||
    { echo "FAIL: ciphertext must contain provider-generated IV" >&2; exit 2; }
if grep -Fq 'GCMParameterSpec' <<<"$segment"; then
    echo "FAIL: caller IV in GCM encryption violates AndroidKeyStore IND-CPA policy" >&2
    exit 2
fi
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
kotlinc "$SRC" "$TEST" -include-runtime -d "$TMP/gcm-regression.jar"
java -cp "$TMP/gcm-regression.jar" io.jarvis.mobile.cellresearch.GcmCryptoRegression
