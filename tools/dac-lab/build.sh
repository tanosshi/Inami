#!/usr/bin/env bash
# Builds only core:external-audio and its lab, unminified, into core/external-audio/build/dac-lab.
set -euo pipefail
cd "$(dirname "$0")/../.."
MODULE=core/external-audio
OUT=$MODULE/build/dac-lab
SDK="$(cygpath -u "${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}")"
NDK="$(ls -d "$SDK"/ndk/* | sort -V | tail -1)/toolchains/llvm/prebuilt/windows-x86_64"
D8="$(ls "$SDK"/build-tools/*/lib/d8.jar | sort -V | tail -1)"
mkdir -p "$OUT/jars"

LIBRARY="$MODULE/build/intermediates/merged_native_libs/debug/mergeDebugNativeLibs/out/lib/x86_64"
NATIVE_TASK=()
if [ ! -f "$LIBRARY/libinami_external_audio.so" ] ||
    [ -n "$(find $MODULE/src/main/cpp -newer "$LIBRARY/libinami_external_audio.so" -type f | head -1)" ]; then
    NATIVE_TASK=(:core:external-audio:mergeDebugNativeLibs)
fi
./gradlew --no-daemon -Pkotlin.compiler.execution.strategy=in-process -I tools/dac-lab/classpath.init.gradle.kts \
    "${NATIVE_TASK[@]}" :core:external-audio:dacLabClasspath :core:playback:compileDebugKotlin "$@"

rm -f "$OUT"/jars/*.jar
index=0
while IFS= read -r entry; do
    entry="${entry%$'\r'}"
    index=$((index + 1))
    # The lab touches no Android UI, so only Inami's own modules, the Kotlin library and coroutines are dexed.
    case "$entry" in
        */R.jar) continue ;;
        */core/*/build/*|*/kotlin-stdlib-[2-9]*|*/kotlinx-coroutines-core-jvm-*) ;;
        *) continue ;;
    esac
    if [ -d "$entry" ]; then
        [ -n "$(find "$entry" -name '*.class' | head -1)" ] && jar cf "$OUT/jars/$index.jar" -C "$entry" .
    elif [[ "$entry" == *.jar ]]; then
        cp "$entry" "$OUT/jars/$index.jar"
    fi
done < "$OUT/classpath.txt"

rm -f "$OUT/lab.jar"
if ! java -cp "$(cygpath -m "$D8")" com.android.tools.r8.D8 --debug --min-api 34 \
    --lib "$(cygpath -m "$(ls -d "$SDK"/platforms/android-*/android.jar | sort -V | tail -1)")" \
    --output "$OUT/lab.jar" "$OUT"/jars/*.jar > "$OUT/d8.log" 2>&1; then
    grep -m5 -iE 'error|exception' "$OUT/d8.log"
    exit 1
fi

"$NDK/bin/clang++.exe" --target=x86_64-linux-android34 -std=c++20 -O2 -Wall -Wextra -shared -fPIC -static-libstdc++ \
    "$MODULE/src/test/cpp/lab/dac_lab_jni.cpp" -o "$OUT/libdac_lab.so"
cp "$LIBRARY/libinami_external_audio.so" "$LIBRARY/libsoxr.so" "$OUT/"
echo "Built $OUT"
