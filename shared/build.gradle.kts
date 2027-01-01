/**
 * Code shared by the Android app and the iPhone one: no Android and no Java classes in commonMain.
 * It moves here from app/ step by step, keeping its packages, so the app's code does not change.
 */
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

apply(from = "../gradle/texts.gradle.kts")
val convertTexts = tasks.named("convertTexts")

val forIphone = providers.gradleProperty("miga.ios").orNull == "true"

kotlin {
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }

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
        androidResources.enable = true
        withHostTest {}
    }

    // Only when asked for (-Pmiga.ios=true): with them Gradle downloads the Kotlin/Native compiler,
    // which the Android builds (Play, GitHub, F-Droid) have no use for.
    if (forIphone) {
        iosArm64()
        iosSimulatorArm64()
        // Apple's own SQLite comes without the extensions Room asks for.
        sourceSets.iosMain.dependencies { implementation(libs.shared.compose.resources) }
        // Only the icons in use: linking the whole library takes ten minutes. The app is not built
        // with this property, or it would have them twice.
        apply(from = "../gradle/icons.gradle.kts")
        sourceSets.commonMain {
            kotlin.srcDir(tasks.named("copyIcons").map { layout.buildDirectory.dir("icons").get() })
            dependencies { implementation(libs.shared.compose.icons.core) }
        }
        sourceSets.iosTest.dependencies { implementation(libs.sqlite.bundled) }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(convertTexts.map { layout.buildDirectory.dir("texts/common").get() })
            dependencies {
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
                api(libs.kotlinx.datetime)
                api(libs.room.runtime)
                api(libs.datastore.preferences.core)
                api(libs.okio)
                implementation(libs.shared.compose.ui)
                implementation(libs.shared.compose.foundation)
                implementation(libs.shared.compose.material3)
                if (!forIphone) implementation(libs.shared.compose.icons)
                implementation(libs.shared.lifecycle.compose)
                implementation(libs.shared.lifecycle.viewmodel)
                implementation(libs.shared.navigation)
                implementation(libs.shared.coil.compose)
                implementation(libs.shared.coil.network)
            }
        }
        androidMain {
            kotlin.srcDir(convertTexts.map { layout.buildDirectory.dir("texts/android").get() })
            dependencies {
                implementation(libs.androidx.annotation)
                implementation(libs.activity.compose)
                // api: the app's activity has to be a FragmentActivity for it.
                api(libs.biometric)
                implementation(libs.exifinterface)
                implementation(libs.zxing.core)
                implementation(libs.zxing.embedded)
            }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

// Why a test failed, also in the log of CI.
tasks.withType<AbstractTestTask>().configureEach {
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

/**
 * Room's Gradle plugin exports the schema of every database version to schemas/ (committed): CI
 * checks they are, and the migration tests open old versions from them. Unlike the plain
 * room.schemaLocation KSP option, it writes per variant and copies afterwards, so building debug
 * and release together no longer races on the same file.
 */
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    // One per target: kspAndroid, kspIosArm64...
    kotlin.targets.configureEach {
        if (name != "metadata") add("ksp" + name.replaceFirstChar { it.uppercase() }, libs.room.compiler)
    }
}
