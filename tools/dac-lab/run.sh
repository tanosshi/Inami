#!/usr/bin/env bash
# Runs fake DACs in a headless emulator: run.sh --seeds 1-200 --jobs 4. Run build.sh first.
# Stops after LIMIT seconds (300), because a deadlocked emulator kernel never finishes.
# Talks only to the emulator it names; a connected phone is never used. KEEP=1 leaves the emulator running.
set -euo pipefail
cd "$(dirname "$0")/../.."
export MSYS_NO_PATHCONV=1
OUT=core/external-audio/build/dac-lab
SDK="$(cygpath -u "${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}")"
PORT=5582
ADB=("$SDK/platform-tools/adb.exe" -s "emulator-$PORT")
REMOTE=/data/local/tmp/dac-lab

started=0
if ! "${ADB[@]}" get-state >/dev/null 2>&1; then
    "$SDK/emulator/emulator.exe" -avd "${AVD:-inami_36}" -port $PORT -read-only -no-window -no-audio -no-boot-anim \
        -no-snapshot-save -no-snapshot-load -gpu swiftshader_indirect > "$OUT/emulator.log" 2>&1 &
    started=1
fi
stop() { if [ $started = 1 ] && [ "${KEEP:-0}" != 1 ]; then "${ADB[@]}" emu kill >/dev/null 2>&1 || true; fi; }
trap stop EXIT

for _ in $(seq 90); do
    [ "$("${ADB[@]}" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break
    sleep 1
done
for _ in $(seq 20); do
    [ "$("${ADB[@]}" shell id -u 2>/dev/null | tr -d '\r')" = 0 ] && break
    "${ADB[@]}" root >/dev/null 2>&1 || true
    sleep 1
done
"${ADB[@]}" shell "setenforce 0; test -e /sys/devices/platform/vhci_hcd.0/attach || { insmod /vendor/lib/modules/usbip-core.ko; insmod /vendor/lib/modules/vhci-hcd.ko; }; mkdir -p $REMOTE"
"${ADB[@]}" push "$OUT/lab.jar" "$OUT/libdac_lab.so" "$OUT/libinami_external_audio.so" "$OUT/libsoxr.so" $REMOTE/ >/dev/null
if [ "${MEDIA:-0}" = 1 ]; then
    FILES=core/external-audio/build/dac-lab-media
    "${ADB[@]}" shell "rm -rf $REMOTE/play $REMOTE/decoded; mkdir -p $REMOTE/decoded"
    "${ADB[@]}" push "$OUT/media/media.jar" "$OUT/media/libffmpegJNI.so" "$OUT/media/libinami_codecs.so" "$FILES/play" $REMOTE/ >/dev/null
    "${ADB[@]}" shell "cd $REMOTE && CLASSPATH=$REMOTE/media.jar LD_LIBRARY_PATH=$REMOTE app_process -Djava.library.path=$REMOTE / \
        androidx.media3.decoder.ffmpeg.MediaDecode $REMOTE/play $REMOTE/decoded 2>&1" | tee "$OUT/decode.txt"
    rm -rf "$FILES/decoded"
    "${ADB[@]}" pull $REMOTE/decoded "$FILES/" >/dev/null
    python tools/dac-lab/media/check_decode.py "$FILES/play" "$FILES/decoded" || status=$?
fi
timeout -k 5 "${LIMIT:-300}" "${ADB[@]}" shell "cd $REMOTE && CLASSPATH=$REMOTE/lab.jar LD_LIBRARY_PATH=$REMOTE app_process -Djava.library.path=$REMOTE / \
    com.tanos.inami.externalaudio.lab.DacLabMainKt $* 2>&1" | tee "$OUT/report.txt" || status=$?
# The kernel dropping a fake DAC over a protocol error is a fault of the lab, not of the engine.
"${ADB[@]}" shell "dmesg | grep -iE 'cannot find a urb|vhci.*(error|unknown pdu)' | tail -5"
exit ${status:-0}
