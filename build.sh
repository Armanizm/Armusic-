#!/bin/bash
# Armusic build (v16.2+): the project now builds with Gradle (Media3 ExoPlayer is a library dependency, so the
# old aapt2/javac/d8 one-shot build no longer works). Equivalent to:  ./gradlew assembleRelease
# Signing passwords live in keystore.properties (read by build.gradle; never put them in this script or print them).
set -e
cd "$(dirname "$0")"
[ -f /workspace/tools/env.sh ] && . /workspace/tools/env.sh
# v18.3: "./build.sh check" = unit tests + lint gate (no signing, no APK). Fails on any lint error or when the
# lint warning count rises above lint-baseline-count.txt. Lower the baseline when you fix warnings.
if [ "${1:-}" = "check" ]; then
    ./gradlew testReleaseUnitTest lintRelease --console=plain
    R=build/reports/lint-results-release.xml
    [ -f "$R" ] || { echo "CHECK FAILED: no lint report"; exit 1; }
    E=$(grep -c 'severity="\(Error\|Fatal\)"' "$R" || true)
    W=$(grep -c 'severity="Warning"' "$R" || true)
    B=$(cat lint-baseline-count.txt 2>/dev/null || echo 0)
    echo "lint: $E errors, $W warnings (baseline $B)"
    [ "$E" -eq 0 ] || { echo "CHECK FAILED: lint errors"; exit 1; }
    [ "$W" -le "$B" ] || { echo "CHECK FAILED: lint warnings rose from $B to $W"; exit 1; }
    # v20.2: coupling gate. "ma." references (helpers reaching into MainActivity) may only go down.
    M=$(grep -o '\bma\.' -r src | wc -l)
    MB=$(cat ma-count-baseline.txt 2>/dev/null || echo 999999)
    echo "ma. references: $M (baseline $MB)"
    [ "$M" -le "$MB" ] || { echo "CHECK FAILED: ma. references rose from $MB to $M"; exit 1; }
    echo "CHECK OK"
    exit 0
fi
[ -f keystore.jks ] || { echo "keystore.jks missing: updates would not install over the existing app. Stop."; exit 1; }
[ -f keystore.properties ] || { echo "keystore.properties missing (storePassword=..., keyPassword=..., keyAlias=...)"; exit 1; }
./gradlew assembleRelease --console=plain
APK=build/outputs/apk/release/Armusic-release.apk
cp "$APK" Armusic.apk
"${ANDROID_HOME:?set ANDROID_HOME}/build-tools/34.0.0/apksigner" verify --print-certs Armusic.apk | grep "SHA-256" && ls -la Armusic.apk
