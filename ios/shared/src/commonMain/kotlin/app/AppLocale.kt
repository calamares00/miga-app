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

/** The app's language and texts on iPhone: those of the phone, from the app bundle. */
object AppLocale : TextSource {
    private val spanish = Locale.getDefault().language == "es"
    private val locale = Locale.forLanguageTag(if (spanish) "es" else "en")
    private val texts = Json.decodeFromString(Texts.serializer(), appFile("strings-${if (spanish) "es" else "en"}.json")!!)

    fun locale(): Locale = locale

    override val language: String get() = locale.language

    override fun text(id: TextId, args: Array<out Any?>): String =
        texts.strings[id.index].let { if (args.isEmpty()) it else formatText(it, args.toList()) }

    override fun plural(id: PluralId, count: Int, args: Array<out Any?>): String {
        val forms = texts.plurals[id.index]
        return formatText(forms[if (count == 1) "one" else "other"] ?: forms.getValue("other"), args.toList())
    }
}

/** Folder of the app bundle with what build/bundle/content holds. */
internal val bundleFolder: String get() = NSBundle.mainBundle.resourcePath + "/content"

/** Text of a file taken from the Android app (texts, icons, tips); null when missing. */
fun appFile(path: String): String? = readText("$bundleFolder/app/$path")

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
internal fun readText(path: String): String? = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)
