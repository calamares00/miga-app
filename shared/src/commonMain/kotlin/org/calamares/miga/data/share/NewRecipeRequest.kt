package org.calamares.miga.data.share

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** "New recipe" asked for from outside the app. Kept until the navigation consumes it, like [ShoppingEvents], so it survives the lock. */
object NewRecipeRequest {
    private val _pending = MutableStateFlow(false)
    val pending: StateFlow<Boolean> = _pending

    fun post() {
        _pending.value = true
    }

    fun consume() {
        _pending.value = false
    }
}
