package org.calamares.miga.data.search

import org.calamares.miga.data.model.RecipeFaq
import org.calamares.miga.data.model.RecipeTip

/**
 * What a recipe page gives outside its recipe: its tips ("Consejos y trucos"), its frequently
 * asked questions and the recipe card's notes. schema.org has no field for them, so a recipe read
 * from it would lose how to keep, freeze or bake the dish instead of frying it.
 *
 * Each section runs from its heading to the next heading at its level or above. In a questions
 * section a smaller heading is a question and the text after it its answer; in a tips section each
 * item is a tip, titled by its leading bold text ("**No calientes el aceite en exceso:** así…") or a
 * smaller heading. Lines that only ask to share the recipe on social media go.
 */
object RecipePageTips {

    data class PageTips(val tips: List<RecipeTip>, val faq: List<RecipeFaq>, val notes: String) {
        val isEmpty: Boolean get() = tips.isEmpty() && faq.isEmpty() && notes.isBlank()
    }

    private enum class Kind { TIPS, FAQ, NOTES }

    private val HIDDEN = Regex("""(?is)<(script|style|noscript|template)\b.*?</\1>""")
    private val ELEMENT = Regex("""(?is)<(h[2-5])\b[^>]*>(.*?)</\1>|<(p|li)\b[^>]*>(.*?)</\3>""")
    private val FAQ_TITLE = Regex("""(?i)preguntas frecuentes|\bfaqs?\b|frequently asked|dudas frecuentes""")
    private val TIPS_TITLE = Regex("""(?i)\b(consejos?|trucos?|tips?|tricks?)\b""")
    private val NOTES_TITLE = Regex("""(?i)^\s*(notas?|notes?)\b""")
    private val LEADING_BOLD = Regex("""(?is)^\s*<(strong|b)\b[^>]*>(.*?)</\1>""")
    private val SOCIAL = Regex("""(?i)instagram|facebook|pinterest|tiktok|youtube|twitter|etiqu[ée]tame|tag me|suscr[íi]be|subscribe""")
    private const val MAX_TITLE = 120
    private const val MAX_ITEMS = 12
    private const val MAX_TEXT = 600
    private const val MAX_NOTES = 1_500

    fun read(html: String, skip: String = ""): PageTips {
        val tips = mutableListOf<RecipeTip>()
        val faq = mutableListOf<RecipeFaq>()
        val notes = mutableListOf<String>()
        var kind: Kind? = null
        var level = 0
        // The open question, or the title of a tip given by a smaller heading, and its text so far.
        var title: String? = null
        val text = StringBuilder()

        fun flush() {
            val heading = title
            if (heading != null) {
                val body = text.toString().trim().take(MAX_TEXT)
                when (kind) {
                    Kind.FAQ -> if (body.isNotEmpty() && faq.size < MAX_ITEMS) faq += RecipeFaq(heading, body)
                    Kind.TIPS -> if (tips.size < MAX_ITEMS) tips += RecipeTip(heading, body)
                    else -> {}
                }
            }
            title = null
            text.clear()
        }

        ELEMENT.findAll(html.replace(HIDDEN, " ")).forEach { match ->
            if (match.groups[1] != null) {
                val headingLevel = match.groupValues[1][1].digitToInt()
                val heading = clean(match.groupValues[2])
                flush()
                if (kind != null && headingLevel > level) {
                    title = heading.takeIf { it.isNotEmpty() && kind != Kind.NOTES }
                } else {
                    kind = when {
                        heading.length > MAX_TITLE -> null
                        FAQ_TITLE.containsMatchIn(heading) -> Kind.FAQ
                        TIPS_TITLE.containsMatchIn(heading) -> Kind.TIPS
                        NOTES_TITLE.containsMatchIn(heading) -> Kind.NOTES
                        else -> null
                    }
                    level = headingLevel
                }
                return@forEach
            }
            val section = kind ?: return@forEach
            val raw = match.groupValues[4]
            val line = clean(raw)
            if (line.isEmpty() || SOCIAL.containsMatchIn(line) || line == skip.trim()) return@forEach
            when {
                title != null -> text.append(if (text.isEmpty()) "" else " ").append(line)
                section == Kind.NOTES -> if (notes.sumOf { it.length } + line.length <= MAX_NOTES && line !in notes) notes += line
                section == Kind.TIPS -> if (tips.size < MAX_ITEMS) tips += tipOf(raw, line)
                // A question section without question headings: each line on its own, as a tip.
                else -> if (tips.size < MAX_ITEMS) tips += tipOf(raw, line)
            }
        }
        flush()
        return PageTips(tips.distinct(), faq.distinct(), notes.joinToString("\n"))
    }

    /** A tip from one item: its leading bold text is the title; otherwise its first sentence. */
    private fun tipOf(raw: String, line: String): RecipeTip {
        LEADING_BOLD.find(raw)?.let { bold ->
            val heading = clean(bold.groupValues[2]).trimEnd(':', '.', ' ').trim()
            val body = clean(raw.substring(bold.range.last + 1)).trimStart(':', '.', ' ').trim()
            if (heading.isNotEmpty() && body.isNotEmpty() && heading.length <= MAX_TITLE) {
                return RecipeTip(heading, body.replaceFirstChar { it.uppercase() }.take(MAX_TEXT))
            }
        }
        val end = Regex("""[.!?](\s|$)""").find(line)?.range?.first
        return if (end != null && end + 1 < line.length && end <= MAX_TITLE) {
            RecipeTip(line.substring(0, end + 1).trim(), line.substring(end + 1).trim().take(MAX_TEXT))
        } else {
            RecipeTip(line.take(MAX_TEXT))
        }
    }

    private fun clean(raw: String): String =
        RecipeUrlFetcher.decodeEntities(raw.replace(Regex("(?is)<[^>]+>"), " ")).replace(Regex("\\s+"), " ")
            .replace(Regex(" ([,.;:!?)])"), "$1").trim()
}
