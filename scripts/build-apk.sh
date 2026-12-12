#!/usr/bin/env bash
# Build the patches and a side-by-side SwiftKey that starts with the saved default settings.
# Usage: MORPHE_DESKTOP_JAR=... ANDROID_HOME=... JAVA_HOME=... scripts/build-apk.sh original.apk output-dir
# Writes output-dir/MorpheSwiftkey-<SwiftKey version>+<patch build>.apk and keeps only the three newest
# MorpheSwiftkey-*.apk files there.
# Refresh the defaults first with scripts/export-settings.py <adb serial>.
set -euo pipefail
if [[ $# -ne 2 ]]; then
  sed -n '2,5p' "$0" >&2
  exit 2
fi
input=$(realpath "$1")
outdir=$(realpath -m "$2")
cd "$(dirname "$0")/.."
: "${MORPHE_DESKTOP_JAR:?}" "${JAVA_HOME:?}" "${ANDROID_HOME:?}"
aapt2=$(ls "$ANDROID_HOME"/build-tools/*/aapt2 | sort -V | tail -1)
app_version=$("$aapt2" dump badging "$input" | sed -n "s/^package:.* versionName='\([^']*\)'.*/\1/p")
: "${app_version:?could not read the APK version}"
mkdir -p "$outdir"
version=$(sed -n 's/^version=//p' gradle.properties)
patch_build=$(sed -n 's/^patchBuild=//p' gradle.properties)
output="$outdir/MorpheSwiftkey-$app_version+${patch_build:-0}.apk"
./gradlew buildAndroid --console=plain -Dorg.gradle.java.installations.paths="$JAVA_HOME"
"$JAVA_HOME/bin/java" -Xmx3g -jar "$MORPHE_DESKTOP_JAR" patch \
  -p "patches/build/libs/swiftkey-clipboard-patches-$version.mpp" \
  -e "Change package name" -e "Default settings" -o "$output" "$input"

# Keep the three newest SwiftKey builds; other apps' APKs in the folder are left alone.
ls -1t "$outdir"/MorpheSwiftkey-*.apk 2>/dev/null | tail -n +4 | while IFS= read -r old; do
  echo "Removing old build $old"
  rm -f -- "$old"
done
