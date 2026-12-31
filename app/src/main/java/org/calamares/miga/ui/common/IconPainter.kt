package org.calamares.miga.ui.common

import android.annotation.SuppressLint
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import org.calamares.miga.IconId
import org.calamares.miga.resourceId

/** An icon of the shared code (R.drawable.x), drawn from Android's resources. */
@SuppressLint("ResourceType") // Lint does not see that resourceId is a drawable's, through IconId.
@Composable
fun iconPainter(id: IconId): Painter = painterResource(id.resourceId)
