# Compose, Coil and AndroidX ship their own rules.

# PDFBox for Android reads fonts and resources by name
-keep class com.tom_roush.** { *; }
-dontwarn com.tom_roush.**
-dontwarn org.bouncycastle.**
-dontwarn com.gemalto.jp2.**
