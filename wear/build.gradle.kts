// =============================================================================
// SYNWAVE - wear/build.gradle.kts
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "es.electrohobby3d.synwave.watch"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        // The same identifier as the phone app, so that the two can talk to each other.
        applicationId = "es.electrohobby3d.synwave"
        minSdk = 30
        targetSdk = 36
        versionCode = 2
        versionName = "0.0.2"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

dependencies {
    implementation(project(":"))
    // The Data Layer of Wear OS, to receive the session of the phone.
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    // The checks of the alarms with the application closed, and the number on the watch face.
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.wear.watchface:watchface-complications-data-source-ktx:1.3.0")
    implementation("androidx.wear.compose:compose-foundation:1.5.0")
    implementation("androidx.wear.compose:compose-material3:1.5.0")
}
