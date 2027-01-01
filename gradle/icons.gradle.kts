import java.util.zip.ZipFile

/**
 * The Material icons the app uses, from the sources of material-icons-extended. The library itself
 * has thousands, and Kotlin compiles all of them for iPhone: over 25 minutes on GitHub's Macs. Applied by ios/ and,
 * when it builds for iPhone, by shared/.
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
    sources.from(rootDir.resolve(if (rootDir.name == "ios") "../shared/src" else "shared/src"), layout.projectDirectory.dir("src"))
    output = layout.buildDirectory.dir("icons")
}

dependencies.add("iconSources", "org.jetbrains.compose.material:material-icons-extended:1.7.3:sources@jar")
