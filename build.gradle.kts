// =============================================================================
// SYNWAVE - build.gradle.kts
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
plugins {
    kotlin("jvm") version "2.5.0"
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}

group = "synwave.watch"
version = "0.0.2"

dependencies {
    // Android brings its own org.json; the tests run without Android.
    compileOnly("org.json:json:20250517")
    testImplementation("org.json:json:20250517")
    testImplementation(kotlin("test"))
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    // Each test is named in the log, so that their number can be read from a run.
    testLogging { events("passed", "skipped", "failed") }
}
