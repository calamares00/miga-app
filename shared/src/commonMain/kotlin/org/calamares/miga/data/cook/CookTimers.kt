package org.calamares.miga.data.cook

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.calamares.miga.nowMillis

/**
 * A cooking timer: [name] says what it is for ("Step 3", "Rice"...), [stepIndex] the cook mode
 * step it was started from, if any. [endsAt] is wall-clock time, as the alarm uses.
 */
data class CookTimer(val id: Int, val name: String, val stepIndex: Int?, val totalSeconds: Int, val endsAt: Long) {
    fun secondsLeft(now: Long): Int = ((endsAt - now + 999) / 1000).coerceAtLeast(0).toInt()
}

/**
 * The running cooking timers, several at once. Each one also sets an alarm in the phone (see
 * [TimerAlarms]), so the user hears it after leaving the app or with the screen off.
 */
object CookTimers {
    private val _timers = MutableStateFlow<List<CookTimer>>(emptyList())
    val timers: StateFlow<List<CookTimer>> = _timers

    private var nextId = 1

    fun start(name: String, seconds: Int, stepIndex: Int? = null, now: Long = nowMillis()): CookTimer {
        val timer = CookTimer(nextId++, name.trim(), stepIndex, seconds, now + seconds * 1000L)
        _timers.update { it + timer }
        TimerAlarms.set(timer)
        return timer
    }

    /** Stops a timer, or clears it once finished, with its alarm and notification. */
    fun cancel(id: Int) {
        _timers.update { list -> list.filterNot { it.id == id } }
        TimerAlarms.remove(id)
    }
}

/** The notification with sound the phone gives when a timer ends, whether or not the app is open. */
expect object TimerAlarms {
    fun set(timer: CookTimer)

    /** Takes back the alarm, or its notification when it already sounded. */
    fun remove(id: Int)

    /** False when the system may deliver them a little late and the user can change that: see [askToBeExact]. */
    fun areExact(): Boolean

    /** Opens the phone's settings where exact alarms are allowed. */
    fun askToBeExact()
}
