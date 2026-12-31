import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import java.util.zip.ZipFile

plugins {
    kotlin("multiplatform")
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

val androidMain = rootDir.resolve("../app/src/main")

/**
 * Copies the Android app's own sources into the build, so the iPhone app runs the same code without
 * a second copy in the repository. Three files bring in only a part, because the rest of the file
 * needs Android: the recipe page's content, its analysis states and the book cards.
 */
abstract class CopyAppSources : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: DirectoryProperty

    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val list: RegularFileProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun copy() {
        val from = sources.get().asFile
        val to = output.get().asFile.apply { deleteRecursively() }
        // The compat package has what the JVM gives without an import (Math, Character...).
        fun write(path: String, text: String) = to.resolve(path).apply { parentFile.mkdirs() }
            .writeText(text.replaceFirst(Regex("(?m)^package .*$"), "$0\nimport kotlin.concurrent.Volatile\nimport org.calamares.miga.compat.*"))

        list.get().asFile.readLines().filter { it.isNotBlank() && !it.startsWith("#") }
            .forEach { write(it, from.resolve(it).readText()) }

        // Room creates the database through this object outside Android (there is no reflection).
        val database = from.resolve("data/local/AppDatabase.kt").readText()
        write(
            "data/local/AppDatabase.kt",
            database.replaceOnce("@Database(", "@androidx.room.ConstructedBy(AppDatabaseConstructor::class)\n@Database(") +
                "\n@Suppress(\"KotlinNoActualForExpect\")\n" +
                "expect object AppDatabaseConstructor : androidx.room.RoomDatabaseConstructor<AppDatabase> {\n" +
                "    override fun initialize(): AppDatabase\n}\n"
        )
        write("ui/books/RecipeBookCards.kt", part(from.resolve("ui/books/RecipeBookCards.kt").readText(), "/** Pin shown on the cover"))
        write(
            "ui/detail/RecipeDetailScreen.kt",
            part(from.resolve("ui/detail/RecipeDetailScreen.kt").readText(), "internal val HEADER_HEIGHT")
                .replaceOnce("private fun RecipeDetailContent(", "internal fun RecipeDetailContent(")
                .replaceOnce("private class ReadOnlyInfo(", "internal class ReadOnlyInfo(")
        )
        write(
            "ui/detail/RecipeDetailViewModel.kt",
            part(from.resolve("ui/detail/RecipeDetailViewModel.kt").readText(), "sealed interface HealthState", "/**\n * State of the \"substitute")
        )
    }

    private fun String.replaceOnce(old: String, new: String): String {
        check(split(old).size == 2) { "Expected once in the app's sources: $old" }
        return replace(old, new)
    }

    /** [text] from [start] to [end], with the imports that part uses. */
    private fun part(text: String, start: String, end: String? = null): String {
        val from = text.indexOf(start)
        val to = if (end == null) text.length else text.indexOf(end, from)
        check(from >= 0 && to > from) { "Not found in the app's sources: $start" }
        val body = text.substring(from, to)
        val words = Regex("\\w+").findAll(body).map { it.value }.toSet() + setOf("getValue", "setValue")
        val lines = text.lines()
        val imports = lines.filter { it.startsWith("import ") && it.substringAfterLast('.') in words }
        return (listOf(lines.first { it.startsWith("package ") }, "") + imports + "").joinToString("\n") + body
    }
}

/**
 * The app's strings.xml for iPhone: an R with the same names, so the shared code reads its texts
 * with L10n.str(R.string...) as on Android, and one JSON per language for the app bundle.
 */
abstract class ConvertResources : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val resources: DirectoryProperty

    @get:OutputDirectory
    abstract val code: DirectoryProperty

    @get:OutputDirectory
    abstract val bundle: DirectoryProperty

    @TaskAction
    fun convert() {
        val res = resources.get().asFile
        val english = read(res.resolve("values/strings.xml"))
        val spanish = read(res.resolve("values-es/strings.xml"))
        val strings = english.first.keys.sorted()
        val plurals = english.second.keys.sorted()
        val out = bundle.get().asFile.apply { deleteRecursively(); mkdirs() }
        mapOf("en" to english, "es" to spanish).forEach { (language, texts) ->
            out.resolve("strings-$language.json").writeText(
                groovy.json.JsonOutput.toJson(
                    mapOf(
                        "strings" to strings.map { texts.first[it] ?: english.first.getValue(it) },
                        "plurals" to plurals.map { texts.second[it] ?: english.second.getValue(it) }
                    )
                )
            )
        }
        val drawables = res.resolve("drawable").listFiles { file -> file.name.startsWith("ic_allergen_") }!!.sortedBy { it.name }
        drawables.forEach { it.copyTo(out.resolve("drawable/${it.name}")) }

        fun ids(names: List<String>) = names.withIndex().joinToString("\n") { (index, name) -> "        const val ${name.replace('.', '_')} = $index" }
        code.get().asFile.apply { deleteRecursively(); mkdirs() }.resolve("R.kt").writeText(
            "package org.calamares.miga\n\n/** Generated from the Android app's resources. */\nobject R {\n" +
                "    object string {\n${ids(strings)}\n    }\n    object plurals {\n${ids(plurals)}\n    }\n" +
                "    object drawable {\n${ids(drawables.map { it.nameWithoutExtension })}\n        val names = listOf(" +
                drawables.joinToString { "\"${it.nameWithoutExtension}\"" } + ")\n    }\n}\n"
        )
    }

    private fun read(file: File): Pair<Map<String, String>, Map<String, Map<String, String>>> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val items = (0 until root.childNodes.length).map { root.childNodes.item(it) }.filterIsInstance<Element>()
        val strings = items.filter { it.tagName == "string" }.associate { it.getAttribute("name") to text(it.textContent) }
        val plurals = items.filter { it.tagName == "plurals" }.associate { plural ->
            val forms = plural.getElementsByTagName("item")
            plural.getAttribute("name") to (0 until forms.length).map { forms.item(it) as Element }
                .associate { it.getAttribute("quantity") to text(it.textContent) }
        }
        return strings to plurals
    }

    /** Android's escapes: "..." keeps the spaces inside, outside they collapse; \n, \', \u00a0... */
    private fun text(raw: String): String {
        val out = StringBuilder()
        var quoted = false
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            when {
                c == '\\' && i + 1 < raw.length -> {
                    i++
                    when (raw[i]) {
                        'n' -> out.append('\n')
                        't' -> out.append('\t')
                        'u' -> { out.append(raw.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }
                        else -> out.append(raw[i])
                    }
                }
                c == '"' -> quoted = !quoted
                c.isWhitespace() && !quoted -> if (out.isNotEmpty() && out.last() != ' ') out.append(' ')
                else -> out.append(c)
            }
            i++
        }
        return if ('"' in raw) out.toString() else out.toString().trim()
    }
}

val copyAppSources = tasks.register<CopyAppSources>("copyAppSources") {
    sources = androidMain.resolve("java/org/calamares/miga")
    list = layout.projectDirectory.file("app-sources.txt")
    output = layout.buildDirectory.dir("app-sources")
}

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
    sources.from(copyAppSources, layout.projectDirectory.dir("src"))
    output = layout.buildDirectory.dir("icons")
}

/** Texts and icons for the app bundle: Xcode copies build/bundle/content (see iosApp). */
val convertResources = tasks.register<ConvertResources>("convertResources") {
    resources = androidMain.resolve("res")
    code = layout.buildDirectory.dir("app-resources")
    bundle = layout.buildDirectory.dir("bundle/content/app")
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
        commonMain {
            // What the Android app already shares (see ../../shared).
            kotlin.srcDir(rootDir.resolve("../shared/src/commonMain/kotlin"))
            kotlin.srcDir(copyAppSources)
            kotlin.srcDir(copyIcons)
            kotlin.srcDir(convertResources.flatMap { it.code })
            dependencies {
                implementation("org.jetbrains.compose.ui:ui:1.13.0")
                implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
                implementation("org.jetbrains.compose.material3:material3:1.13.0")
                implementation("org.jetbrains.compose.components:components-resources:1.13.0")
                // The last version published. The rest of the icons come from copyIcons.
                implementation("org.jetbrains.compose.material:material-icons-core:1.7.3")
                implementation("org.jetbrains.androidx.navigation:navigation-compose:2.10.0")
                implementation("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
                implementation("androidx.annotation:annotation:1.10.0")
                implementation(libs.room.runtime)
                implementation("androidx.sqlite:sqlite-bundled:2.6.2")
                // Not the version catalogue's 3.7.0: built with Kotlin 2.5, which 2.4 cannot link on iPhone.
                implementation("io.coil-kt.coil3:coil-compose:3.6.3")
                implementation(libs.kotlinx.serialization.json)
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
