package local.tirelire.android

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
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
import androidx.glance.LocalSize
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
import local.tirelire.core.Ym

/**
 * The home-screen card, laid out like a calendar widget: `‹ January ›` with + and the piggy bank on the right,
 * then two tiles like Kvaesitso's weather hours: In and Out together on a surface-container tile, with the signs
 * and colours of the app, and Free on a primary tile, like the current hour. Colours and corners are Escale's, like the launcher's other widgets. Under
 * another launcher the tiles are square, with the device's colours by day and fixed ones by night. No outlines and
 * no fill behind the tiles, so the wallpaper shows through (turn Borderless on). The arrows move between months, the month name
 * goes back to the current one.
 */
class TirelireWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(180.dp, 110.dp), DpSize(180.dp, 200.dp), DpSize(WIDE, 110.dp), DpSize(WIDE, 200.dp)))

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
        val res = context.resources
        val tall = LocalSize.current.height >= 200.dp
        // Full 48 dp targets where the month name still fits beside them.
        val target = if (LocalSize.current.width >= WIDE) 48.dp else 36.dp
        val bar = if (tall) 48.dp else 40.dp
        val open = actionStartActivity(Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_MONTH))
        val add = actionStartActivity(Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_ADD))
        val c = GlanceTheme.colors
        Column(GlanceModifier.fillMaxSize().padding(horizontal = 4.dp)) {
            Row(GlanceModifier.fillMaxWidth().height(bar), verticalAlignment = Alignment.CenterVertically) {
                Icon(R.drawable.sym_chevron_left, res.getString(R.string.previous_month), c.onSurface, target, move(ym.prev()))
                Box(
                    GlanceModifier.defaultWeight().height(bar).cornerRadius(EscaleTheme.corner ?: 0.dp).clickable(actionRunCallback<MoveMonth>()),
                    contentAlignment = Alignment.Center,
                ) {
                    val name = if (ym.year == home.year) ym.name(res) else ym.full(res)
                    Text(name, maxLines = 1, style = TextStyle(color = c.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium))
                }
                Icon(R.drawable.sym_chevron_right, res.getString(R.string.next_month), c.onSurface, target, move(ym.next()))
                Icon(R.drawable.sym_add, res.getString(R.string.add_purchase), c.onSurface, target, add)
                Icon(R.drawable.sym_savings_fill1, res.getString(R.string.open_app), c.onSurface, target, open)
            }
            if (t == null) {
                Box(GlanceModifier.fillMaxWidth().defaultWeight().clickable(open), contentAlignment = Alignment.Center) {
                    Text(res.getString(R.string.widget_none, ym.name(res)), style = TextStyle(color = c.onSurfaceVariant, fontSize = 14.sp))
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
            val income = androidx.glance.color.ColorProvider(day = inColor(false), night = inColor(true))
            Tile(tile, open) {
                Line(res.getString(R.string.money_in), t.totalIn.text(Flow.In), c.onSurface, income, 15.sp)
                if (tall) for ((name, amount) in listOf(R.string.widget_carry to t.carry, R.string.widget_pay to t.pay, R.string.widget_income to t.income, R.string.widget_repaid to t.repayments)) {
                    Line("  " + res.getString(name), amount.text(Flow.In), c.onSurfaceVariant, c.onSurfaceVariant, 13.sp)
                }
                Spacer(GlanceModifier.height(4.dp))
                Line(res.getString(R.string.money_out), t.totalOut.text(Flow.Out), c.onSurface, c.error, 15.sp)
                if (tall) for ((name, amount) in listOf(R.string.widget_bills to t.bills, R.string.widget_cards to t.cards, R.string.widget_oneoffs to t.oneoffs)) {
                    Line("  " + res.getString(name), amount.text(Flow.Out), c.onSurfaceVariant, c.onSurfaceVariant, 13.sp)
                }
            }
            Spacer(GlanceModifier.height(6.dp))
            Tile(accent, open) { Line(res.getString(R.string.free), t.free.text(), c.onPrimary, c.onPrimary, 15.sp, bold = true) }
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
    private fun Line(label: String, amount: String, color: ColorProvider, amountColor: ColorProvider, size: TextUnit, bold: Boolean = false) {
        val style = TextStyle(color = color, fontSize = size, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, GlanceModifier.defaultWeight(), maxLines = 1, style = style)
            Text(amount, maxLines = 1, style = style.copy(color = amountColor))
        }
    }

    @Composable
    private fun Icon(res: Int, description: String, tint: ColorProvider, target: Dp, action: androidx.glance.action.Action) {
        Box(GlanceModifier.size(target, target).cornerRadius(EscaleTheme.corner ?: 0.dp).clickable(action), contentAlignment = Alignment.Center) {
            Image(ImageProvider(res), description, GlanceModifier.size(22.dp), colorFilter = ColorFilter.tint(tint))
        }
    }

    private fun move(ym: Ym) = actionRunCallback<MoveMonth>(actionParametersOf(TARGET to ym.toString()))

    companion object {
        /** The month the widget shows, `YYYY-MM`; unset means the current month (or the next created one). */
        val MONTH = stringPreferencesKey("month")
        private val WIDE = 300.dp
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
