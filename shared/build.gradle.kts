/**
 * Code shared by the Android app and the iPhone one: no Android and no Java classes in commonMain.
 * It moves here from app/ step by step, keeping its packages, so the app's code does not change.
 */
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    android {
        namespace = "org.calamares.miga.shared"
        compileSdk {
            version = release(37) {
                minorApiLevel = 2
            }
        }
        minSdk = 26
        compilerOptions {
            jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
        }
        withHostTest {}
    }

    // Only when asked for (-Pmiga.ios=true): with them Gradle downloads the Kotlin/Native compiler,
    // which the Android builds (Play, GitHub, F-Droid) have no use for.
    if (providers.gradleProperty("miga.ios").orNull == "true") {
        iosArm64()
        iosSimulatorArm64()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
