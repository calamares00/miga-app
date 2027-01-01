package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import org.calamares.miga.data.voice.SpeechDictation
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionRecordPermissionUndetermined
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.Speech.SFSpeechRecognizer
import platform.Speech.SFSpeechRecognizerAuthorizationStatus
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusNotDetermined
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** Alarms need none. */
actual val PHONE_PERMISSIONS: List<PhonePermission> = listOf(PhonePermission.NOTIFICATIONS, PhonePermission.MICROPHONE, PhonePermission.CAMERA)

@Composable
actual fun rememberPermissions(onAnswer: () -> Unit): Permissions {
    val answered by rememberUpdatedState(onAnswer)
    return remember { ApplePermissions { dispatch_async(dispatch_get_main_queue()) { answered() } } }
}

private class ApplePermissions(private val onAnswer: () -> Unit) : Permissions {
    private val notifications = UNUserNotificationCenter.currentNotificationCenter()

    /** The system only tells it later; null until then. */
    private var notificationStatus: Long? = null

    init {
        readNotificationStatus()
    }

    private fun readNotificationStatus() = notifications.getNotificationSettingsWithCompletionHandler { settings ->
        val status = settings?.authorizationStatus
        if (status != notificationStatus) {
            notificationStatus = status
            onAnswer()
        }
    }

    override fun isGranted(permission: PhonePermission): Boolean = when (permission) {
        // Looked at again for the next time: it can change in the phone's settings.
        PhonePermission.NOTIFICATIONS -> (notificationStatus == UNAuthorizationStatusAuthorized).also { readNotificationStatus() }
        PhonePermission.CAMERA -> AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) == AVAuthorizationStatusAuthorized
        PhonePermission.MICROPHONE -> SpeechDictation.isAllowed()
        PhonePermission.ALARMS -> true
    }

    /** The system asks once; after that the answer can only be changed in the phone's settings. */
    override fun ask(permission: PhonePermission) = when (permission) {
        PhonePermission.NOTIFICATIONS ->
            if (notificationStatus != UNAuthorizationStatusNotDetermined) openAppSettings()
            else notifications.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { _, _ -> readNotificationStatus() }
        PhonePermission.CAMERA ->
            if (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) != AVAuthorizationStatusNotDetermined) openAppSettings()
            else AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { onAnswer() }
        PhonePermission.MICROPHONE ->
            if (microphoneAnswered()) openAppSettings() else askForDictation { onAnswer() }
        PhonePermission.ALARMS -> Unit
    }

    private fun microphoneAnswered() =
        AVAudioSession.sharedInstance().recordPermission != AVAudioSessionRecordPermissionUndetermined &&
            SFSpeechRecognizer.authorizationStatus() != SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusNotDetermined
}
