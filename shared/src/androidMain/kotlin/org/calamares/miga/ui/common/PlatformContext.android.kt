package org.calamares.miga.ui.common

import coil3.PlatformContext
import org.calamares.miga.data.local.AppContext

actual val platformContext: PlatformContext get() = AppContext.app
