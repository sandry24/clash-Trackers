package com.killersparrow1.clashtrackers.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.killersparrow1.clashtrackers.R
import com.killersparrow1.clashtrackers.core.festival.FestivalExpander
import com.killersparrow1.clashtrackers.core.festival.FestivalPlanner
import com.killersparrow1.clashtrackers.core.festival.FestivalPrefs
import com.killersparrow1.clashtrackers.core.festival.Planned
import com.killersparrow1.clashtrackers.data.StateRepository
import com.killersparrow1.clashtrackers.notify.Notifier
import com.killersparrow1.clashtrackers.notify.festival.FestivalCatalogLoader
import com.killersparrow1.clashtrackers.notify.festival.FestivalNotifier
import com.killersparrow1.clashtrackers.notify.festival.FestivalScheduler
import com.killersparrow1.clashtrackers.notify.festival.FestivalStore
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

/** Upcoming occurrences with their computed send times, and a per-item "Send now" (skips dedup, respects quiet hours). */
@Composable
fun FestivalDebugDialog(prefs: FestivalPrefs, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fmt = remember { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT) }
    val now = remember { ZonedDateTime.now() }
    val rows = remember {
        val cat = FestivalCatalogLoader.load(context)
        FestivalExpander.occurrences(cat, now.toLocalDate(), now.toLocalDate().plusDays(365), com.killersparrow1.clashtrackers.core.festival.CalendarRules)
            .map { it to FestivalPlanner.sendTime(it.date, it.festival.notifyLocalTime, prefs.dayBefore, now.zone) }
            .sortedBy { it.second }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Festival wishes (debug)", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text(stringResource(R.string.action_close)) }
                }
                Text("Next 365 days. Send now skips the sent list but not quiet hours (08:00-21:00).", style = MaterialTheme.typography.bodySmall)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(rows) { (occ, at) ->
                        Column(Modifier.fillMaxWidth()) {
                            Text("${occ.festival.name}  ·  ${occ.date}", style = MaterialTheme.typography.titleSmall)
                            Text("sends ${fmt.format(at)}  ·  ${occ.festival.category.key}  ·  priority ${occ.festival.priority}  ·  ${if (occ.festival.enabled) "on" else "off"}", style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = {
                                scope.launch { Toast.makeText(context, sendNow(context, occ.festival.id, occ.date, prefs), Toast.LENGTH_LONG).show() }
                            }) { Text("Send now") }
                        }
                    }
                }
            }
        }
    }
}

/** Sends one wish immediately; returns what happened. Quiet hours apply here; [bypassQuiet] is for Developer options. */
suspend fun sendFestivalNow(context: Context, id: String, date: LocalDate, prefs: FestivalPrefs, bypassQuiet: Boolean): String = sendNow(context, id, date, prefs, bypassQuiet)

private suspend fun sendNow(context: Context, id: String, date: LocalDate, prefs: FestivalPrefs, bypassQuiet: Boolean = false): String {
    val c = context.applicationContext
    val t = LocalTime.now()
    if (!bypassQuiet && FestivalPlanner.clampQuiet(t) != t) return "Quiet hours (08:00-21:00): not sent"
    val occ = FestivalCatalogLoader.load(c).festivals.firstOrNull { it.id == id }?.let { com.killersparrow1.clashtrackers.core.festival.Occurrence(it, date) }
        ?: return "Unknown festival"
    val name = StateRepository(c).currentSettings().displayName
    val store = com.killersparrow1.clashtrackers.notify.festival.FestivalStore(c)
    val wish = com.killersparrow1.clashtrackers.notify.festival.FestivalWishes.compose(c, store, occ.festival, date, name)
    val ok = FestivalNotifier.post(c, Planned(occ, emptyList(), ZonedDateTime.now()), name, prefs.silent, wish.text, wish.style)
    return if (ok) "Sent" else "Not sent: notifications are off"
}
