// SPDX-License-Identifier: GPL-3.0-or-later
package local.tirelire.android

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.compose
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.runBlocking
import local.escale.theme.EscaleTheme
import local.tirelire.core.Data
import local.tirelire.core.Ym
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertTrue

/**
 * Every screen with made-up data ([Sample]), drawn on the JVM in light and dark and with Escale's square and round
 * corners, and the hard cases once each. `gradle :app:recordRoborazziDebug` redraws src/test/screenshots.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
class ScreensTest(private val dark: Boolean, private val corner: Int) {
    @get:Rule val rule = createEmptyComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val name = (if (dark) "dark" else "light") + "_r$corner"
    private var scenario: ActivityScenario<ComponentActivity>? = null

    @Before
    fun setUp() {
        androidx.test.espresso.IdlingPolicies.setMasterPolicyTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
        if (dark) RuntimeEnvironment.setQualifiers("+night")
        SampleTheme.use(context, corner)
        val activity = ComponentName(context, ComponentActivity::class.java)
        shadowOf(context.packageManager).addActivityIfNotPresent(activity)
        shadowOf(context.packageManager).addIntentFilterForActivity(activity, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }

    @After
    fun tearDown() { scenario?.close() }

    private fun show(content: @Composable () -> Unit) {
        scenario = ActivityScenario.launch(ComponentActivity::class.java).onActivity {
            it.enableEdgeToEdge()
            it.setContent { EscaleTheme { content() } }
        }
        rule.waitForIdle()
    }

    private fun app(tab: Tab = Tab.Month, data: Data? = Sample.data, ym: Ym = Sample.month, error: String? = null) {
        val add = mutableStateOf(false)
        show { App(HubState(File("/storage/emulated/0/Cloud/Documents/Tirelire"), data, error), add, tab, ym) }
    }

    /**
     * A text field in an AlertDialog keeps Compose's test clock busy for ever, so for those the clock is moved by hand.
     */
    private fun tapToDialog(text: String) {
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        tap(text)
    }

    private fun settle() {
        if (rule.mainClock.autoAdvance) rule.waitForIdle()
        else repeat(10) { rule.mainClock.advanceTimeBy(100); shadowOf(Looper.getMainLooper()).idle() }
    }

    private fun shoot(screen: String) {
        settle()
        checkTargets()
        captureScreenRoboImage("src/test/screenshots/${screen}_$name.png")
    }

    /** Everything that can be tapped has a 48 dp target. */
    private fun checkTargets() {
        val tappable = SemanticsMatcher("can be tapped") { SemanticsActions.OnClick in it.config && SemanticsActions.SetText !in it.config }
        val least = 48 * context.resources.displayMetrics.density - 1
        for (n in rule.onAllNodes(tappable).fetchSemanticsNodes()) {
            val size = n.touchBoundsInRoot
            val visible = n.boundsInRoot
            // Rows cut by the edge of a list report only what shows.
            if (visible.height < n.size.height - 1 || visible.width < n.size.width - 1) continue
            assertTrue(size.height >= least && size.width >= least, "${n.config.getOrElse(SemanticsProperties.Text) { emptyList() }} ${n.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }}: $size")
        }
    }

    private fun tap(text: String) = rule.onAllNodesWithText(text).onFirst().performClick()
    private fun tapIcon(description: String) = rule.onNodeWithContentDescription(description).performClick()
    private fun scrollTo(text: String) = rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))

    // Month
    @Test fun month() { app(); shoot("month") }
    @Test fun monthEnd() { app(); scrollTo("Delete Dec 2026"); shoot("month_end") }
    @Test fun monthPlanned() { app(ym = Ym(2027, 2)); shoot("month_planned") }
    @Test fun monthClosed() { app(ym = Ym(2026, 11)); scrollTo("Reopen Nov 2026"); shoot("month_closed") }
    @Test fun monthMenu() { app(); tapIcon("More"); shoot("month_menu") }
    @Test fun monthError() { app(error = "fixed.csv: bad start month \"2026-13\""); shoot("month_error") }
    @Test fun pay() { app(); tap("Year bonus"); shoot("bonus") }
    @Test fun payBreakdown() { app(); tap("Advance"); shoot("pay") }
    @Test fun closeMonth() { app(); scrollTo("Close Dec 2026"); tapToDialog("Close Dec 2026"); shoot("close_month") }
    @Test fun deleteMonth() { app(); scrollTo("Delete Dec 2026"); tap("Delete Dec 2026"); shoot("delete_month") }
    @Test fun cardBill() { app(); scrollTo("Blue card"); tap("Blue card"); shoot("card_bill") }

    // Adding
    @Test fun add() {
        app()
        tapIcon("Add")
        rule.onNodeWithText("Amount").performTextInput("89,90")
        rule.onNodeWithText("Name").performTextInput("Gro")
        shoot("add")
    }
    @Test fun addMissing() { app(); tapIcon("Add"); tap("Bill"); tapIcon("Add"); shoot("add_missing") }

    // Cards
    @Test fun cards() { app(Tab.Cards); shoot("cards") }
    @Test fun cardsEnd() { app(Tab.Cards); scrollTo("Headphones"); shoot("cards_end") }
    @Test fun cardsEmpty() { app(Tab.Cards, Data()); shoot("cards_empty") }
    @Test fun purchase() { app(Tab.Cards); scrollTo("Dinner"); tap("Dinner"); shoot("purchase") }
    @Test fun fixed() { app(Tab.Cards); tap("Bicycle"); shoot("fixed") }

    // Plan
    @Test fun plan() { app(Tab.Plan); shoot("plan") }
    @Test fun planPayslip() { app(Tab.Plan); tap("Payslip"); shoot("plan_payslip") }
    @Test fun planBills() { app(Tab.Plan); tap("Bills"); shoot("plan_bills") }
    @Test fun planVacations() { app(Tab.Plan); tap("Vacations"); shoot("plan_vacations") }
    @Test fun planEmpty() { app(Tab.Plan, Data()); tap("Vacations"); shoot("plan_empty") }
    @Test fun payslipLine() { app(Tab.Plan); tap("Payslip"); tap("Pension"); shoot("payslip_line") }
    @Test fun saving() { app(Tab.Plan); scrollTo("New tyres"); tap("New tyres"); shoot("saving") }

    // Settings and first start
    @Test fun settings() { app(); tapIcon("More"); tap("Settings"); shoot("settings") }
    @Test fun folderDialog() { app(); tapIcon("More"); tap("Settings"); tapToDialog("Folder"); shoot("settings_folder") }
    @Test fun permission() { show { PermissionScreen() }; shoot("start_permission") }
    @Test fun folder() { show { FolderScreen(File("/storage/emulated/0/Cloud/Documents/Tirelire")) }; shoot("start_folder") }

    // The hard cases, square and light, and once round and dark
    private val edge get() = dark == (corner != 0)
    private fun hard(qualifiers: String, font: Float = 1f) {
        RuntimeEnvironment.setQualifiers("+$qualifiers")
        RuntimeEnvironment.setFontScale(font)
        SampleTheme.use(context, corner)
    }

    @Test fun long() { if (edge) { app(data = Sample.extreme); shoot("long_month") } }
    @Test fun longEnd() { if (edge) { app(data = Sample.extreme); scrollTo("One-off payments"); shoot("long_month_end") } }
    @Test fun longCards() { if (edge) { app(Tab.Cards, Sample.extreme); shoot("long_cards") } }
    @Test fun largeMonth() { if (edge) { hard("en-rUS", 2f); app(); shoot("large_month") } }
    @Test fun largePlan() { if (edge) { hard("en-rUS", 2f); app(Tab.Plan); shoot("large_plan") } }
    @Test fun largeAdd() { if (edge) { hard("en-rUS", 2f); app(); tapIcon("Add"); shoot("large_add") } }
    @Test fun ptMonth() { if (edge) { hard("pt-rBR"); app(ym = Ym(2026, 9)); shoot("pt_month") } }
    @Test fun ptEnd() { if (edge) { hard("pt-rBR"); app(); scrollTo("Excluir Dez 2026"); shoot("pt_month_end") } }
    @Test fun ptCards() { if (edge) { hard("pt-rBR"); app(Tab.Cards); shoot("pt_cards") } }
    @Test fun ptPlan() { if (edge) { hard("pt-rBR"); app(Tab.Plan); shoot("pt_plan") } }
    @Test fun ptAdd() { if (edge) { hard("pt-rBR"); app(); tapIcon("Adicionar"); shoot("pt_add") } }
    @Test fun narrow() { if (edge) { hard("w320dp-h640dp"); app(); shoot("narrow_month") } }

    // The widget, on a plain wallpaper
    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    private fun widget(screen: String, size: DpSize) {
        val folder = File(context.cacheDir, "budget").apply { mkdirs() }
        Sample.data.save(folder)
        context.getSharedPreferences("tirelire", Context.MODE_PRIVATE).edit().putString("folder", folder.path).commit()
        val state = Hub::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(Hub)
        @Suppress("UNCHECKED_CAST")
        (state as kotlinx.coroutines.flow.MutableStateFlow<HubState>).value = HubState(folder, Sample.data)
        val views = runBlocking { TirelireWidget().compose(context, size = size) }
        val density = context.resources.displayMetrics.density
        ActivityScenario.launch(ComponentActivity::class.java).onActivity {
            val frame = FrameLayout(it).apply { setBackgroundColor(if (dark) 0xFF30343A.toInt() else 0xFFC9D2DC.toInt()) }
            frame.addView(views.apply(it, frame), FrameLayout.LayoutParams((size.width.value * density).toInt(), (size.height.value * density).toInt()))
            it.setContentView(frame)
            frame.getChildAt(0).captureRoboImage("src/test/screenshots/${screen}_$name.png")
        }.close()
    }
    @Test fun widgetSmall() = widget("widget", DpSize(350.dp, 170.dp))
    @Test fun widgetTall() = widget("widget_tall", DpSize(350.dp, 330.dp))

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0} corner={1}")
        fun cases() = listOf(arrayOf<Any>(false, 0), arrayOf<Any>(false, 24), arrayOf<Any>(true, 0), arrayOf<Any>(true, 24))
    }
}
