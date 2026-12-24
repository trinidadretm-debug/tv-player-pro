# Readable crash reports; the app is open, so there is nothing to hide
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# FFmpeg audio decoder: created by reflection and called from native code
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-dontwarn org.checkerframework.**
