package org.calamares.miga

import kotlin.jvm.JvmInline

/** A text of strings.xml: R.string.x. Not an Int, so it cannot reach an Android call that wants a resource id. */
@JvmInline
value class TextId(val index: Int)

/** A text with one form per amount: R.plurals.x. */
@JvmInline
value class PluralId(val index: Int)

/** An icon both apps have: R.drawable.x. */
@JvmInline
value class IconId(val index: Int)

/** Where the texts come from: Android's resources or the iPhone app's bundle. */
interface TextSource {
    /** The language of the texts ("es"). */
    val language: String
    fun text(id: TextId, args: Array<out Any?>): String
    fun plural(id: PluralId, count: Int, args: Array<out Any?>): String
}

/**
 * Access to the app texts in the chosen language.
 *
 * Every visible text lives in strings.xml (English in values/, Spanish in values-es/) and is read
 * through [str], which works anywhere: composables, ViewModels or network clients. The language is
 * chosen by each system's app (AppLocale), which sets the [source] as it starts.
 */
object L10n {
    /** Null in plain tests, which get a stable text built from the id so results can still be compared. */
    var source: TextSource? = null

    /** The app's language ("es"): the one chosen in Settings or the system's. */
    val language: String get() = source?.language ?: systemLanguage()

    fun str(id: TextId, vararg args: Any?): String =
        source?.text(id, args) ?: ("#${id.index}" + args.joinToString(prefix = if (args.isEmpty()) "" else ":", separator = ","))

    /**
     * The form of plural text [id] for [count] in the app language ("1 receta", "3 recetas").
     * [args] fill its placeholders; by default the count itself.
     */
    fun plural(id: PluralId, count: Int, vararg args: Any?): String {
        val values = if (args.isEmpty()) arrayOf<Any?>(count) else args
        return source?.plural(id, count, values) ?: ("#${id.index}:" + values.joinToString(","))
    }
}
