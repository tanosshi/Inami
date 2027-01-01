# R8 full mode is ON for release (AGP 9 default). Rules are scoped PER LIBRARY, never package-wide
# (plan/00 §5; r8-analyzer SKILL.md flags broad rules). Media3/Room/Hilt/Coil/AndroidX ship consumer
# keep rules — we add none for them (REDUNDANT-RULES guidance).

# --- NewPipeExtractor: service loading + Rhino/JS engine reflection (loaded-by-name pattern) ---
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.mozilla.javascript.** { *; }
-dontwarn org.mozilla.javascript.**
-dontwarn org.schabi.newpipe.extractor.**

# --- youtubedl-android: JNI / asset-driven Python runtime ---
-keep class com.yausername.youtubedl_android.** { *; }
-keep class com.yausername.ffmpeg.** { *; }
# commons-compress ExtraFieldUtils instantiates ZipExtraField impls reflectively while unzipping the Python runtime.
-keep,allowobfuscation class * implements org.apache.commons.compress.archivers.zip.ZipExtraField { <init>(); }

# --- Media3 FFmpeg decoder: LayoutFfmpegDecoder reads this field by name to reach the speaker layout ---
-keepclassmembers class androidx.media3.decoder.ffmpeg.FfmpegAudioDecoder { long nativeContext; }

# --- jaudiotagger: reflective tag-frame instantiation (getDeclaredConstructor pattern) ---
-keep class org.jaudiotagger.** { *; }
-dontwarn org.jaudiotagger.**
# jaudiotagger's MP4 reader builds jcodec boxes reflectively through Box(Header) constructors.
-keepclassmembers class org.jcodec.containers.mp4.boxes.** { public <init>(...); }
-dontwarn java.awt.**            # desktop refs unused on Android (optional-dependency pattern)

# --- kotlinx-serialization: keep generated $serializer companions only (NOT package-wide) ---
-keepclassmembers,allowshrinking,allowoptimization class **$$serializer { *; }
-keepclasseswithmembers class com.tanos.inami.**$Companion { *; }

# --- Home screen widgets: Glance creates action callbacks by class name through their no-arg constructor ---
-keep class com.tanos.inami.feature.widget.glance.** implements androidx.glance.appwidget.action.ActionCallback { <init>(); }

# --- ktor: IntellijIdeaDebugDetector probes JDK management beans that do not exist on Android ---
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean

# --- network circuit breaker: diagnostics read this exception's class name. R8 class merging folded it
# into an unrelated exception, so circuit-open failures were reported as FileSystemException. ---
-keep class com.tanos.inami.network.health.ProviderCircuitOpenException { *; }
