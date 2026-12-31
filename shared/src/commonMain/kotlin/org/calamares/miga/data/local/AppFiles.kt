package org.calamares.miga.data.local

import kotlin.uuid.Uuid

/** The files the app keeps in its own storage, known by the address the database stores for them. */
expect object AppFiles {
    /** The address of the file [name] in [folder], whether it exists or not. */
    fun uri(folder: String, name: String): String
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
