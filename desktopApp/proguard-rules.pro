-verbose

# OkHttp platform-specific warnings
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.bouncycastle.crypto.prng.org.bouncycastle.crypto.prng.DRBG

# Android-specific classes not available on Desktop
-dontwarn android.**
-dontwarn dalvik.system.**

# jaudiotagger android support
-dontwarn org.jaudiotagger.tag.images.AndroidArtwork

# jsoup re2j support
-dontwarn com.google.re2j.**
-dontwarn org.jsoup.helper.Re2jRegex**

# Protobuf dynamic references
-dontwarn com.google.protobuf.**
-dontnote com.google.protobuf.**

# JNA and dynamic access
-dontnote com.sun.jna.**
-dontnote uk.co.caprica.vlcj.**
-dontwarn uk.co.caprica.vlcj.**

# Skiko/Compose Desktop
-dontwarn com.jetbrains.SharedTextures
-dontwarn org.jetbrains.skiko.swing.JbrSharedTexturesAdapter

# Rhino/Mozilla JavaScript
-dontwarn org.mozilla.javascript.**
-dontnote org.mozilla.javascript.**

# JCodec media processing
-keep class org.jcodec.** { *; }

# NewPipe Extractor and dependencies
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.jsoup.** { *; }

# General dynamic access notes (optional but cleans up logs)
-dontnote **
