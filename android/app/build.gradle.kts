plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.vibelocal.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.vibelocal.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        // One committed debug keystore (android/debug.keystore) so every CI
        // run signs the debug APK with the SAME certificate: without this,
        // each GitHub runner generates a fresh debug key, and Android
        // refuses to install the new APK over the old one
        // (INSTALL_FAILED_UPDATE_INCOMPATIBLE). Debug-only credentials:
        // storePassword/keyPassword "android", alias "androiddebugkey".
        // NEVER use this keystore for a release build.
        // NOTE: there is no `debug { }` shorthand for signingConfigs in the
        // Kotlin DSL — the only `debug(...)` the compiler sees here is the
        // buildTypes one, so `debug { }` fails with "receiver type mismatch"
        // (CI run 48191934720). AGP pre-creates a "debug" signing config;
        // configure it with getByName. The keystore lives at
        // android/debug.keystore, one level up from this module dir.
        getByName("debug") {
            storeFile = file("../debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    // cargo-ndk drops the compiled libvibe_local_jni.so files here:
    //   cargo ndk -t arm64-v8a -t armeabi-v7a -o android/app/src/main/jniLibs build --release -p vibe-local-jni
    sourceSets["main"].jniLibs.srcDirs("src/main/jniLibs")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    // AndroidX only: Custom Tabs for Hugging Face links, SAF helper for USB OTG roots.
    implementation(libs.androidx.browser)
    implementation(libs.androidx.documentfile)

    debugImplementation(libs.androidx.compose.ui.tooling)
}