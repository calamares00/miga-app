package org.calamares.miga.data.io

/**
 * Size limits for data the app does not control: ZIP files can expand ~1000 times, and a broken or
 * hostile server can send an endless body. Reading past a limit fails instead of exhausting memory
 * or storage.
 */
object ReadLimits {
    private const val MB = 1024L * 1024

    /** manifest.json inside a pack, backup or book file, or a plain JSON file. */
    const val MANIFEST_BYTES = 32 * MB

    /** One photo inside a ZIP. */
    const val ZIP_PHOTO_BYTES = 20 * MB

    /** All the photos extracted from one ZIP. */
    const val ZIP_TOTAL_BYTES = 2048 * MB

    /** A book file shared by someone else (".miga", photos included). */
    const val SHARED_BOOK_BYTES = 200 * MB

    /** catalog.json of a pack catalogue. */
    const val CATALOG_BYTES = 2 * MB

    /** JSON answers of the sync server (the first fetch of a large library is the biggest). */
    const val SYNC_JSON_BYTES = 32 * MB

    /** Photos and covers downloaded from the sync server. */
    const val SYNC_BINARY_BYTES = 20 * MB

    /** Answers of AI providers (the OpenRouter model list was 0.8 MB in 2026), Open Food Facts and GitHub. */
    const val API_JSON_BYTES = 16 * MB
}
