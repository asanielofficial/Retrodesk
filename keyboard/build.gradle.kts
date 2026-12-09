plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.retrodesk.keyboard"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.retrodesk.keyboard"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.1"
    }
    // Same fixed key as the launcher: updates install over each other, and the keyboard can
    // prove to RetroDesk (and the other way round) that it is signed by the same hand.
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
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
}
