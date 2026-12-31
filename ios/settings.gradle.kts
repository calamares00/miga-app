// The iPhone app, for now a proof apart from the Android build: nothing here is part of
// ../settings.gradle.kts, so the Android app builds exactly as before. See README.md.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
    // The Android app's versions, so both compile against the same libraries.
    versionCatalogs {
        create("libs") { from(files("../gradle/libs.versions.toml")) }
    }
}

rootProject.name = "MigaIos"
include(":shared")
