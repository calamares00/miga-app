package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable

/**
 * Lets the user keep a copy of a file of the app (its address, name and type) wherever they choose.
 * [onDone] says whether it was saved; nothing comes when they change their mind.
 */
@Composable
expect fun rememberFileSaver(onDone: (saved: Boolean) -> Unit): (uri: String, name: String, mimeType: String) -> Unit

/**
 * Lets the user choose where to keep a new file with the name given. [write] fills the one at that
 * address and gives what went wrong, or null; [onDone] gets that when it is all done, and
 * [onCancel] is called instead when they change their mind.
 */
@Composable
expect fun rememberNewFile(
    mimeType: String,
    write: suspend (uri: String) -> String?,
    onDone: (error: String?) -> Unit,
    onCancel: () -> Unit = {}
): (name: String) -> Unit

/** Lets the user choose a Miga file (a backup, a book, a recipe); [onPicked] gets its address. */
@Composable
expect fun rememberFilePicker(onPicked: (uri: String) -> Unit): () -> Unit

/** Lets the user choose one of their photos; [onPicked] gets its address. */
@Composable
expect fun rememberPhotoPicker(onPicked: (uri: String) -> Unit): () -> Unit

/** The same with several, [max] at most. */
@Composable
expect fun rememberPhotosPicker(max: Int, onPicked: (uris: List<String>) -> Unit): () -> Unit

/** Takes a photo with the camera and keeps it in the app; [onPhoto] gets its address. */
@Composable
expect fun rememberCamera(onPhoto: (uri: String) -> Unit): () -> Unit
