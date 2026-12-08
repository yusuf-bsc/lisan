import java.util.Properties

plugins {
    kotlin("android")
    kotlin("plugin.compose")
    id("com.android.application")
}

android {
    namespace = "app.lisan.android"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.lisan"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        ndk { abiFilters += "arm64-v8a" } // 64-bit ARM phones only; drops armeabi-v7a and emulator ABIs
        manifestPlaceholders["appLabel"] = "Lisan"
    }
    // keystore and passwords live outside the repo (~/.lisan/signing.properties); without it the release APK is unsigned
    val signing = File(System.getProperty("user.home"), ".lisan/signing.properties")
    if (signing.exists()) signingConfigs.create("release") {
        val p = Properties().apply { signing.inputStream().use { load(it) } }
        storeFile = File(p.getProperty("storeFile")); storePassword = p.getProperty("storePassword")
        keyAlias = p.getProperty("keyAlias"); keyPassword = p.getProperty("keyPassword")
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug"; manifestPlaceholders["appLabel"] = "Lisan Debug" } // told apart on the phone: only it keeps session logs + audio
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }
    androidResources { noCompress += listOf("onnx", "ogg", "bin") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":shared"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-splashscreen:1.0.1") // Android 12 splash, also shown on older Android
}
