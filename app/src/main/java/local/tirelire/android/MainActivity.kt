package local.tirelire.android

import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import kotlinx.coroutines.launch
import local.escale.theme.EscaleTheme
import local.tirelire.core.Data
import local.tirelire.core.Ym

class MainActivity : ComponentActivity() {
    /** Set by the shortcut and the widget's +; read once by the UI. */
    private val pendingAdd = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Hub.init(this)
        publishShortcut()
        pendingAdd.value = intent?.action == ACTION_ADD
        setContent { EscaleTheme { Root(pendingAdd) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_ADD) pendingAdd.value = true
    }

    /** "Add card purchase" on a long press of the icon (and in launcher search). */
    private fun publishShortcut() {
        val sm = getSystemService(ShortcutManager::class.java) ?: return
        val add = ShortcutInfo.Builder(this, "add_purchase")
            .setShortLabel(getString(R.string.add_purchase))
            .setLongLabel(getString(R.string.add_card_purchase))
            .setIcon(Icon.createWithResource(this, R.mipmap.ic_shortcut_add))
            .setIntent(Intent(this, MainActivity::class.java).setAction(ACTION_ADD).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
            .build()
        sm.dynamicShortcuts = listOf(add)
    }

    companion object {
        const val ACTION_ADD = "local.tirelire.action.ADD"
        const val ACTION_MONTH = "local.tirelire.action.MONTH"
    }
}

enum class Tab(@StringRes val label: Int, val icon: Int) {
    Month(R.string.tab_month, R.drawable.sym_calendar_month),
    Cards(R.string.tab_cards, R.drawable.sym_credit_card),
    Plan(R.string.tab_plan, R.drawable.sym_monitoring),
}

@Composable
private fun Root(pendingAdd: MutableState<Boolean>) {
    var allFiles by remember { mutableStateOf(Environment.isExternalStorageManager()) }
    LifecycleResumeEffect(Unit) {
        allFiles = Environment.isExternalStorageManager()
        if (allFiles) Hub.start()
        onPauseOrDispose {}
    }
    val state by Hub.state.collectAsStateWithLifecycle()
    when {
        !allFiles -> PermissionScreen()
        state.data == null && state.error == null && !state.folder.isDirectory -> FolderScreen(state.folder)
        else -> App(state, pendingAdd)
    }
}

/** A first step before there is a budget to show, laid out as an empty screen. */
@Composable
private fun Setup(title: String, text: String, content: @Composable ColumnScope.() -> Unit) = Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainer) {
    Box(Modifier.safeDrawingPadding().imePadding(), Alignment.Center) {
        Column(Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BigSymbol(R.drawable.sym_folder_open)
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(
                text, Modifier.padding(top = 8.dp, bottom = 24.dp), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

@Composable
internal fun PermissionScreen() {
    val context = LocalContext.current
    Setup(stringResource(R.string.allow_title), stringResource(R.string.allow_text)) {
        MainButton(stringResource(R.string.allow), Modifier.fillMaxWidth()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}")))
        }
    }
}

@Composable
internal fun FolderScreen(folder: File) {
    var path by rememberSaveable { mutableStateOf(folder.path) }
    Setup(stringResource(R.string.folder_title), stringResource(R.string.folder_text, folder.path)) {
        TextInput(path, { path = it }, stringResource(R.string.folder))
        MainButton(stringResource(R.string.folder_use), Modifier.fillMaxWidth()) { Hub.setFolder(File(path.trim())) }
        MainButton(stringResource(R.string.folder_start), Modifier.fillMaxWidth(), tonal = true) { Hub.setFolder(File(path.trim())); Hub.startEmpty() }
    }
}

/** True until the list is scrolled down, and again when it goes back up: the + must not cover amounts for long. */
private class ShowOnScrollUp : NestedScrollConnection {
    var shown by mutableStateOf(true)
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available.y < -4) shown = false else if (available.y > 4) shown = true
        return Offset.Zero
    }
}

@Composable
internal fun App(state: HubState, pendingAdd: MutableState<Boolean>, startTab: Tab = Tab.Month, startYm: Ym = Ym.today()) {
    var tab by rememberSaveable { mutableStateOf(startTab) }
    var ymText by rememberSaveable { mutableStateOf(startYm.toString()) }
    val ym = Ym.parse(ymText) ?: Ym.today()
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var cardTab by rememberSaveable { mutableStateOf(0) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val res = LocalResources.current
    val add = remember { ShowOnScrollUp() }
    val data = state.data
    val covered = settings || sheet?.isPage == true

    LaunchedEffect(pendingAdd.value, data) {
        if (pendingAdd.value && data != null) {
            pendingAdd.value = false
            sheet = Sheet.Add(ym)
        }
    }

    /** Apply a change and offer to undo it. */
    val act: Act = { message, f ->
        scope.launch {
            val saved = Hub.change(f)
            snack.currentSnackbarData?.dismiss()
            if (!saved) {
                snack.showSnackbar(res.getString(R.string.not_saved))
                return@launch
            }
            val r = snack.showSnackbar(message, actionLabel = res.getString(R.string.undo), duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed && !Hub.undo()) snack.showSnackbar(res.getString(R.string.not_undone))
        }
    }
    val setYm: (Ym) -> Unit = { ymText = it.toString() }
    val show: (Tab) -> Unit = { tab = it; add.shown = true }

    Scaffold(
        // A page over the tabs hides them from a screen reader too.
        if (covered) Modifier.clearAndSetSemantics {} else Modifier,
        snackbarHost = { SnackbarHost(snack) { Snackbar(it, shape = MaterialTheme.shapes.medium) } },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            val menu = listOf(MenuAction(stringResource(R.string.settings), R.drawable.sym_settings) { settings = true })
            if (tab == Tab.Plan) TopBar(stringResource(R.string.tab_plan), { Sym(tab.icon, tint = MaterialTheme.colorScheme.onSurfaceVariant) }) { MoreMenu(menu) }
            else TopBar(
                if (tight()) ym.short(res) else ym.full(res),
                {
                    // Away from the current month the calendar goes back to it.
                    if (ym == Ym.today()) Sym(R.drawable.sym_calendar_month, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    else IconButton({ setYm(Ym.today()) }) { Sym(R.drawable.sym_today, stringResource(R.string.current_month), tint = MaterialTheme.colorScheme.primary) }
                },
            ) {
                IconButton({ setYm(ym.prev()) }) { Sym(R.drawable.sym_chevron_left, stringResource(R.string.previous_month)) }
                IconButton({ setYm(ym.next()) }) { Sym(R.drawable.sym_chevron_right, stringResource(R.string.next_month)) }
                MoreMenu(menu)
            }
        },
        bottomBar = { BottomTabs(tab, show) },
        floatingActionButton = {
            AnimatedVisibility(add.shown && data != null && state.error == null && tab != Tab.Plan, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                FloatingActionButton({ sheet = Sheet.Add(ym, if (tab == Tab.Cards) data?.cards?.getOrNull(cardTab)?.name else null) }) {
                    Sym(R.drawable.sym_add, stringResource(R.string.add))
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().nestedScroll(add)) {
            state.error?.let {
                Box(Modifier.padding(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 8.dp)) { StatusCard(R.drawable.sym_error, it + "\n" + stringResource(R.string.error_blocked), error = true) }
            }
            if (data == null) return@Column
            when (tab) {
                Tab.Month -> MonthScreen(data, ym, { sheet = it }, act)
                Tab.Cards -> CardsScreen(data, ym, cardTab, { cardTab = it }, { sheet = it }, act)
                Tab.Plan -> PlanScreen(data, { setYm(it); show(Tab.Month) }, { sheet = it })
            }
        }
    }
    if (settings) SettingsPage(data, state.folder, { settings = false }) { sheet = it }
    sheet?.let { if (it == Sheet.Folder) FolderDialog(state.folder) { sheet = null } else if (data != null) SheetHost(data, it, { sheet = null }, act) }
}
