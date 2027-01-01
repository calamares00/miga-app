package org.calamares.miga.ui.brand

import org.calamares.miga.R
import org.calamares.miga.resourceId
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.calamares.miga.android.R as AndroidR
import org.calamares.miga.ui.list.TestMigaApp
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The launcher icon as launchers mask it, for a visual check. Off unless MIGA_SHOTS_DIR is set. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = TestMigaApp::class, qualifiers = "w900dp-h300dp-mdpi")
class LauncherIconPreviewTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun icon() {
        val out = System.getenv("MIGA_SHOTS_DIR")
        assumeTrue(out != null)
        compose.setContent {
            Row(Modifier.background(Color(0xFFEEF0EB)).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf<Shape>(CircleShape, RoundedCornerShape(28), RoundedCornerShape(12)).forEach { shape ->
                    Box(Modifier.size(120.dp).clip(shape), contentAlignment = Alignment.Center) {
                        // Adaptive icons show the middle 72 dp of the 108 dp layers: scale 108 -> 180 for a 120 dp view.
                        Image(painterResource(AndroidR.drawable.ic_launcher_background), null, Modifier.requiredSize(180.dp))
                        Image(painterResource(R.drawable.ic_launcher_foreground.resourceId), null, Modifier.requiredSize(180.dp))
                    }
                }
                Box(Modifier.size(48.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                    Image(painterResource(AndroidR.drawable.ic_launcher_background), null, Modifier.requiredSize(72.dp))
                    Image(painterResource(R.drawable.ic_launcher_foreground.resourceId), null, Modifier.requiredSize(72.dp))
                }
                Box(Modifier.size(120.dp).clip(CircleShape).background(Color(0xFFD3E3FD)), contentAlignment = Alignment.Center) {
                    Image(painterResource(AndroidR.drawable.ic_launcher_monochrome), null, Modifier.requiredSize(180.dp), colorFilter = ColorFilter.tint(Color(0xFF0B3D91)))
                }
                // Splash screen: the foreground on the solid colour, as Android 12+ shows it.
                Box(Modifier.size(160.dp).clip(CircleShape).background(colorResource(AndroidR.color.launcher_icon_background)), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.ic_launcher_foreground.resourceId), null, Modifier.requiredSize(240.dp))
                }
            }
        }
        compose.onRoot().captureRoboImage("$out/launcher_icon.png")
    }
}
