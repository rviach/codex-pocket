#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
sdk_dir=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/workspace/.android-sdk}}
tools_dir=$sdk_dir/build-tools/35.0.0
android_jar=$sdk_dir/platforms/android-35/android.jar
boot_classpath=$android_jar:$tools_dir/core-lambda-stubs.jar
build_dir=$PWD/build
cache_dir=${POCKET_PACKAGE_CACHE:-$build_dir/packages}
apk=$build_dir/Pocket-Agents.apk
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT

mkdir -p "$build_dir" "$work/classes" "$work/package" "$work/generated"
python3 scripts/native-runtime.py "$cache_dir" "$work/package/lib/arm64-v8a" "$work/assets"
# Node.js and, when FIRST_AGENT_PHONE_BUNDLE names first-agent's dist/phone/first-agent-phone.tar.gz, its server.
python3 scripts/phone-host-runtime.py "$cache_dir" "$work/assets"
cp app/src/main/assets/termux-LICENSE.md "$work/assets/"
"$tools_dir/aapt2" compile --dir app/src/main/res -o "$work/resources.zip"
# POCKET_APPLICATION_ID installs a test build next to the released app (own data, own sign-ins).
rename=()
if [[ -n ${POCKET_APPLICATION_ID:-} ]]; then rename=(--rename-manifest-package "$POCKET_APPLICATION_ID"); fi
"$tools_dir/aapt2" link -I "$android_jar" -A "$work/assets" --java "$work/generated" "${rename[@]}" \
    --manifest app/src/main/AndroidManifest.xml "$work/resources.zip" -o "$work/base.apk"

annotations=$cache_dir/annotation-1.3.0.jar
if [[ ! -f "$annotations" ]]; then
    curl -fsSL --retry 2 https://dl.google.com/dl/android/maven2/androidx/annotation/annotation/1.3.0/annotation-1.3.0.jar \
        -o "$annotations"
fi
printf '%s  %s\n' 97dc45afefe3a1e421da42b8b6e9f90491477c45fc6178203e3a5e8a05ee8553 "$annotations" \
    | sha256sum --check --status
xz_jar=$cache_dir/xz-1.10.jar
if [[ ! -f "$xz_jar" ]]; then
    curl -fsSL --retry 2 https://repo.maven.apache.org/maven2/org/tukaani/xz/1.10/xz-1.10.jar \
        -o "$xz_jar"
fi
printf '%s  %s\n' 95c63c1a55b22dd6453890a419cc1a640f790bbf7d8ae82db1e30aefefb08888 "$xz_jar" \
    | sha256sum --check --status
mapfile -t sources < <(find app/src/main/java "$work/generated" -name '*.java' -type f)

if command -v javac >/dev/null; then
    javac -source 8 -target 8 -encoding UTF-8 -bootclasspath "$boot_classpath" \
        -classpath "$annotations:$xz_jar" -d "$work/classes" "${sources[@]}"
else
    compiler=$cache_dir/ecj-3.38.0.jar
    if [[ ! -f "$compiler" ]]; then
        curl -fsSL --retry 2 \
            https://repo.maven.apache.org/maven2/org/eclipse/jdt/ecj/3.38.0/ecj-3.38.0.jar \
            -o "$compiler"
    fi
    printf '%s  %s\n' 97c566b120009c203a2fc8b291f4a9adbc171cf1ccb70f06f6b4e1828c00ce8e "$compiler" \
        | sha256sum --check --status
    java -jar "$compiler" -8 -warn:-deprecation -encoding UTF-8 -bootclasspath "$boot_classpath" \
        -classpath "$annotations:$xz_jar" -d "$work/classes" "${sources[@]}"
fi
(
    cd "$work/classes"
    zip -q -r "$work/app.jar" dev com
)
"$tools_dir/d8" --lib "$android_jar" --classpath "$annotations" --min-api 26 \
    --output "$work/package" "$work/app.jar" "$xz_jar"
(
    cd "$work/package"
    zip -q -5 -r "$work/base.apk" classes*.dex lib
)
"$tools_dir/zipalign" -f 4 "$work/base.apk" "$work/aligned.apk"

keystore=${POCKET_KEYSTORE:-$build_dir/debug.keystore}
if [[ ! -f "$keystore" ]]; then
    keytool -genkeypair -keystore "$keystore" -storepass android -keypass android \
        -alias androiddebugkey -dname 'CN=Android Debug,O=Android,C=US' \
        -validity 10000 -keyalg RSA -keysize 2048
fi
"$tools_dir/apksigner" sign --ks "$keystore" --ks-pass pass:android --key-pass pass:android \
    --ks-key-alias androiddebugkey --out "$apk" "$work/aligned.apk"
printf 'APK: %s\n' "$apk"
