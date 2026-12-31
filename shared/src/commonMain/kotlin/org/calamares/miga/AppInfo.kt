package org.calamares.miga

/** What each system's app says about itself as it starts, for the servers it talks to. */
object AppInfo {
    /** Version shown to the user ("1.3.10"). */
    var version: String = ""
    /** Installed from Google Play or meant for it; the other builds point to the website. */
    var fromPlayStore: Boolean = false
}
