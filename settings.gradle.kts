// =============================================================================
// SYNWAVE - settings.gradle.kts
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "SYNWAVE-WATCH-ANDROID"
// The Wear OS app needs the Android SDK, so it is part of the build only with -PsynwaveWear; the Kotlin core needs only a JDK.
if (providers.gradleProperty("synwaveWear").isPresent) include(":wear")
