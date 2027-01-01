#!/usr/bin/env bash
# Plays real Dolby and DTS songs into fake DACs: file, Media3 extractor, the app's FFmpeg, channel mixing, USB, DAC.
# Run build.sh first; `media.sh --cases 807` replays one case. The app's decoder is also compared with desktop ffmpeg (needs ffmpeg and Python with numpy).
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT=core/external-audio/build/dac-lab
FILES=core/external-audio/build/dac-lab-media
SDK="$(cygpath -u "${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}")"
CACHE="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"
VERSION="$(sed -n 's/^media3 = "\(.*\)"/\1/p' gradle/libs.versions.toml | tr -d '\r')"
mkdir -p "$FILES/audio" "$FILES/play" "$FILES/decoded" "$OUT/media/classes" "$OUT/media/jars"

while IFS= read -r url; do
    name="$(basename "$url")"
    [ -s "$FILES/audio/$name" ] || curl -fsS --max-time 60 -o "$FILES/audio/$name" "$url"
    # Media3 reads TrueHD and DTS only inside a container, as they come on real discs and downloads.
    case "$name" in
        *.thd|*.dts) [ -s "$FILES/play/$name.mkv" ] || ffmpeg -v error -y -i "$FILES/audio/$name" -map 0:a -c copy "$FILES/play/$name.mkv" ;;
        *) cp -u "$FILES/audio/$name" "$FILES/play/$name" ;;
    esac
done < <(grep -v '^#' tools/dac-lab/media/samples.txt | tr -d '\r')

# Dolby and DTS with its own tone in every channel (500 Hz, 810 Hz, ...), so a lost or swapped channel shows.
tones() {
    local codec=$1 layout=$2 channels=$3 extension=$4 expression="" index
    local name="tones_${codec}_${layout//[()]/_}.$extension"
    [ -s "$FILES/play/$name" ] && return
    for ((index = 0; index < channels; index++)); do expression+="${expression:+|}0.3*sin(2*PI*$((500 + 310 * index))*t)"; done
    ffmpeg -v error -y -f lavfi -i "aevalsrc=$expression:s=48000:c=$layout:d=1.5" -c:a "$codec" -strict -2 "$FILES/play/$name"
}
for codec in ac3 eac3; do
    tones $codec mono 1 $codec; tones $codec stereo 2 $codec; tones $codec 3.0 3 $codec; tones $codec "quad(side)" 4 $codec
    tones $codec "3.0(back)" 3 $codec; tones $codec 4.0 4 $codec; tones $codec 2.1 3 $codec; tones $codec 3.1 4 $codec; tones $codec 4.1 5 $codec
    tones $codec "5.0(side)" 5 $codec; tones $codec "5.1(side)" 6 $codec
done
tones truehd "5.1(side)" 6 mkv; tones truehd stereo 2 mkv; tones dca stereo 2 mkv; tones dca "5.1(side)" 6 mkv

rm -f "$OUT"/media/jars/*.jar
for name in common container database datasource decoder exoplayer extractor inspector; do
    unzip -p "$(ls "$CACHE/androidx.media3/media3-$name/$VERSION"/*/*.aar | head -1)" classes.jar > "$OUT/media/jars/$name.jar"
done
DECODER="$(ls "$CACHE"/org.jellyfin.media3/media3-ffmpeg-decoder/"$VERSION"*/*/*.aar | head -1)"
unzip -p "$DECODER" classes.jar > "$OUT/media/jars/ffmpeg.jar"
unzip -p "$DECODER" jni/x86_64/libffmpegJNI.so > "$OUT/media/libffmpegJNI.so"
cp "$(ls "$CACHE"/com.google.guava/guava/*/*/guava-*[0-9]-android.jar "$CACHE"/com.google.guava/guava/*/*/guava-*-jre.jar 2>/dev/null | head -1)" "$OUT/media/jars/guava.jar"
for name in annotation-jvm collection-jvm; do
    cp "$(ls "$CACHE/androidx.${name%-jvm}/$name"/*/*/"$name"-*[0-9].jar | sort -V | tail -1)" "$OUT/media/jars/$name.jar"
done
cp "$(ls "$CACHE"/org.jetbrains.kotlin/kotlin-stdlib/2.*/*/kotlin-stdlib-*[0-9].jar | sort -V | tail -1)" "$OUT/media/jars/kotlin.jar"
# The app's own decoder and layout classes, straight from its compiled modules.
index=0
for class in androidx/media3/decoder/ffmpeg/LayoutAudioDecoder com/tanos/inami/externalaudio/FfmpegChannelLayout com/tanos/inami/playback/audio/ChannelLayout; do
    case $class in androidx*) module=data ;; *external*) module=external-audio ;; *) module=playback ;; esac
    found="$(find core/$module/build -path "*/debug*" -path "*/$class.class" | xargs ls -t | head -1)"
    root="${found%/$class.class}"
    package="$(dirname "$class")"
    index=$((index + 1))
    (cd "$root" && jar cf "$OLDPWD/$OUT/media/jars/app$index.jar" $(ls "$package"/Layout*Decoder*.class "$package"/FfmpegChannelLayout*.class "$package"/ChannelLayout.class "$package"/ChannelRemap*.class 2>/dev/null))
done
cp core/external-audio/build/intermediates/merged_native_libs/debug/mergeDebugNativeLibs/out/lib/x86_64/libinami_codecs.so "$OUT/media/"
ANDROID="$(cygpath -m "$(ls -d "$SDK"/platforms/android-*/android.jar | sort -V | tail -1)")"
javac -nowarn -Xlint:none -proc:none -cp "$ANDROID;$(ls "$OUT"/media/jars/*.jar | tr '\n' ';')" -d "$OUT/media/classes" tools/dac-lab/media/MediaDecode.java 2>&1 | { grep -E 'error|\.java:' || true; }
jar cf "$OUT/media/jars/lab.jar" -C "$OUT/media/classes" .
D8="$(ls "$SDK"/build-tools/*/lib/d8.jar | sort -V | tail -1)"
rm -f "$OUT/media/media.jar"
if ! java -cp "$(cygpath -m "$D8")" com.android.tools.r8.D8 --debug --min-api 34 --lib "$ANDROID" \
    --output "$OUT/media/media.jar" "$OUT"/media/jars/*.jar > "$OUT/media/d8.log" 2>&1; then
    grep -m5 -iE 'error|exception' "$OUT/media/d8.log"
    exit 1
fi
MEDIA=1 bash tools/dac-lab/run.sh --media /data/local/tmp/dac-lab/decoded --jobs "${JOBS:-4}" "$@"
