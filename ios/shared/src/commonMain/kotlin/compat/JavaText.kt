package java.text

import kotlinx.cinterop.UnsafeNumber
import platform.Foundation.NSString
import platform.Foundation.decomposedStringWithCanonicalMapping

/** The JVM class the shared code imports, over Foundation. */
object Normalizer {
    enum class Form { NFD }

    @OptIn(UnsafeNumber::class)
    @Suppress("CAST_NEVER_SUCCEEDS", "UNUSED_PARAMETER")
    fun normalize(text: String, form: Form): String = (text as NSString).decomposedStringWithCanonicalMapping
}
