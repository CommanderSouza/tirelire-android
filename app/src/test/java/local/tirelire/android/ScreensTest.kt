// SPDX-License-Identifier: GPL-3.0-or-later
package local.tirelire.android

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import local.escale.theme.EscaleTheme
import local.tirelire.core.Data
import local.tirelire.core.Ym
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The three tabs with the made-up test data, drawn on the JVM in light and dark and with Escale's
 * square and round corners. `gradle :app:recordRoborazziDebug` redraws src/test/screenshots.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
class ScreensTest(private val dark: Boolean, private val corner: Int) {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val name = (if (dark) "dark" else "light") + "_r$corner"
    private val folder = listOf(File("../testdata/data"), File("testdata/data")).first { it.isDirectory }

    @Before
    fun setUp() {
        if (dark) RuntimeEnvironment.setQualifiers("+night")
        SampleTheme.use(context, corner)
    }

    private fun shoot(tab: Tab) = captureRoboImage("src/test/screenshots/${tab.name.lowercase()}_$name.png") {
        EscaleTheme { App(HubState(folder, Data.load(folder)), mutableStateOf(false), tab, Ym(2026, 12)) }
    }

    @Test fun month() = shoot(Tab.Month)
    @Test fun cards() = shoot(Tab.Cards)
    @Test fun plan() = shoot(Tab.Plan)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0} corner={1}")
        fun cases() = listOf(arrayOf<Any>(false, 0), arrayOf<Any>(false, 24), arrayOf<Any>(true, 0), arrayOf<Any>(true, 24))
    }
}
