plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val releaseStore = System.getenv("DOCSPLUS_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }

android {
    namespace = "io.github.patschgoo.docsplus"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.patschgoo.docsplus"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("DOCSPLUS_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("DOCSPLUS_VERSION_NAME") ?: "1.0.0"
        buildConfigField("String", "UPDATE_REPO", "\"patschgoo/Docs-\"")
        // Real phones are 64-bit ARM; leaving out 32-bit ARM and x86 (emulators) saves ~140 MB.
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        // A fixed key in the repo so every build (and every update) has the same signature.
        // Set the DOCSPLUS_KEYSTORE* secrets in GitHub to sign releases with a private key instead.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (releaseStore != null) {
            create("release") {
                storeFile = releaseStore
                storePassword = System.getenv("DOCSPLUS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("DOCSPLUS_KEY_ALIAS")
                keyPassword = System.getenv("DOCSPLUS_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (releaseStore != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    splits {
        abi {
            isEnable = false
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
        buildConfig = true
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "**/*.kotlin_builtins", "**/*.kotlin_module", "META-INF/*.version", "META-INF/**/*.version", "DebugProbesKt.bin", "kotlin-tooling-metadata.json")
        // Compress native libraries in the APK (they get unpacked on install).
        jniLibs.useLegacyPackaging = true
        // The small OpenCV from tools/opencv/build.sh replaces the full one and needs no separate C++ library.
        if (file("src/main/jniLibs/arm64-v8a/libopencv_java4.so").exists()) {
            jniLibs.pickFirsts += "**/libopencv_java4.so"
            jniLibs.excludes += "**/libc++_shared.so"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.06.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.navigation:navigation-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.documentfile:documentfile:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.10.2")
    implementation("androidx.exifinterface:exifinterface:1.4.1")

    val camerax = "1.4.2"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("org.opencv:opencv:4.10.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
}
