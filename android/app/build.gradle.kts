plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

room {
    schemaDirectory("$projectDir/schemas")
}

android {
    namespace = "ao.ceramica.ocorrencias"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        targetSdk = 37
        // The speech models run on 64-bit ARM phones only; that is every phone the factory uses.
        ndk { abiFilters += "arm64-v8a" }
    }

    // Neither upload key is in the repo (it is public): FAMILY_UPLOAD_* and LOGBOOK_UPLOAD_* in
    // ~/.gradle/gradle.properties, backed up in Bitwarden (docs/release.md). Without them a release build is unsigned.
    fun upload(name: String, prefix: String) = providers.gradleProperty("${prefix}_STORE_FILE").orNull?.let { path ->
        signingConfigs.create(name) {
            storeFile = file(path)
            storePassword = providers.gradleProperty("${prefix}_STORE_PASSWORD").get()
            keyAlias = providers.gradleProperty("${prefix}_KEY_ALIAS").get()
            keyPassword = providers.gradleProperty("${prefix}_KEY_PASSWORD").get()
        }
    }
    val familySigning = upload("upload", "FAMILY_UPLOAD")
    val publicSigning = upload("logbookUpload", "LOGBOOK_UPLOAD")

    // Two apps from one codebase (docs/public-app.md): family shares Paulo's factory log through the server
    // on fxtt-vps; public is the free Play app, standalone on the phone, with no server code at all.
    flavorDimensions += "edition"
    productFlavors {
        create("family") {
            dimension = "edition"
            applicationId = "ao.ceramica.ocorrencias"
            versionCode = 9
            versionName = "0.7.0"
            signingConfig = familySigning
            // Paulo's factory speaks Portuguese whatever the phone's language (L10n.wrap).
            buildConfigField("String", "FORCED_LANGUAGE", "\"pt\"")
            buildConfigField("String", "API_URL", "\"https://ocorrencias-api.caprover.carlosoliveira.me\"")
        }
        create("public") {
            dimension = "edition"
            applicationId = "me.carlosoliveira.logbook"
            versionCode = 2
            versionName = "1.0.1"
            signingConfig = publicSigning
            // Follows the phone: Portuguese for pt-*, English for everything else.
            buildConfigField("String", "FORCED_LANGUAGE", "\"\"")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Bytecode for Java 17 from whatever JDK runs the build (F-Droid's buildserver has only JDK 21).
    kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.exifinterface)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    testImplementation(libs.junit)
    // F-Droid builds sherpa-onnx from source into app/libs (docs/distribution.md); everyone else uses the release AAR.
    val sherpaFromSource = file("libs/sherpa-onnx.aar")
    if (sherpaFromSource.exists()) implementation(files(sherpaFromSource))
    else implementation(variantOf(libs.sherpa.onnx) { artifactType("aar") })
    implementation(libs.litertlm.android)
    "familyImplementation"(libs.sentry.android)
    "familyImplementation"(libs.play.app.update)
}
