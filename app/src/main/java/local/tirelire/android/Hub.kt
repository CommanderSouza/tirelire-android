package local.tirelire.android

import android.content.Context
import android.os.Environment
import android.os.FileObserver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import local.tirelire.core.Data
import local.tirelire.core.DataError
import java.io.File

/** What the screens show: the data (null until loaded), or why it cannot be used. */
data class HubState(
    val folder: File,
    val data: Data? = null,
    /** A file failed to load or save; nothing is written until it is fixed. */
    val error: String? = null,
    val canUndo: Boolean = false,
)

/**
 * The app's single source of truth. Every change replaces the immutable [Data], is saved at
 * once (only changed files, each atomically), and can be undone. Changes from elsewhere (Navette
 * bringing an edit from the desktop) are picked up by watching the folder.
 */
object Hub {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val io = Mutex()
    private val undo = ArrayDeque<Data>()
    private var observer: FileObserver? = null
    private var reloadJob: Job? = null

    private val _state = MutableStateFlow(HubState(defaultFolder()))
    val state: StateFlow<HubState> = _state

    fun defaultFolder() = File(Environment.getExternalStorageDirectory(), "Cloud/Documents/Tirelire")

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        val saved = prefs().getString("folder", null)
        _state.value = HubState(if (saved != null) File(saved) else defaultFolder())
    }

    private fun prefs() = app.getSharedPreferences("tirelire", Context.MODE_PRIVATE)

    fun setFolder(folder: File) {
        prefs().edit().putString("folder", folder.path).apply()
        undo.clear()
        _state.value = HubState(folder)
        start()
    }

    /** Load the folder and watch it. Safe to call again (on resume). */
    fun start() {
        reload()
        watch()
    }

    fun reload() {
        scope.launch {
            io.withLock {
                val folder = _state.value.folder
                try {
                    val data = Data.load(folder)
                    if (data != _state.value.data || _state.value.error != null) {
                        show(data)
                    }
                } catch (e: DataError) {
                    _state.update { it.copy(error = e.message) }
                } catch (e: Exception) {
                    _state.update { it.copy(error = app.getString(R.string.error_read, folder.path, e.message)) }
                }
            }
        }
    }

    private fun watch() {
        observer?.stopWatching()
        val folder = _state.value.folder
        val months = File(folder, Data.MONTHS_DIR)
        val mask = FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO or FileObserver.DELETE or FileObserver.CREATE
        observer = object : FileObserver(listOf(folder, months), mask) {
            override fun onEvent(event: Int, path: String?) {
                if (path == null || !path.endsWith(".csv")) return
                // Navette writes several files in a row: reload once they settle.
                reloadJob?.cancel()
                reloadJob = scope.launch { delay(600); reload() }
            }
        }.also { it.startWatching() }
    }

    /**
     * Apply a change, save it and remember the previous state for undo. True once it is in the
     * files; false when it could not be saved, and the screens then show what the files hold.
     */
    suspend fun change(f: (Data) -> Data): Boolean = withContext(Dispatchers.IO) {
        io.withLock {
            val s = _state.value
            val before = s.data
            if (before == null || s.error != null) return@withLock false
            val after = f(before)
            if (after == before) return@withLock true
            if (!save(before, after)) return@withLock false
            undo.addLast(before)
            while (undo.size > 50) undo.removeFirst()
            _state.update { it.copy(canUndo = true) }
            true
        }
    }

    suspend fun undo(): Boolean = withContext(Dispatchers.IO) {
        io.withLock {
            val now = _state.value.data
            val previous = undo.lastOrNull()
            if (now == null || previous == null || !save(now, previous)) return@withLock false
            undo.removeLast()
            _state.update { it.copy(canUndo = undo.isNotEmpty()) }
            true
        }
    }

    /** Show what the files hold after a change from elsewhere; undoing past it would undo that too. */
    private suspend fun show(data: Data) {
        if (data != _state.value.data) undo.clear()
        _state.update { it.copy(data = data, error = null, canUndo = undo.isNotEmpty()) }
        Widget.refresh(app)
    }

    private suspend fun save(before: Data, after: Data): Boolean {
        val folder = _state.value.folder
        try {
            val found = Data.load(folder)
            if (found != before) { // another device's edit arrived meanwhile: show it, never write over it
                show(found)
                return false
            }
            after.save(folder, before)
        } catch (e: Exception) {
            _state.update { it.copy(error = app.getString(R.string.error_save, e.message)) }
            return false
        }
        _state.update { it.copy(data = after) }
        Widget.refresh(app)
        return true
    }

    /** Create the folder and an empty data set in it. */
    fun startEmpty() {
        scope.launch {
            io.withLock {
                val folder = _state.value.folder
                folder.mkdirs()
                Data().save(folder)
            }
            start()
        }
    }
}
