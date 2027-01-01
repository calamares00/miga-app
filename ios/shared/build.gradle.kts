plugins {
    kotlin("multiplatform")
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

/** The code both apps share. Compiled here too, because this is a build of its own (see README). */
val sharedCode = rootDir.resolve("../shared/src/commonMain/kotlin")

// The Material icons the app uses, without compiling the thousands of the library.
apply(from = "../../gradle/icons.gradle.kts")
val copyIcons = tasks.named("copyIcons")

// Writes the texts and icons for the app bundle too: Xcode copies build/bundle/content (see iosApp).
apply(from = "../../gradle/texts.gradle.kts")
val convertTexts = tasks.named("convertTexts")

/** The version of the Android app, for Xcode (see iosApp/Version.xcconfig). */
val writeVersion = tasks.register("writeVersion") {
    val source = rootDir.resolve("../app/build.gradle.kts")
    val target = layout.buildDirectory.file("Version.xcconfig")
    inputs.file(source)
    outputs.file(target)
    doLast {
        val text = source.readText()
        fun value(pattern: String) = Regex(pattern).find(text)?.groupValues?.get(1) ?: error("No $pattern in $source")
        val name = value("""versionName\s*=\s*"([^"]+)"""")
        val code = value("""versionCode\s*=\s*(\d+)""")
        target.get().asFile.writeText("MARKETING_VERSION = $name\nCURRENT_PROJECT_VERSION = $code\n")
    }
}

/** Everything the app bundle takes from here: the texts and icons, and the documents, tips and release notes of the Android app. */
tasks.register<Sync>("bundleContent") {
    dependsOn(convertTexts, writeVersion)
    from(rootDir.resolve("../app/src/main/assets"))
    into(layout.buildDirectory.dir("bundle/content/assets"))
}

kotlin {
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    sourceSets {
        iosMain { kotlin.srcDir(rootDir.resolve("../shared/src/iosMain/kotlin")) }
        commonMain {
            kotlin.srcDir(sharedCode)
            kotlin.srcDir(copyIcons.map { layout.buildDirectory.dir("icons").get() })
            kotlin.srcDir(convertTexts.map { layout.buildDirectory.dir("texts/common").get() })
            dependencies {
                implementation(libs.shared.compose.ui)
                implementation(libs.shared.compose.foundation)
                implementation(libs.shared.compose.material3)
                implementation(libs.shared.compose.resources)
                // The last version published. The rest of the icons come from copyIcons.
                implementation(libs.shared.compose.icons.core)
                implementation(libs.shared.navigation)
                implementation(libs.shared.lifecycle.compose)
                implementation(libs.shared.lifecycle.viewmodel)
                implementation("androidx.annotation:annotation:1.10.0")
                implementation(libs.room.runtime)
                implementation(libs.datastore.preferences.core)
                implementation(libs.okio)
                implementation(libs.sqlite.bundled)
                implementation(libs.shared.coil.compose)
                implementation(libs.shared.coil.network)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.datetime)
            }
        }
    }
}

room {
    schemaDirectory("$projectDir/build/schemas")
}

dependencies {
    listOf("kspIosArm64", "kspIosSimulatorArm64").forEach { add(it, libs.room.compiler) }
}
