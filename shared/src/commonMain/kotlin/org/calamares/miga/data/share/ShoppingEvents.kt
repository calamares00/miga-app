package org.calamares.miga.data.share

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A request for the shopping list coming from another app or from the widget. */
sealed interface ShoppingEvent {
    /** Text shared to Miga from another app (notes, messages...), parsed as items. */
    data class SharedText(val text: String) : ShoppingEvent

    /** Open the list with the add field ready to type (app shortcut). */
    data object QuickAdd : ShoppingEvent

    /** Open the list, [listUid] when given (title of the list widget). */
    data class Open(val listUid: String?) : ShoppingEvent
}

/**
 * Mailbox between what the app is opened with (another app, a shortcut, the widget) and the
 * shopping list screen. The event is kept until the screen consumes it, so it is not lost when the
 * app starts behind the biometric lock or the screen is not composed yet.
 */
object ShoppingEvents {
    private const val MAX_SHARED_CHARS = 20_000

    private val _event = MutableStateFlow<ShoppingEvent?>(null)
    val event: StateFlow<ShoppingEvent?> = _event

    fun post(event: ShoppingEvent) {
        _event.value = event
    }

    /** Shared text becomes items. False when it is empty. */
    fun postText(text: String?): Boolean {
        val items = text?.trim()?.take(MAX_SHARED_CHARS)?.ifEmpty { null } ?: return false
        post(ShoppingEvent.SharedText(items))
        return true
    }

    fun consume() {
        _event.value = null
    }
}
