import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The version comes from the release tag (-Psongsgate.version=1.2.3). versionCode must grow with
// every release for Android to install it as an update: 1.2.3 becomes 10203.
val appVersion = (findProperty("songsgate.version") as String?)?.removePrefix("v") ?: "0.2.1"
val appVersionCode = appVersion.split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    .let { (it + listOf(0, 0, 0)).take(3) }
    .let { (major, minor, patch) -> major * 10000 + minor * 100 + patch }

// Release signing key: android/signing/keystore.properties on this PC (not in git), or the
// SONGSGATE_KEYSTORE* environment variables in CI. Without either, release builds use the debug key.
val signingProps = Properties().apply {
    rootProject.file("signing/keystore.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
val keystoreFile: File? = signingProps.getProperty("storeFile")?.let { rootProject.file("signing/$it") }
    ?: System.getenv("SONGSGATE_KEYSTORE")?.let { file(it) }
fun signingValue(prop: String, env: String): String? = signingProps.getProperty(prop) ?: System.getenv(env)

android {
    namespace = "com.songsgate.player"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.songsgate.player"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
        // Phones (arm64) and the emulator (x86_64). yt-dlp's bundled Python is per ABI.
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }

    signingConfigs {
        if (keystoreFile?.isFile == true) {
            create("release") {
                storeFile = keystoreFile
                storePassword = signingValue("storePassword", "SONGSGATE_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "SONGSGATE_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "SONGSGATE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // The same key must sign every release, or Android refuses to update the installed app.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    // youtubedl-android runs Python from the native library folder, so it must be extracted.
    packaging { jniLibs { useLegacyPackaging = true } }

    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.00")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-process:2.9.4")
    implementation("androidx.work:work-runtime-ktx:2.10.5")

    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-session:1.8.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}
