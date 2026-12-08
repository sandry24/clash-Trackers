@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.killersparrow1.clashtrackers.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import com.killersparrow1.clashtrackers.R
import com.killersparrow1.clashtrackers.core.SyncLog
import com.killersparrow1.clashtrackers.data.StateRepository
import com.killersparrow1.clashtrackers.sync.SyncRunner
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.killersparrow1.clashtrackers.sync.AppIcon
import com.killersparrow1.clashtrackers.sync.ClipboardAutoSync
import com.killersparrow1.clashtrackers.sync.GoldPassStore

/** Hidden developer options. Opened by tapping the Support tab 11 times in 4 seconds; leaving the page hides it again. */
@Composable
fun DeveloperOptionsScreen(selectedTag: String?, log: SyncLog, onClose: () -> Unit, onTestCommunity: () -> Unit = {}, onTestBlurAdvice: () -> Unit = {}, onTestVillageMaxed: () -> Unit = {}, onTestWinterOffer: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onClose)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = { Text("Developer options") },
                    navigationIcon = { TextButton(onClick = onClose) { Text("Back") } },
                )
            },
        ) { padding ->
            Column(
                Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    "For testing. Some options are experimental and can restart the app.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )

                GroupLabel("Test popups and alerts")
                CollapsibleCard("Popups", "dev_popups") {
                    Text("Each button shows the popup now, whatever the schedule says. Look only: nothing is saved or marked as seen.", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onTestCommunity, modifier = Modifier.fillMaxWidth()) { Text("Community popup (monthly)") }
                    OutlinedButton(onClick = onTestBlurAdvice, modifier = Modifier.fillMaxWidth()) { Text("Scroll blur suggestion") }
                    OutlinedButton(onClick = onTestVillageMaxed, modifier = Modifier.fillMaxWidth()) { Text("Village Maxed celebration") }
                    OutlinedButton(onClick = onTestWinterOffer, modifier = Modifier.fillMaxWidth()) { Text("Holiday theme offer (Yes really switches)") }
                }

                CollapsibleCard("Sample alerts", "dev_alerts") {
                    var info by remember { mutableStateOf("") }
                    val n = com.killersparrow1.clashtrackers.notify.Notifier
                    Text("Posts the alert for the next-finishing upgrade in your selected village. If there is none of that kind, a fixed sample is sent instead.", style = MaterialTheme.typography.bodySmall)
                    listOf(
                        Triple("Send builder free notification", com.killersparrow1.clashtrackers.core.JobCategory.BUILDER, "Builder free: Inferno Tower"),
                        Triple("Send lab free notification", com.killersparrow1.clashtrackers.core.JobCategory.LAB, "Lab free"),
                        Triple("Send pet house free notification", com.killersparrow1.clashtrackers.core.JobCategory.PET, "Pet house free"),
                    ).forEachIndexed { i, (label, category, sampleTitle) ->
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val real = runCatching { n.testWithVillage(context, category) }.getOrDefault(false)
                                    if (!real) n.test(context, n.CHANNEL_QUIET, sampleTitle, 7290 + i)
                                    info = if (real) "Sent with your village's data." else "No upgrade of that kind in the saved village, so the fixed sample was sent."
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(label) }
                    }
                    if (info.isNotEmpty()) Text(info, style = MaterialTheme.typography.bodySmall)
                }

                CollapsibleCard("Notification sound check", "dev_sound") {
                    var blocked by remember { mutableStateOf(false) }
                    Text(
                        "Send posts a real notification on that channel, so it plays at the volume and Do Not Disturb rules of that channel. " +
                            "Play previews the sound file itself at media volume.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    fun play(res: Int) {
                        runCatching {
                            android.media.MediaPlayer.create(context, res)?.apply {
                                setOnCompletionListener { it.release() }
                                start()
                            }
                        }
                    }
                    fun raw(name: String) = context.resources.getIdentifier(name, "raw", context.packageName)
                    val n = com.killersparrow1.clashtrackers.notify.Notifier
                    // (label, channel to send on or null, sound file)
                    val rows = listOf(
                        Triple("Event alert (Clan Games, Raid, CWL, season)", "events", "event_sound"),
                        Triple("Upgrade finished: notification volume", n.CHANNEL_QUIET, "finish_sound"),
                        Triple("Upgrade finished: alarm volume, passes Do Not Disturb", n.CHANNEL_ID, "finish_sound"),
                        Triple("Clock Tower ready: notification volume", n.CHANNEL_CLOCK_QUIET, "clock_tower_ready"),
                        Triple("Clock Tower ready: alarm volume, passes Do Not Disturb", n.CHANNEL_CLOCK, "clock_tower_ready"),
                    )
                    rows.forEachIndexed { i, (label, channel, file) ->
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                blocked = !(if (channel == "events") com.killersparrow1.clashtrackers.notify.EventAlerts.test(context)
                                else n.test(context, channel, label, 7201 + i))
                            }) { Text("Send") }
                            OutlinedButton(onClick = { play(raw(file)) }) { Text("Play file") }
                        }
                    }
                    Text("Title screen easter eggs (play only)", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("title_easter_egg", "title_easter_egg1", "title_easter_egg2", "title_easter_egg3")
                            .filter { raw(it) != 0 }
                            .forEachIndexed { i, f -> OutlinedButton(onClick = { play(raw(f)) }) { Text("${i + 1}") } }
                    }
                    if (blocked) Text(stringResource(R.string.ev_settings_blocked), style = MaterialTheme.typography.bodySmall)
                }


                GroupLabel("Seasonal")
                CollapsibleCard("Header decorations", "dev_decor") {
                    var decor by remember { mutableStateOf(com.killersparrow1.clashtrackers.widget.SeasonDecorGate.forced(context)) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        com.killersparrow1.clashtrackers.core.Decor.entries.forEach { d ->
                            FilterChip(
                                selected = decor == d,
                                onClick = {
                                    decor = if (decor == d) null else d
                                    com.killersparrow1.clashtrackers.widget.SeasonDecorGate.setForced(context, decor)
                                },
                                label = { Text(d.label) },
                            )
                        }
                    }
                    Text("Shows that decoration on the Home title now (tap again to clear). Takes effect within a minute or on reopening the app.", style = MaterialTheme.typography.bodySmall)
                }

                CollapsibleCard("Winter Village", "dev_winter") {
                    var forced by remember { mutableStateOf(com.killersparrow1.clashtrackers.widget.WinterVillageGate.forced(context)) }
                    SwitchRow("Pretend it is 20-26 December", forced) { on ->
                        forced = on
                        com.killersparrow1.clashtrackers.widget.WinterVillageGate.setForced(context, on)
                        scope.launch { runCatching { com.killersparrow1.clashtrackers.sync.SyncRunner.refreshWidgets(context.applicationContext, "winter") } }
                    }
                    Text("Offers Winter Village in the widget theme list and turns on snowfall and the snow on the tab bar. Turn it off to see the fall-back to the previous theme.", style = MaterialTheme.typography.bodySmall)
                }

                CollapsibleCard("Festival wishes", "dev_wishes") {
                    var showList by remember { mutableStateOf(false) }
                    var note by remember { mutableStateOf("") }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val prefs = com.killersparrow1.clashtrackers.notify.festival.FestivalStore(context).prefs()
                                note = sendFestivalNow(context, "christmas", java.time.LocalDate.now(), prefs, bypassQuiet = true)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Send a test festival wish") }
                    OutlinedButton(
                        onClick = { scope.launch { note = com.killersparrow1.clashtrackers.update.FestivalCatalogUpdater.refresh(context) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Fetch online wishes now") }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                runCatching { com.killersparrow1.clashtrackers.notify.festival.FestivalScheduler.reschedule(context) }
                                note = "Festival wishes re-planned."
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Re-plan festival wishes now") }
                    OutlinedButton(onClick = { showList = true }, modifier = Modifier.fillMaxWidth()) { Text("Upcoming wishes and Send now") }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val st = com.killersparrow1.clashtrackers.notify.festival.FestivalStore(context)
                                st.resetStyleAffinity()
                                st.setStopped(false)
                                com.killersparrow1.clashtrackers.notify.festival.FestivalScheduler.reschedule(context)
                                note = "Style learning reset and wishes switched back on."
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Reset style learning, undo Stop these") }
                    var wishDebug by remember { mutableStateOf(false) }
                    OutlinedButton(onClick = { wishDebug = true }, modifier = Modifier.fillMaxWidth()) { Text("Personality, behaviour and wish preview") }
                    if (wishDebug) WishDebugDialog { wishDebug = false }
                    if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
                    if (showList) {
                        val prefs by com.killersparrow1.clashtrackers.notify.festival.FestivalStore(context).prefsFlow.collectAsState(initial = com.killersparrow1.clashtrackers.core.festival.FestivalPrefs())
                        FestivalDebugDialog(prefs) { showList = false }
                    }
                }


                GroupLabel("App and data")
                CollapsibleCard("App icon", "dev_icon") {
                    var themed by remember { mutableStateOf(AppIcon.themed(context)) }
                    fun pick(value: Boolean) {
                        if (value == themed) return
                        themed = value
                        runCatching { AppIcon.setThemed(context, value) }
                    }
                    IconChoice("Follow my phone (default)", "Uses your phone's themed icons setting (Android 13+).", themed) { pick(true) }
                    IconChoice("Always colour", "The full colour icon, never tinted.", !themed) { pick(false) }
                    Text(
                        "Your launcher may take a few seconds to update and can briefly show both icons or close the app.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                CollapsibleCard("Gold Pass", "dev_gold") {
                    Text("Forget the saved Gold Pass answer for this village and ask again, as at the start of a new month.", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { GoldPassStore.reset(context, selectedTag) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Reset Gold Pass popup")
                    }
                }

                CollapsibleCard("Clipboard", "dev_clip") {
                    var autoClip by remember { mutableStateOf(ClipboardAutoSync.enabled(context)) }
                    SwitchRow(stringResource(R.string.settings_auto_clipboard), autoClip) { on ->
                        autoClip = on
                        ClipboardAutoSync.setEnabled(context, on)
                    }
                    Text(stringResource(R.string.settings_auto_clipboard_desc), style = MaterialTheme.typography.bodyMedium)
                }

                CollapsibleCard("Open a game link", "dev_link") {
                    var link by remember { mutableStateOf(CLASH_MORE_SETTINGS_LINK) }
                    var result by remember { mutableStateOf("") }
                    androidx.compose.material3.OutlinedTextField(
                        value = link,
                        onValueChange = { link = it; result = "" },
                        label = { Text("link.clashofclans.com link") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = { result = if (openGameLink(context, link)) "Opened" else "Nothing could open this link" },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Open") }
                    if (result.isNotEmpty()) Text(result, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "To try other parameters, for example one that scrolls to Export Data. Only https links are opened.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                CollapsibleCard("Game data log", "dev_datalog") {
                    var lines by remember { mutableStateOf(com.killersparrow1.clashtrackers.update.DataUpdater.logLines(context)) }
                    Text("What the game data checks and installs did, newest first. Written by the automatic check when the app opens and by the buttons on the Game data card.", style = MaterialTheme.typography.bodySmall)
                    if (lines.isEmpty()) Text("Nothing yet.", style = MaterialTheme.typography.bodyMedium)
                    else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { copyReport(context, lines.joinToString("\n")) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Copy") }
                            TextButton(
                                onClick = { com.killersparrow1.clashtrackers.update.DataUpdater.clearLog(context); lines = emptyList() },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text("Clear") }
                        }
                        lines.forEach { SelectionContainer { Text(it, style = MaterialTheme.typography.bodySmall) } }
                    }
                }

                CollapsibleCard("${stringResource(R.string.support_recent_activity)} (${log.entries.size})", "dev_activity") {
                    if (log.entries.isEmpty()) {
                        Text(stringResource(R.string.support_no_activity))
                    } else {
                        val activityText = log.entries.joinToString("\n") { SyncRunner.plainText(it.line()) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                onClick = { copyReport(context, activityText) },
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) { Text("Copy") }
                            TextButton(
                                onClick = { shareReport(context, activityText) },
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) { Text("Share") }
                            TextButton(
                                onClick = { scope.launch { StateRepository(context.applicationContext).clearLog() } },
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) { Text(stringResource(R.string.support_clear_activity)) }
                        }
                    }
                    log.entries.forEach { entry ->
                        SelectionContainer {
                            Text(
                                SyncRunner.plainText(entry.line()),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (entry.ok == false) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Hide developer options") }
            }
        }
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun IconChoice(title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}
