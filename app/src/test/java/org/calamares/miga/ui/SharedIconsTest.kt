package org.calamares.miga.ui

import android.app.Application
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.jetbrains.compose.resources.decodeToImageVector
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** iPhone reads the same icon files with another library, which knows nothing of `@color/x`. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class SharedIconsTest {
    @Test
    fun `iPhone can read every shared icon`() {
        val icons = File("../shared/src/androidMain/res/drawable").listFiles().orEmpty()
        assertTrue(icons.isNotEmpty())
        val unreadable = icons.mapNotNull { icon ->
            runCatching { icon.readBytes().decodeToImageVector(Density(1f)) }.exceptionOrNull()?.let { "${icon.name}: $it" }
        }
        assertTrue(unreadable.joinToString("\n"), unreadable.isEmpty())
    }
}
