package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable

/** What the user can allow the app to do. All of them are optional. */
enum class PhonePermission { NOTIFICATIONS, ALARMS, MICROPHONE, CAMERA }

/** The ones this system asks for. */
expect val PHONE_PERMISSIONS: List<PhonePermission>

interface Permissions {
    fun isGranted(permission: PhonePermission): Boolean

    /** Asks for it, or opens the phone's settings when it can only be given there. */
    fun ask(permission: PhonePermission)
}

/** [onAnswer] is called when a question has been answered, to look at them again. */
@Composable
expect fun rememberPermissions(onAnswer: () -> Unit): Permissions
