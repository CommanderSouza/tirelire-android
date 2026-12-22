package local.tirelire.android

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.material3.ColorProviders
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import local.escale.integration.EscaleProvider
import local.escale.theme.EscaleTheme
import local.escale.theme.EscaleThemeReceiver
import local.tirelire.core.Budget
import local.tirelire.core.Data
import local.tirelire.core.Money
import local.tirelire.core.Ym

/**
 * The home-screen card, laid out like a calendar widget: `‹ January ›` with + and the piggy bank on the right,
 * then two tiles like Kvaesitso's weather hours: In and Out together on a surface-container tile, and FREE on a
 * primary tile, like the current hour. Colours and corners are Escale's, like the launcher's other widgets. Under
 * another launcher the tiles are square, with the device's colours by day and fixed ones by night. No outlines and
 * no fill behind the tiles, so the wallpaper shows through (turn Borderless on). The arrows move between months, the month name
 * goes back to the current one.
 */
class TirelireWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(180.dp, 110.dp), DpSize(180.dp, 200.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        EscaleTheme.load(context)
        provideContent {
            if (EscaleTheme.corner == null) GlanceTheme { Card(context) }
            else GlanceTheme(ColorProviders(light = EscaleTheme.colorScheme(context, false), dark = EscaleTheme.colorScheme(context, true))) { Card(context) }
        }
    }

    private fun data(context: Context): Data? = try {
        Hub.init(context)
        Hub.state.value.data ?: Data.load(Hub.state.value.folder)
    } catch (e: Exception) {
        android.util.Log.w("Tirelire", "widget data failed", e)
        null
    }

    @Composable
    private fun Card(context: Context) {
        val today = Ym.today()
        val data = data(context)
        val home = data?.let { Budget.home(it, today) } ?: today
        val ym = currentState(MONTH)?.let { Ym.parse(it) } ?: home
        val t = data?.takeIf { ym in it.months }?.let { Budget.totalsOf(it, ym) }
        val tall = androidx.glance.LocalSize.current.height >= 200.dp
        val open = actionStartActivity(Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_MONTH))
        val add = actionStartActivity(Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_ADD))
        val c = GlanceTheme.colors
        Column(GlanceModifier.fillMaxSize().padding(horizontal = 4.dp)) {
            Row(GlanceModifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(R.drawable.sym_chevron_left, "Previous month", c.onSurface, move(ym.prev()))
                Box(
                    GlanceModifier.defaultWeight().height(40.dp).cornerRadius(20.dp).clickable(actionRunCallback<MoveMonth>()),
                    contentAlignment = Alignment.Center,
                ) {
                    val name = ym.full().let { if (ym.year == home.year) it.substringBefore(' ') else it }
                    Text(name, maxLines = 1, style = TextStyle(color = c.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium))
                }
                Icon(R.drawable.sym_chevron_right, "Next month", c.onSurface, move(ym.next()))
                Spacer(GlanceModifier.width(8.dp))
                Icon(R.drawable.sym_add, "Add purchase", c.onSurface, add)
                Icon(R.drawable.sym_savings_fill1, "Open Tirelire", c.onSurface, open)
            }
            if (t == null) {
                Box(GlanceModifier.fillMaxWidth().defaultWeight().clickable(open), contentAlignment = Alignment.Center) {
                    Text("No budget for ${ym.full().substringBefore(' ')}", style = TextStyle(color = c.onSurfaceVariant, fontSize = 14.sp))
                }
                return@Column
            }
            Spacer(GlanceModifier.height(4.dp))
            val escale = EscaleTheme.corner != null
            val tile = if (escale) androidx.glance.color.ColorProvider(
                day = EscaleTheme.colorScheme(context, false).surfaceContainer, night = EscaleTheme.colorScheme(context, true).surfaceContainer,
            ) else androidx.glance.color.ColorProvider(
                day = Color(context.getColor(android.R.color.system_surface_container_light)), night = Color(0xFF1F2020),
            )
            val accent = if (escale) c.primary else androidx.glance.color.ColorProvider(
                day = Color(context.getColor(android.R.color.system_primary_light)), night = Color(0xFF97CBFF),
            )
            Tile(tile, open) {
                Line("In", t.totalIn, c.onSurface, 15.sp, bold = false)
                if (tall) for ((name, amount) in listOf("carried over" to t.carry, "payroll" to t.pay, "other income" to t.income, "paid back" to t.repayments)) {
                    Line("  $name", amount, c.onSurfaceVariant, 13.sp, bold = false)
                }
                Spacer(GlanceModifier.height(4.dp))
                Line("Out", t.totalOut, c.onSurface, 15.sp, bold = false)
                if (tall) for ((name, amount) in listOf("bills" to t.bills, "cards" to t.cards, "one-offs" to t.oneoffs)) {
                    Line("  $name", amount, c.onSurfaceVariant, 13.sp, bold = false)
                }
            }
            Spacer(GlanceModifier.height(6.dp))
            Tile(accent, open) { Line("Free", t.free, c.onPrimary, 15.sp, bold = true) }
        }
    }

    /** A tile with the launcher's corners, like its other widgets, filled with [background]. */
    @Composable
    private fun Tile(background: ColorProvider, action: androidx.glance.action.Action, content: @Composable () -> Unit) {
        Column(
            GlanceModifier.fillMaxWidth().background(background).cornerRadius(EscaleTheme.corner ?: 0.dp).clickable(action).padding(horizontal = 14.dp, vertical = 10.dp),
        ) { content() }
    }

    @Composable
    private fun Line(label: String, amount: Money, color: ColorProvider, size: androidx.compose.ui.unit.TextUnit, bold: Boolean) {
        val style = TextStyle(color = color, fontSize = size, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, GlanceModifier.defaultWeight(), maxLines = 1, style = style)
            Text(amount.toString(), maxLines = 1, style = style)
        }
    }

    @Composable
    private fun Icon(res: Int, description: String, tint: ColorProvider, action: androidx.glance.action.Action) {
        Box(GlanceModifier.size(36.dp).cornerRadius(18.dp).clickable(action), contentAlignment = Alignment.Center) {
            Image(ImageProvider(res), description, GlanceModifier.size(22.dp), colorFilter = ColorFilter.tint(tint))
        }
    }

    private fun move(ym: Ym) = actionRunCallback<MoveMonth>(actionParametersOf(TARGET to ym.toString()))

    companion object {
        /** The month the widget shows, `YYYY-MM`; unset means the current month (or the next created one). */
        val MONTH = stringPreferencesKey("month")
        val TARGET = ActionParameters.Key<String>("target")
    }
}

/** An arrow (to its target month) or the month name (back to the current month): this widget only. */
class MoveMonth : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val target = parameters[TirelireWidget.TARGET]
        updateAppWidgetState(context, glanceId) { prefs: androidx.datastore.preferences.core.MutablePreferences ->
            if (target == null) prefs.remove(TirelireWidget.MONTH) else prefs[TirelireWidget.MONTH] = target
        }
        TirelireWidget().update(context, glanceId)
    }
}

class WidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = TirelireWidget()
}

/** Redraws the widget when the launcher's theme changes. */
class ThemeReceiver : EscaleThemeReceiver() {
    override fun changed(context: Context) = Widget.refresh(context)
}

object Widget {
    private val scope = CoroutineScope(Dispatchers.Default)

    /** Redraws Tirelire's own widget and tells Escale to ask again for its one. */
    fun refresh(context: Context) {
        EscaleProvider.changed(context)
        scope.launch {
            try {
                TirelireWidget().updateAll(context)
            } catch (e: Exception) {
                android.util.Log.w("Tirelire", "widget update failed", e)
            }
        }
    }
}
