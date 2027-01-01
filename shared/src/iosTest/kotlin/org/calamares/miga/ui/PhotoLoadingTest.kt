package org.calamares.miga.ui

import coil3.PlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlin.test.Test
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking
import org.calamares.miga.data.local.AppFiles
import org.calamares.miga.ui.common.photoLoader
import org.jetbrains.skia.Image
import org.jetbrains.skia.Bitmap

/** Photos are kept by an address of the app ("app:..."), which the image library does not know. */
class PhotoLoadingTest {
    @Test
    fun `a photo of the app is loaded by its address`() = runBlocking<Unit> {
        val png = Image.makeFromBitmap(Bitmap().apply { allocN32Pixels(4, 3) }).encodeToData()!!.bytes
        val address = AppFiles.uri("photos", "una foto 50%.png")
        AppFiles.write(address, png)
        try {
            val request = ImageRequest.Builder(PlatformContext.INSTANCE).data(address).build()
            assertIs<SuccessResult>(photoLoader(PlatformContext.INSTANCE).execute(request))
        } finally {
            AppFiles.delete(address)
        }
    }
}
