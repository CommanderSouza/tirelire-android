// SPDX-License-Identifier: GPL-3.0-or-later
package local.tirelire.android

import android.content.ComponentName
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import local.escale.theme.EscaleTheme
import local.tirelire.core.Data
import local.tirelire.core.EntryKind
import local.tirelire.core.Money
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** What is done on the screens reaches the files, in a scratch folder with the made-up budget. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
class ChangesTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val folder by lazy { File(context.cacheDir, "changes").apply { mkdirs() } }
    private lateinit var scenario: ActivityScenario<ComponentActivity>
    private val files get() = Data.load(folder)
    private val month get() = files.months.getValue(Sample.month)

    @Before
    fun setUp() {
        SampleTheme.use(context, 0)
        shadowOf(context.packageManager).addActivityIfNotPresent(ComponentName(context, ComponentActivity::class.java))
        Sample.data.save(folder)
        Hub.init(context)
        Hub.setFolder(folder)
        rule.waitUntil(5000) { Hub.state.value.data != null }
        val add = mutableStateOf(false)
        scenario = ActivityScenario.launch(ComponentActivity::class.java).onActivity {
            it.setContent {
                val state by Hub.state.collectAsState()
                EscaleTheme { App(state, add, Tab.Month, Sample.month) }
            }
        }
        rule.waitForIdle()
    }

    @After
    fun tearDown() = scenario.close()

    private fun scrollTo(text: String) = rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
    private fun tapIcon(description: String) = rule.onNodeWithContentDescription(description).performClick()
    private fun until(done: () -> Boolean) = rule.waitUntil(5000) { done() }

    @Test
    fun addAndUndo() {
        tapIcon("Add")
        rule.onNodeWithText("Amount").performTextInput("89,90")
        rule.onNodeWithText("Name").performTextInput("Books")
        rule.onNodeWithText("Market").performClick()
        rule.onNodeWithText("Ana").performScrollTo().performClick()
        rule.onNodeWithText("Their share %").performScrollTo().performTextInput("25")
        tapIcon("Add")
        until { month.any { it.name == "Books" } }
        val e = month.last()
        check(e.kind == EntryKind.Spend && e.amount == Money(8990) && e.card == "Market" && e.owedBy == "Ana" && e.share == 25.0) { e }
        until { rule.onNodeWithText("Undo").isDisplayed() }
        rule.onNodeWithText("Undo").performClick()
        until { month.none { it.name == "Books" } }
    }

    @Test
    fun instalments() {
        tapIcon("Add")
        rule.onNodeWithText("Amount").performTextInput("300")
        rule.onNodeWithText("Name").performTextInput("Desk")
        rule.onNodeWithText("Instalments").performScrollTo().performTextInput("3")
        rule.onNodeWithText("Amount is the total").performScrollTo().performClick()
        tapIcon("Add")
        until { files.fixed.any { it.name == "Desk" } }
        val f = files.fixed.last()
        check(f.amount == Money(10000) && f.months == 3 && f.start == Sample.month && f.card == "Travel") { f }
    }

    @Test
    fun markEditDelete() {
        tapIcon("Salary: Received")
        until { month.any { it.kind == EntryKind.Received && it.name == "Salary" && it.paid } }
        scrollTo("Delete Dec 2026") // clear of the snackbar
        rule.onNodeWithText("Dentist").performClick()
        rule.onNodeWithText("Dentist").performTextReplacement("Doctor")
        rule.onNodeWithText("Bill").performClick()
        tapIcon("Save")
        until { month.any { it.name == "Doctor" && it.kind == EntryKind.Bill && it.amount == Money(32000) && it.due == 18 } }
        scrollTo("Delete Dec 2026")
        rule.onNodeWithText("Doctor").performClick()
        tapIcon("Delete")
        until { month.none { it.name == "Doctor" } }
    }

    @Test
    fun payslipKinds() {
        rule.onNodeWithText("Plan").performClick()
        rule.onNodeWithText("Payslip").performClick()
        rule.onNodeWithText("Pension").performClick()
        rule.onNodeWithText("5%").performTextReplacement("7,5%")
        rule.onNodeWithText("Tax-free pay").performClick()
        tapIcon("Save")
        until { files.payslip.first { it.name == "Pension" }.let { it.kind.key == "taxfree" && it.amount?.toFile() == "7.5%" } }
    }

    @Test
    fun takeOutOfSavings() {
        rule.onNodeWithText("Plan").performClick()
        rule.onNodeWithText("Put in or take out").performClick()
        rule.onNodeWithText("Take out").performClick()
        rule.onNodeWithText("Amount").performTextInput("50")
        tapIcon("Save")
        until { files.savings.any { it.amount == Money(-5000) } }
    }
}
