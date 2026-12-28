plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.retrodesk.plugin.recorder"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.retrodesk.plugin.recorder"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }
    signingConfigs {
        create("retrodesk") {
            storeFile = file("../app/retrodesk.keystore")
            storePassword = "retrodesk"
            keyAlias = "retrodesk"
            keyPassword = "retrodesk"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("retrodesk") }
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("retrodesk") }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    // Everything below is provided by RetroDesk at run time (it loads this APK's code into its own process),
    // so none of it is packaged here.
    compileOnly(project(":sdk"))
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    compileOnly(composeBom)
    compileOnly("androidx.compose.ui:ui")
    compileOnly("androidx.compose.foundation:foundation")
    compileOnly("androidx.compose.animation:animation-core")
    compileOnly("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
}
