@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.killersparrow1.clashtrackers

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.saveable.rememberSaveable
import com.killersparrow1.clashtrackers.ui.SplashOverlay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.killersparrow1.clashtrackers.core.AppSettings
import com.killersparrow1.clashtrackers.core.AppState
import com.killersparrow1.clashtrackers.core.SyncLog
import com.killersparrow1.clashtrackers.core.WidgetModelBuilder
import com.killersparrow1.clashtrackers.data.Names
import com.killersparrow1.clashtrackers.data.StateRepository
import com.killersparrow1.clashtrackers.data.Times
import com.killersparrow1.clashtrackers.data.WidgetTexts
import com.killersparrow1.clashtrackers.sync.SyncRunner
import com.killersparrow1.clashtrackers.ui.ClashTrackersContent
import com.killersparrow1.clashtrackers.ui.PlayerNameDialog
import com.killersparrow1.clashtrackers.ui.GoldPassDialog
import com.killersparrow1.clashtrackers.core.GoldPassLogic
import com.killersparrow1.clashtrackers.sync.GoldPassStore
import com.killersparrow1.clashtrackers.sync.ClipboardAutoSync
import androidx.lifecycle.lifecycleScope
import com.killersparrow1.clashtrackers.ui.theme.ClashTimerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.killersparrow1.clashtrackers.ui.theme.AppLookStore.wrap(com.killersparrow1.clashtrackers.locale.LanguageManager.wrap(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        syncRequestHandled = savedInstanceState != null // a recreated activity must not repeat the widget's sync
        // Opened from the Next upgrades widget: go to the Upgrades tab (a recreated activity stays where it was).
        if (savedInstanceState == null) intent?.getStringExtra(EXTRA_OPEN_TAB)?.let { com.killersparrow1.clashtrackers.ui.NavRequest.page = it }
        // The start-up animation plays on a fresh launch only (not after a rotation or a process restore).
        val playSplash = savedInstanceState == null
        com.killersparrow1.clashtrackers.update.UpdateCheckJob.sync(this) // background check for new releases (follows the same switch)
        // Game data and event dates come from the internet: say so when there is no connection (fresh launch only).
        if (savedInstanceState == null && !com.killersparrow1.clashtrackers.update.Connectivity.isOnline(this)) {
            android.widget.Toast.makeText(this, R.string.offline_toast, android.widget.Toast.LENGTH_LONG).show()
        }
        setContent {
            ClashTimerTheme {
                var splash by rememberSaveable { mutableStateOf(playSplash) }
                Box(Modifier.fillMaxSize()) {
                    ClashTimersApp()
                    com.killersparrow1.clashtrackers.ui.SnowfallOverlay()
                    com.killersparrow1.clashtrackers.ui.CheckInGate()
                    AnimatedVisibility(visible = splash, exit = fadeOut()) { SplashOverlay { splash = false } }
                }
            }
        }
    }

    /** Notes where a finger is, for the snowfall to move around, and passes the touch on untouched. */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE -> {
                com.killersparrow1.clashtrackers.ui.SnowTouch.x = ev.rawX
                com.killersparrow1.clashtrackers.ui.SnowTouch.y = ev.rawY
                com.killersparrow1.clashtrackers.ui.SnowTouch.down = true
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> com.killersparrow1.clashtrackers.ui.SnowTouch.down = false
        }
        return super.dispatchTouchEvent(ev)
    }

    /** Set when the widget's Sync button opened the app: the user asked for a sync, whatever the auto-sync switch says. */
    private var syncRequested = false

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        syncRequested = intent.getBooleanExtra(EXTRA_SYNC_NOW, false)
        intent.getStringExtra(EXTRA_OPEN_TAB)?.let { com.killersparrow1.clashtrackers.ui.NavRequest.page = it }
    }

    /** Android 10+ only lets the focused app read the clipboard, so the check waits for window focus. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        if (intent?.getBooleanExtra(EXTRA_SYNC_NOW, false) == true && !syncRequestHandled) {
            syncRequested = true
            syncRequestHandled = true
        }
        if (syncRequested) {
            syncRequested = false
            val text = SyncRunner.readClipboard(this)
            ClipboardAutoSync.markUsed(this, text)
            lifecycleScope.launch {
                val r = runCatching { SyncRunner.sync(this@MainActivity, text, "widget") }.getOrNull()
                if (r != null && !r.ok) android.widget.Toast.makeText(this@MainActivity, r.message, android.widget.Toast.LENGTH_LONG).show()
            }
            return
        }
        // Switched off: do not even read the clipboard (reading it makes Android show "pasted from clipboard").
        if (!ClipboardAutoSync.enabled(this)) return
        val clip = ClipboardAutoSync.pending(this, SyncRunner.readClipboard(this)) ?: return
        ClipboardAutoSync.markUsed(this, clip)
        lifecycleScope.launch { runCatching { SyncRunner.sync(this@MainActivity, clip, "auto") } }
    }

    private var syncRequestHandled = false

    companion object {
        const val EXTRA_SYNC_NOW = "sync_now"
        /** A tab to open, such as [TAB_UPGRADES]. */
        const val EXTRA_OPEN_TAB = "open_tab"
        const val TAB_UPGRADES = "upgrades"
    }
}

private data class ScreenData(val state: AppState, val settings: AppSettings, val log: SyncLog)
private sealed interface LoadState {
    data object Loading : LoadState
    data class Ready(val data: ScreenData) : LoadState
    data class Failed(val message: String) : LoadState
}

@Composable
private fun ClashTimersApp() {
    val context = LocalContext.current
    val repo = remember { StateRepository(context) }
    val names = remember { Names.get(context) }
    val times = remember { Times.get(context) }
    val widgetText = remember { WidgetTexts.get(context) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var retry by remember { mutableIntStateOf(0) }

    // Accounts synced before the Town Hall picture existed get their level filled in once.
    LaunchedEffect(Unit) { repo.backfillTownHall() }
    val accounts by repo.accounts.collectAsStateWithLifecycle(initialValue = emptyList())
    val selectedTag by repo.selectedAccountTag.collectAsStateWithLifecycle(initialValue = null)

    val dataFlow = remember(repo, retry) {
        combine(repo.state, repo.settings, repo.syncLog, ::ScreenData)
            .map<ScreenData, LoadState> { LoadState.Ready(it) }
            .catch { emit(LoadState.Failed(it.message ?: "Could not read saved village data.")) }
    }
    val loadState by dataFlow.collectAsStateWithLifecycle(initialValue = LoadState.Loading)
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis() / 1000
                delay(1_000)
            }
        }
    }
    var busy by remember { mutableStateOf(false) }

    when (val loaded = loadState) {
        LoadState.Loading -> Surface {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                LoadingIndicator()
                Text("Loading your village…", Modifier.padding(top = 16.dp))
            }
        }
        is LoadState.Failed -> Surface {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                Text("Could not load your village", style = MaterialTheme.typography.titleLarge)
                Text(loaded.message)
                Button(onClick = { retry++ }) { Text("Try again") }
            }
        }
        is LoadState.Ready -> {
            val (state, settings, log) = loaded.data
            val goldPass = remember(selectedTag, GoldPassStore.version) { GoldPassStore.reduction(context, selectedTag) }
            val model = remember(state, settings, now, goldPass) { WidgetModelBuilder.build(state, settings, names, times, now, selectedTag ?: "", text = widgetText, goldPass = goldPass) }
            val changeSettings: ((AppSettings) -> AppSettings) -> Unit = { change ->
                scope.launch {
                    try {
                        repo.updateSettings(change)
                        SyncRunner.refreshWidgets(context, "app")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        snackbar.showSnackbar("Could not finish updating settings: ${e.message}")
                    }
                }
            }
            val changeState: ((AppState) -> AppState) -> Unit = { change ->
                scope.launch {
                    try {
                        repo.modifyState(change)
                        SyncRunner.refreshWidgets(context, "app")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        snackbar.showSnackbar("Could not update boosts or events: ${e.message}")
                    }
                }
            }
            val month = GoldPassLogic.monthKey(now)
            var goldPassOpen by remember { mutableStateOf(false) }
            LaunchedEffect(selectedTag, month, GoldPassStore.version, settings.needsPlayerName, state.export != null) {
                if (!settings.needsPlayerName && state.export != null &&
                    GoldPassLogic.needsAsk(GoldPassStore.answer(context, selectedTag).month, month, GoldPassStore.askMonthly(context))
                ) goldPassOpen = true
            }
            if (goldPassOpen) {
                GoldPassDialog(
                    initial = GoldPassStore.answer(context, selectedTag),
                    onSave = { gold, b, r ->
                        GoldPassStore.save(context, selectedTag, month, gold, b, r)
                        goldPassOpen = false
                        scope.launch { SyncRunner.refreshWidgets(context, "app") }
                    },
                    onLater = { goldPassOpen = false },
                )
            }
            if (settings.needsPlayerName && state.export != null) {
                val answer = { name: String -> changeSettings { it.copy(playerName = name) } }
                PlayerNameDialog(null, true, onDone = answer, onDismiss = { answer("") })
            }
            ClashTrackersContent(
                state = state,
                settings = settings,
                model = model,
                log = log,
                accounts = accounts,
                selectedTag = selectedTag,
                now = now,
                timesCount = times.size,
                busy = busy,
                onSync = {
                    if (!busy) {
                        busy = true
                        val clipboard = SyncRunner.readClipboard(context)
                        ClipboardAutoSync.markUsed(context, clipboard)
                        scope.launch {
                            try {
                                SyncRunner.sync(context, clipboard, "app")
                                now = System.currentTimeMillis() / 1000
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                snackbar.showSnackbar("Could not finish syncing: ${e.message}")
                            } finally {
                                busy = false
                            }
                        }
                    }
                },
                onSettingsChange = changeSettings,
                onStateChange = changeState,
                onSelectAccount = { tag -> scope.launch { repo.selectAccount(tag) } },
                onRenameAccount = { tag, name -> scope.launch { repo.renameAccount(tag, name) } },
                onDeleteAccount = { tag -> scope.launch { repo.deleteAccount(tag); SyncRunner.refreshWidgets(context, "app") } },
                snackbarHost = snackbar,
            )
        }
    }
}
