plugins {
    id("com.android.application")
}

android {
    namespace = "ao.ceramica.spike"
    compileSdk = 37

    defaultConfig {
        applicationId = "ao.ceramica.spike"
        minSdk = 31
        targetSdk = 37
        versionCode = 1
        versionName = "0.0.1"
        ndk { abiFilters += "arm64-v8a" }
    }

    buildTypes {
        // Debug-signed release build: the spike measures speed, so no debuggable runtime.
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin { jvmToolchain(17) }

    packaging { jniLibs { useLegacyPackaging = true } }
}

dependencies {
    // sherpa-onnx is not on Maven; scripts/fetch.ts downloads the release AAR into libs/.
    implementation(files("libs/sherpa-onnx-2.0.2.aar"))
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.19.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
}
