package org.calamares.miga

/** What each system's app says about itself as it starts, for the servers it talks to. */
object AppInfo {
    /** Version shown to the user ("1.3.10"). */
    var version: String = ""
    /** The number behind it, one more in each version. */
    var versionCode: Int = 0
    /** A build for testing. */
    var debug: Boolean = false
    /** Installed from Google Play or meant for it; the other builds point to the website. */
    var fromPlayStore: Boolean = false
}
