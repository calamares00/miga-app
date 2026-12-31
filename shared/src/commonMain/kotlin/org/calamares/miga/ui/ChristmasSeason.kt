package org.calamares.miga.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import kotlin.math.sin
import kotlin.random.Random

/**
 * The Christmas look of the app icon and the start screens: the launcher icon, the system splash
 * (res: ic_launcher_*_xmas, splash_icon_xmas, splash_xmas_*) and the start screen with falling
 * snow. Switched off after Twelfth Night by setting [ON] to false and putting back the usual
 * drawables in mipmap-anydpi/ic_launcher.xml and the Theme.Miga.Starting styles.
 */
object ChristmasSeason {
    const val ON = true

    /** The splash background (res/values/colors.xml splash_xmas_background). */
    val Night = Color(0xFF173F5C)
}

private class Flake(val x: Float, val y: Float, val radius: Float, val speed: Float, val sway: Float, val phase: Float, val alpha: Float)

/** Snowflakes falling slowly, with a little sway, over the whole area. */
@Composable
fun SnowFall(modifier: Modifier = Modifier, count: Int = 70) {
    val flakes = remember {
        val random = Random(7)
        List(count) {
            Flake(
                x = random.nextFloat(),
                y = random.nextFloat(),
                radius = 1.5f + random.nextFloat() * 3f,
                speed = 0.04f + random.nextFloat() * 0.08f,
                sway = 6f + random.nextFloat() * 14f,
                phase = random.nextFloat() * 6.28f,
                alpha = 0.45f + random.nextFloat() * 0.5f
            )
        }
    }
    val seconds = produceState(0f) {
        val start = withFrameMillis { it }
        while (true) withFrameMillis { value = (it - start) / 1000f }
    }
    Canvas(modifier) {
        val time = seconds.value
        flakes.forEach { flake ->
            // Bigger flakes are nearer: they fall faster.
            val y = ((flake.y + time * flake.speed * (flake.radius / 3f)) % 1f) * (size.height + 20f) - 10f
            val x = flake.x * size.width + sin(time * 0.8f + flake.phase) * flake.sway
            drawCircle(Color.White.copy(alpha = flake.alpha), radius = flake.radius * density, center = Offset(x, y))
        }
    }
}
