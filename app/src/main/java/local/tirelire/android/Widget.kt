package local.tirelire.android

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import local.tirelire.core.Budget
import local.tirelire.core.Data
import local.tirelire.core.Ym

/**
 * The home-screen strip: one row of pills (the piggy bank, the month's FREE, the next bill, +)
 * with no fill, only a thin outline in the theme's outline colour, like Kvaesitso's own widgets, so the wallpaper shows
 * through. In Kvaesitso, turn Borderless on.
 */
class TirelireWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(
        setOf(DpSize(150.dp, 48.dp), DpSize(230.dp, 48.dp), DpSize(320.dp, 48.dp)),
    )

    private class Summary(val free: String, val bill: String?, val error: Boolean)

    private fun summary(context: Context): Summary {
        Hub.init(context)
        val data = Hub.state.value.data ?: runCatching { Data.load(Hub.state.value.folder) }.getOrNull()
            ?: return Summary("Tirelire", null, true)
        // The current month, or the next created one when it was skipped (tracking starts later).
        val ym = Ym.today().let { now -> if (now in data.months) now else data.months.keys.firstOrNull { it > now } ?: now }
        val due = Budget.stillToPay(data, ym).firstOrNull()
        return Summary(
            Budget.totalsOf(data, ym).free.short(),
            due?.let { "${it.name} ${it.amount.short()}" + (it.day?.let { d -> " · ${ordinal(d)}" } ?: "") },
            false,
        )
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val s = try {
            summary(context)
        } catch (e: Exception) {
            android.util.Log.w("Tirelire", "widget summary failed", e)
            Summary("Tirelire", null, true)
        }
        provideContent { GlanceTheme { Strip(context, s) } }
    }

    @Composable
    private fun Strip(context: Context, s: Summary) {
        val width = LocalSize.current.width
        val open = actionStartActivity(Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_MONTH))
        val add = actionStartActivity(Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_ADD))
        Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (width >= 230.dp) {
                Pill(open, GlanceModifier.width(52.dp)) {
                    Image(
                        ImageProvider(R.drawable.sym_savings_fill1), "Tirelire", GlanceModifier.size(22.dp),
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurface),
                    )
                }
                Gap()
            }
            Pill(open, GlanceModifier.defaultWeight()) {
                Label(s.free, GlanceTheme.colors.onSurface, bold = true)
            }
            if (width >= 320.dp && s.bill != null) {
                Gap()
                Pill(open, GlanceModifier.defaultWeight()) {
                    Label(s.bill, GlanceTheme.colors.onSurface)
                }
            }
            Gap()
            Pill(add, GlanceModifier.width(52.dp)) {
                Image(
                    ImageProvider(R.drawable.sym_add), "Add purchase", GlanceModifier.size(24.dp),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurface),
                )
            }
        }
    }

    @Composable
    private fun Pill(
        action: androidx.glance.action.Action,
        modifier: GlanceModifier,
        content: @Composable () -> Unit,
    ) {
        Box(
            modifier.fillMaxHeight().cornerRadius(24.dp)
                .background(ImageProvider(R.drawable.pill_outline), colorFilter = ColorFilter.tint(GlanceTheme.colors.outline))
                .clickable(action).padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) { content() }
    }

    @Composable
    private fun Gap() = Spacer(GlanceModifier.width(6.dp))

    @Composable
    private fun Label(text: String, color: ColorProvider, bold: Boolean = false) {
        Text(
            text, maxLines = 1,
            style = TextStyle(color = color, fontSize = 15.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium),
        )
    }
}

private fun ordinal(d: Int) = "$d" + when {
    d % 100 in 11..13 -> "th"
    d % 10 == 1 -> "st"
    d % 10 == 2 -> "nd"
    d % 10 == 3 -> "rd"
    else -> "th"
}

class WidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = TirelireWidget()
}

object Widget {
    private val scope = CoroutineScope(Dispatchers.Default)

    fun refresh(context: Context) {
        scope.launch {
            try {
                TirelireWidget().updateAll(context)
            } catch (e: Exception) {
                android.util.Log.w("Tirelire", "widget update failed", e)
            }
        }
    }
}
