package org.calamares.miga.data.local

import kotlin.uuid.Uuid
import okio.Sink
import okio.Source
import okio.use
import org.calamares.miga.data.io.TooLargeException
import org.calamares.miga.data.io.copyTo

/**
 * The files the app keeps in its own storage, known by the address the database stores for them.
 * [source], [sink] and [size] also take the address of a file picked by the user.
 */
expect object AppFiles {
    /** The address of the file [name] in [folder], whether it exists or not. */
    fun uri(folder: String, name: String): String
    /** The address of a file that is only needed for a while: the system may delete it. */
    fun cached(folder: String, name: String): String

    /** To read it little by little; null when it cannot be opened. */
    fun source(uri: String): Source?

    /** To write it little by little, over what there was; null when it cannot be opened. */
    fun sink(uri: String): Sink?

    /** False when it could not be written. */
    fun write(uri: String, bytes: ByteArray): Boolean
    fun read(uri: String): ByteArray?
    /** Bytes the file takes; 0 when there is none. */
    fun size(uri: String): Long
    /** Does nothing when there is no such file. */
    fun delete(uri: String)
}

/** Stores a photo of a recipe or a book and returns its address; null when it could not be written. */
fun AppFiles.savePhoto(bytes: ByteArray): String? = uri("photos", "${Uuid.random()}.jpg").takeIf { write(it, bytes) }

/**
 * The same from [source], which it does not close, for the photos of large files. Fails with
 * [TooLargeException] when [source] does.
 */
fun AppFiles.savePhoto(source: Source): String? {
    val uri = uri("photos", "${Uuid.random()}.jpg")
    return try {
        sink(uri)?.use { source.copyTo(it) } ?: return null
        uri
    } catch (e: TooLargeException) {
        delete(uri)
        throw e
    } catch (_: Exception) {
        delete(uri)
        null
    }
}
