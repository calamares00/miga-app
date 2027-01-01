package org.calamares.miga

import org.calamares.miga.data.local.AppAssets
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private class Texts(val strings: List<String>, val plurals: List<Map<String, String>>)

/** The app's language and texts on iPhone: those of the phone, from the app bundle. */
object AppLocale : TextSource {
    override val language: String = if (systemLanguage() == "es") "es" else "en"
    private val texts = Json.decodeFromString(Texts.serializer(), AppAssets.read("strings-$language.json")!!)

    override fun text(id: TextId, args: Array<out Any?>): String =
        texts.strings[id.index].let { if (args.isEmpty()) it else formatText(it, args.toList()) }

    override fun plural(id: PluralId, count: Int, args: Array<out Any?>): String {
        val forms = texts.plurals[id.index]
        return formatText(forms[if (count == 1) "one" else "other"] ?: forms.getValue("other"), args.toList())
    }
}
