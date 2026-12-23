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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import kotlinx.coroutines.launch
import local.escale.theme.EscaleTheme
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
            .setShortLabel("Add purchase")
            .setLongLabel("Add card purchase")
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

enum class Tab(val label: String, val icon: Int) {
    Month("Month", R.drawable.sym_calendar_month),
    Cards("Cards", R.drawable.sym_credit_card),
    Plan("Plan", R.drawable.sym_monitoring),
}

@Composable
private fun Root(pendingAdd: androidx.compose.runtime.MutableState<Boolean>) {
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

@Composable
private fun Setup(title: String, text: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(R.drawable.sym_savings_fill1), null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(24.dp))
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        content()
    }
}

@Composable
private fun PermissionScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    Setup(
        "Allow file access",
        "Tirelire keeps your budget in a folder of CSV files that Navette syncs with the computer. " +
            "To read and write them, it needs All files access.",
    ) {
        Button({
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}")),
            )
        }, Modifier.height(48.dp), shape = MaterialTheme.shapes.medium) { Text("Allow") }
    }
}

@Composable
private fun FolderScreen(folder: File) {
    var path by rememberSaveable { mutableStateOf(folder.path) }
    Setup(
        "Choose the folder",
        "The folder with Tirelire's files, as Navette syncs it from the computer. " +
            "${folder.path} does not exist.",
    ) {
        OutlinedTextField(path, { path = it }, Modifier.fillMaxWidth(), label = { Text("Folder") }, singleLine = true)
        Spacer(Modifier.height(16.dp))
        Button({ Hub.setFolder(File(path.trim())) }, Modifier.fillMaxWidth().height(48.dp), shape = MaterialTheme.shapes.medium) { Text("Use this folder") }
        Spacer(Modifier.height(8.dp))
        FilledTonalButton({ Hub.setFolder(File(path.trim())); Hub.startEmpty() }, Modifier.fillMaxWidth().height(48.dp), shape = MaterialTheme.shapes.medium) { Text("Start empty here") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun App(state: HubState, pendingAdd: androidx.compose.runtime.MutableState<Boolean>, startTab: Tab = Tab.Month, startYm: Ym = Ym.today()) {
    var tab by rememberSaveable { mutableStateOf(startTab) }
    var ymText by rememberSaveable { mutableStateOf(startYm.toString()) }
    val ym = Ym.parse(ymText) ?: Ym.today()
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var cardTab by rememberSaveable { mutableStateOf(0) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val data = state.data

    LaunchedEffect(pendingAdd.value, data) {
        if (pendingAdd.value && data != null) {
            pendingAdd.value = false
            sheet = Sheet.Add(ym)
        }
    }

    /** Apply a change and offer to undo it. */
    val act: (String, (local.tirelire.core.Data) -> local.tirelire.core.Data) -> Unit = { message, f ->
        scope.launch {
            val saved = Hub.change(f)
            snack.currentSnackbarData?.dismiss()
            if (!saved) {
                snack.showSnackbar("Not saved, as the files had changed: try again")
                return@launch
            }
            val r = snack.showSnackbar(message, actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Short)
            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed && !Hub.undo()) snack.showSnackbar("Not undone, as the files had changed")
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        bottomBar = {
            NavigationBar {
                for (t in Tab.entries) NavigationBarItem(t == tab, { tab = t }, { Sym(t.icon, null) }, label = { Text(t.label) })
            }
        },
        floatingActionButton = {
            if (data != null && state.error == null && tab != Tab.Plan) {
                FloatingActionButton({
                    val card = if (tab == Tab.Cards) data.cards.getOrNull(cardTab)?.name else null
                    sheet = Sheet.Add(ym, card)
                }) { Sym(R.drawable.sym_add, "Add") }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            state.error?.let { ErrorBanner(it) }
            if (data == null) return@Column
            val setYm: (Ym) -> Unit = { ymText = it.toString() }
            when (tab) {
                Tab.Month -> MonthScreen(data, ym, setYm, { sheet = it }, act)
                Tab.Cards -> CardsScreen(data, ym, setYm, cardTab, { cardTab = it }, { sheet = it }, act)
                Tab.Plan -> PlanScreen(data, { setYm(it); tab = Tab.Month }, { sheet = it }, act)
            }
        }
    }
    if (data != null) sheet?.let { SheetHost(data, it, { sheet = null }, { sheet = it }, act) }
}

@Composable
private fun ErrorBanner(text: String) {
    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
        androidx.compose.foundation.layout.Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Sym(R.drawable.sym_error, null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.size(12.dp))
            Text(
                "$text\nNothing is saved until this is fixed.",
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
