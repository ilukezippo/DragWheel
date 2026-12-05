# Compose, Coil and AndroidX ship their own rules.

# PDFBox for Android reads fonts and resources by name
-keep class com.tom_roush.** { *; }
-dontwarn com.tom_roush.**
-dontwarn org.bouncycastle.**
-dontwarn com.gemalto.jp2.**

# jaudiotagger: the picture (artwork) code uses desktop Java classes we never call
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**
-keep class org.jaudiotagger.** { *; }

# FFmpegKit calls back into Java from its native code
-keep class com.arthenica.ffmpegkit.** { *; }
-keep class com.arthenica.smartexception.** { *; }
