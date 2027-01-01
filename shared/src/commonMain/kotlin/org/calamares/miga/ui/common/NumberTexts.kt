package org.calamares.miga.ui.common

/** "1.2 MB", as the phone writes sizes. */
expect fun fileSize(bytes: Long): String

/** [value] with that many decimals and the app language's comma or point ("4,5"). */
expect fun decimalText(value: Double, decimals: Int = 1): String

/** "12.345", with the app language's thousands. */
expect fun wholeNumberText(value: Long): String
