plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Signing for releases: a keystore kept out of the repo, given to the build through environment variables
// (GitHub secrets on the build server). Without them the APK is signed with the debug key.
val ksFile = System.getenv("DW_KEYSTORE")?.let { file(it) }

android {
    namespace = "io.github.ilukezippo.dragwheel"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.ilukezippo.dragwheel"
        minSdk = 28
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.1"
        ndk { abiFilters += listOf("arm64-v8a") }   // FFmpeg for 64-bit phones (every phone of the last years)
    }

    signingConfigs {
        if (ksFile != null && ksFile.exists()) {
            create("release") {
                storeFile = ksFile
                storePassword = System.getenv("DW_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("DW_KEY_ALIAS")
                keyPassword = System.getenv("DW_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    packaging { jniLibs { useLegacyPackaging = true } }   // FFmpeg's libraries compressed in the APK (much smaller download)
    testOptions { unitTests.isReturnDefaultValues = true; unitTests.isIncludeAndroidResources = true }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.11.1")
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")          // PDF pages, merge, split, text, signatures
    val media3 = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3")      // video & music player
    implementation("androidx.media3:media3-ui:$media3")
    implementation("androidx.media3:media3-transformer:$media3")    // trim, convert, compress, rotate videos & music
    implementation("androidx.media3:media3-effect:$media3")
    implementation("androidx.media3:media3-common:$media3")
    implementation("net.jthink:jaudiotagger:3.0.1")                 // music & video tags
    implementation("io.github.maitrungduc1410:ffmpeg-kit-full:9.0.2") // FFmpeg (LGPL): MKV, WEBM, GIF, MP3, WAV, FLAC…
    val camerax = "1.4.1"
    implementation("androidx.camera:camera-camera2:$camerax")        // QR scanner
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")       // reads QR codes and barcodes (on the phone, no internet)
    implementation("com.google.zxing:core:3.5.3")                    // makes QR codes
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    testImplementation("junit:junit:4.13.2")
}
