package org.calamares.miga

import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.calamares.miga.compat.formatText
import platform.Foundation.NSBundle
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile

@Serializable
private class Texts(val strings: List<String>, val plurals: List<Map<String, String>>)

/** The app's texts on iPhone: same calls as Android's L10n, in the language of the phone. */
object L10n {
    private val spanish = Locale.getDefault().language == "es"
    private val locale = Locale.forLanguageTag(if (spanish) "es" else "en")
    private val texts = Json.decodeFromString(Texts.serializer(), appFile("strings-${if (spanish) "es" else "en"}.json")!!)

    fun locale(): Locale = locale

    fun str(id: Int, vararg args: Any?): String =
        texts.strings[id].let { if (args.isEmpty()) it else formatText(it, args.toList()) }

    fun plural(id: Int, count: Int, vararg args: Any?): String {
        val forms = texts.plurals[id]
        val form = forms[if (count == 1) "one" else "other"] ?: forms.getValue("other")
        return formatText(form, if (args.isEmpty()) listOf(count) else args.toList())
    }
}

/** Folder of the app bundle with what build/bundle/content holds. */
internal val bundleFolder: String get() = NSBundle.mainBundle.resourcePath + "/content"

/** Text of a file taken from the Android app (texts, icons, tips); null when missing. */
fun appFile(path: String): String? = readText("$bundleFolder/app/$path")

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
internal fun readText(path: String): String? = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)
