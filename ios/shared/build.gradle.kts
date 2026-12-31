import java.util.zip.ZipFile

plugins {
    kotlin("multiplatform")
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

/** The code both apps share. Compiled here too, because this is a build of its own (see README). */
val sharedCode = rootDir.resolve("../shared/src/commonMain/kotlin")

/**
 * The Material icons the app uses, from the sources of material-icons-extended. The library itself
 * has thousands, and Kotlin compiles all of them for iPhone: over 25 minutes on GitHub's Macs.
 */
abstract class CopyIcons : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE)
    abstract val library: ConfigurableFileCollection

    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun copy() {
        val to = output.get().asFile.apply { deleteRecursively(); mkdirs() }
        val icon = Regex("(?m)^import (androidx\\.compose\\.material\\.icons\\.\\S+\\.\\w+)$")
        val used = sources.asFileTree.filter { it.extension == "kt" }.flatMap { icon.findAll(it.readText()).map { found -> found.groupValues[1] } }.toSet()
        ZipFile(library.singleFile).use { zip ->
            // Those not in this library are in material-icons-core.
            used.mapNotNull { zip.getEntry("commonMain/${it.replace('.', '/')}.kt") }.forEach { entry ->
                val file = to.resolve(entry.name.removePrefix("commonMain/")).apply { parentFile.mkdirs() }
                zip.getInputStream(entry).use { from -> file.outputStream().use(from::copyTo) }
            }
        }
    }
}

val iconSources = configurations.create("iconSources") { isTransitive = false }

val copyIcons = tasks.register<CopyIcons>("copyIcons") {
    library.from(iconSources)
    sources.from(sharedCode, layout.projectDirectory.dir("src"))
    output = layout.buildDirectory.dir("icons")
}

// Writes the texts and icons for the app bundle too: Xcode copies build/bundle/content (see iosApp).
apply(from = "../../gradle/texts.gradle.kts")
val convertTexts = tasks.named("convertTexts")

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
            kotlin.srcDir(copyIcons)
            kotlin.srcDir(convertTexts.map { layout.buildDirectory.dir("texts/common").get() })
            dependencies {
                implementation(libs.shared.compose.ui)
                implementation(libs.shared.compose.foundation)
                implementation(libs.shared.compose.material3)
                implementation(libs.shared.compose.resources)
                // The last version published. The rest of the icons come from copyIcons.
                implementation("org.jetbrains.compose.material:material-icons-core:1.7.3")
                implementation("org.jetbrains.androidx.navigation:navigation-compose:2.10.0")
                implementation(libs.shared.lifecycle.compose)
                implementation(libs.shared.lifecycle.viewmodel)
                implementation("androidx.annotation:annotation:1.10.0")
                implementation(libs.room.runtime)
                implementation(libs.datastore.preferences.core)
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
    iconSources("org.jetbrains.compose.material:material-icons-extended:1.7.3:sources@jar")
    listOf("kspIosArm64", "kspIosSimulatorArm64").forEach { add(it, libs.room.compiler) }
}
