package org.calamares.miga

import android.content.res.Resources
import androidx.annotation.DrawableRes
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import org.calamares.miga.shared.ICON_IDS
import org.calamares.miga.shared.PLURAL_IDS
import org.calamares.miga.shared.STRING_IDS

/** The Android resource behind a shared text or icon, for what only takes resource ids. */
@get:StringRes
val TextId.resourceId: Int get() = STRING_IDS[index]

@get:PluralsRes
val PluralId.resourceId: Int get() = PLURAL_IDS[index]

@get:DrawableRes
val IconId.resourceId: Int get() = ICON_IDS[index]

/** The texts in Android's resources. [resources] and [chosenLanguage] are asked every time: they can change. */
class AndroidTexts(private val chosenLanguage: () -> String, private val resources: () -> Resources) : TextSource {
    override val language: String get() = chosenLanguage()

    override fun text(id: TextId, args: Array<out Any?>): String =
        if (args.isEmpty()) resources().getString(id.resourceId) else resources().getString(id.resourceId, *args)

    override fun plural(id: PluralId, count: Int, args: Array<out Any?>): String =
        resources().getQuantityString(id.resourceId, count, *args)
}
