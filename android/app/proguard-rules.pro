# youtubedl-android maps yt-dlp's JSON with Jackson and loads native code by name.
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**
-dontwarn java.beans.**
-dontwarn org.w3c.dom.bootstrap.DOMImplementationRegistry
# It unpacks Python and ffmpeg with commons-compress, which creates its zip field classes by reflection.
-keep class org.apache.commons.compress.** { *; }
-dontwarn org.apache.commons.compress.**

# WorkManager creates its Room database by reflection.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
