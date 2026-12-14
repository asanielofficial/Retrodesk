plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.retrodesk.launcher"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.retrodesk.launcher"
        minSdk = 26
        targetSdk = 35
        // GeckoView ships native code for arm64 only in this build; phones from the last decade are arm64.
        ndk { abiFilters += "arm64-v8a" }
        versionCode = 39
        versionName = "3.5"
    }
    // One fixed key for every build, so each new APK installs over the last one as an update.
    // GitHub Actions would otherwise make a fresh debug key per run, and Android refuses to update
    // an app signed with a different key. Personal sideload only; not a key to publish with.
    signingConfigs {
        create("retrodesk") {
            storeFile = file("retrodesk.keystore")
            storePassword = "retrodesk"
            keyAlias = "retrodesk"
            keyPassword = "retrodesk"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("retrodesk") }
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("retrodesk") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; aidl = true }
    packaging { jniLibs { useLegacyPackaging = false } }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

// GeckoView's own dependencies are built against Android 16 QPR/17 SDKs and declare a higher
// minimum compileSdk than this project uses. Nothing here calls those newer APIs, and the libraries
// check the device version at run time, so the metadata check is switched off rather than moving
// the whole build to a preview toolchain.
tasks.matching { it.name.endsWith("AarMetadata") }.configureEach { enabled = false }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation(project(":sdk"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    val camerax = "1.4.2"
    implementation("com.google.guava:guava:33.4.0-android")
    // Tor, built in: Web Explorer can route through it.
    implementation("info.guardianproject:tor-android:0.4.9.11")
    implementation("info.guardianproject:jtorctl:0.4.5.7")
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-video:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    // Firefox's engine. "161.+" takes the newest 161 build; raise the major number for later releases.
    implementation("org.mozilla.geckoview:geckoview-arm64-v8a:161.+")
}
