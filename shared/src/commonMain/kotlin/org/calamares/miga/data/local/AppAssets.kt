package org.calamares.miga.data.local

/** The files that come inside the app: release notes, tips and documents. */
expect object AppAssets {
    /** The text of the file at [path] ("tips/tips.json"); null when there is none. */
    fun read(path: String): String?
    /** Names of the files in [folder]; empty when there is none. */
    fun list(folder: String): List<String>
}
