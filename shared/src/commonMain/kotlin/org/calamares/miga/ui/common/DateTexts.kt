package org.calamares.miga.ui.common

/** "19 Mar 2018" in the app's language. With [utc] the day is the one in Greenwich, not here. */
expect fun mediumDate(millis: Long, utc: Boolean = false): String

/** "3 days ago", "yesterday"... in whole days. */
expect fun daysAgo(millis: Long): String

/** "5 minutes ago", "yesterday"... */
expect fun timeAgo(millis: Long): String

/** "19 Mar", with the year when it is not this one. */
expect fun shortDate(millis: Long): String

/** "19 March 2018". */
expect fun longDate(millis: Long): String
