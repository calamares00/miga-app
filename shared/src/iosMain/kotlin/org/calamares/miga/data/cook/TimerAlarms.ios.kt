package org.calamares.miga.data.cook

import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.nowMillis
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter

/** A notification left with the system, which gives it on time even with the app closed. */
actual object TimerAlarms {
    private val center get() = UNUserNotificationCenter.currentNotificationCenter()

    private fun key(id: Int) = "cook_timer_$id"

    actual fun set(timer: CookTimer) {
        val content = UNMutableNotificationContent().apply {
            setTitle(L10n.str(R.string.cook_timer_done_x, timer.name.ifBlank { L10n.str(R.string.cook_timer) }))
            setBody(L10n.str(R.string.cook_timer_done_body))
            setSound(UNNotificationSound.defaultSound)
        }
        // iOS does not take a time that is not ahead.
        val seconds = ((timer.endsAt - nowMillis()) / 1000.0).coerceAtLeast(1.0)
        val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(seconds, repeats = false)
        center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(key(timer.id), content, trigger), null)
    }

    actual fun remove(id: Int) {
        center.removePendingNotificationRequestsWithIdentifiers(listOf(key(id)))
        center.removeDeliveredNotificationsWithIdentifiers(listOf(key(id)))
    }

    actual fun areExact(): Boolean = true
    actual fun askToBeExact() = Unit
}
