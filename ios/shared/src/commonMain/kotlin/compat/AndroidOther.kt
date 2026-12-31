package android.net

class Uri(val text: String) {
    val scheme: String? get() = text.substringBefore(':', "").ifEmpty { null }
}
