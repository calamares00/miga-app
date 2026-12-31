package org.calamares.miga.widget

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import org.calamares.miga.L10n
import org.calamares.miga.MigaApp
import org.calamares.miga.R
import org.calamares.miga.android.R as AndroidR

/**
 * Small home screen widget: one tap opens the quick add sheet over the home screen. In the app's
 * colours and light or dark theme, like the list widget (it used to have fixed colours). The
 * receiver keeps its old name so widgets already placed keep working.
 */
class QuickAddWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val settings = (context.applicationContext as MigaApp).settingsRepository
        val theme = combine(settings.observeThemeMode(), settings.observeColorTheme()) { mode, colors -> mode to colors }
        val initial = theme.first()
        provideContent {
            val current by remember { theme }.collectAsState(initial)
            val (day, night) = widgetColorSchemes(WidgetTheme.APP, current.first, current.second)
            GlanceTheme(colors = ColorProviders(light = day, dark = night)) {
                Row(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .appWidgetBackground()
                        .cornerRadius(24.dp)
                        .background(GlanceTheme.colors.background)
                        .clickable(actionStartActivity(QuickAddActivity.intent(context, null)))
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(L10n.str(R.string.widget_shopping_icon), style = TextStyle(fontSize = 20.sp))
                    Spacer(GlanceModifier.width(10.dp))
                    Text(
                        text = L10n.str(R.string.widget_shopping_label),
                        maxLines = 1,
                        style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 15.sp, color = GlanceTheme.colors.onBackground),
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Box(
                        modifier = GlanceModifier.size(36.dp).cornerRadius(18.dp).background(GlanceTheme.colors.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            provider = ImageProvider(AndroidR.drawable.ic_widget_add),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
                            modifier = GlanceModifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

/** Receiver of the small widget; the old name, so placed widgets stay. */
class ShoppingWidgetProvider : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickAddWidget()
}
