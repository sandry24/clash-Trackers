package com.killersparrow1.clashtrackers.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.killersparrow1.clashtrackers.core.festival.CheckInSchedule
import com.killersparrow1.clashtrackers.core.festival.FestivalPersonalizer
import com.killersparrow1.clashtrackers.core.festival.GroupLevels
import com.killersparrow1.clashtrackers.core.festival.Progression
import com.killersparrow1.clashtrackers.core.festival.Question
import com.killersparrow1.clashtrackers.core.festival.RagebaitGate
import com.killersparrow1.clashtrackers.core.festival.RagebaitInput
import com.killersparrow1.clashtrackers.core.festival.VillageSnapshot
import com.killersparrow1.clashtrackers.core.festival.WishStyle
import com.killersparrow1.clashtrackers.notify.festival.FestivalCatalogLoader
import com.killersparrow1.clashtrackers.notify.festival.FestivalStore
import com.killersparrow1.clashtrackers.notify.festival.FestivalWishes
import com.killersparrow1.clashtrackers.notify.festival.WishProfileStore
import java.time.LocalDate
import kotlinx.coroutines.launch

private fun sample(state: Progression?): VillageSnapshot? {
    fun g(have: Long) = GroupLevels(have, 100)
    val groups = when (state) {
        null -> return null
        Progression.PROGRESSING, Progression.UNKNOWN -> mapOf("buildings" to g(70), "heroes" to g(40), "walls" to g(50), "troops" to g(60))
        Progression.NEARLY_MAXED -> mapOf("buildings" to g(97), "heroes" to g(98), "walls" to g(96), "troops" to g(97))
        Progression.PARTIALLY_MAXED -> mapOf("buildings" to g(80), "heroes" to g(100), "walls" to g(60), "troops" to g(70))
        Progression.FULLY_MAXED -> mapOf("buildings" to g(100), "heroes" to g(100), "walls" to g(100), "troops" to g(100))
    }
    return VillageSnapshot(17, builderTotal = 6, builderBusy = 4, labBusy = true, groups = groups)
}

/** Developer tools for the wish personalization: inspect, preview, reset. Nothing here changes what real wishes do except the resets. */
@Composable
fun WishDebugDialog(onClose: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val profile = remember { WishProfileStore(context) }
    val store = remember { FestivalStore(context) }
    val festivals = remember { FestivalCatalogLoader.load(context).festivals }
    var info by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    var festival by remember { mutableIntStateOf(0) }
    var preview by remember { mutableStateOf<Question?>(null) }
    suspend fun refresh() { info = profile.inspect() }
    LaunchedEffect(Unit) { refresh() }

    preview?.let { q -> CheckInDialog(q) { score -> preview = null; out = "Preview answer scored $score (nothing saved)" } }

    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
        title = { Text("Wish personalization") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(info, style = MaterialTheme.typography.bodySmall)
                if (out.isNotEmpty()) Text(out, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                Text("Check-in", style = MaterialTheme.typography.titleSmall)
                OutlinedButton(onClick = { preview = CheckInSchedule.pick(emptySet()) }, modifier = Modifier.fillMaxWidth()) { Text("Force-present one question (preview)") }
                OutlinedButton(onClick = { scope.launch { profile.resetPersonality(); refresh(); out = "Personality reset" } }, modifier = Modifier.fillMaxWidth()) { Text("Reset personality profile") }
                OutlinedButton(onClick = { scope.launch { profile.resetBehavior(); refresh(); out = "Behaviour profile reset" } }, modifier = Modifier.fillMaxWidth()) { Text("Reset behaviour profile") }
                OutlinedButton(onClick = { scope.launch { profile.resetRagebait(); refresh(); out = "Ragebait state reset" } }, modifier = Modifier.fillMaxWidth()) { Text("Reset ragebait state") }

                Text("Ragebait gate", style = MaterialTheme.typography.titleSmall)
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val lines = ArrayList<String>()
                            for (f in festivals) {
                                if (f.personalization?.rules?.any { WishStyle.RAGEBAIT in it.messages } != true) continue
                                val r = FestivalWishes.gate(context, store, f)
                                lines += "${f.id}: " + if (r.passed) "PASS" else "FAIL (" + r.failed.joinToString("; ") + ")"
                            }
                            out = lines.joinToString("\n").ifEmpty { "No festival has a ragebait template" }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Evaluate gate for each festival (real state)") }
                OutlinedButton(
                    onClick = {
                        val now = System.currentTimeMillis()
                        fun run(a: Double, n: Double) = RagebaitGate.evaluate(
                            RagebaitInput(true, true, "halloween", true, now, 0, 0, 0, true, a, n),
                        ).let { if (it.passed) "PASS" else "FAIL (" + it.failed.joinToString("; ") + ")" }
                        out = "Opted in, known personality:\nA 0.5 / N 0.5: ${run(0.5, 0.5)}\nA 0.9 / N 0.5: ${run(0.9, 0.5)}\nA 0.5 / N 0.8: ${run(0.5, 0.8)}"
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Preview gate with overridden scores") }

                Text("Preview a wish", style = MaterialTheme.typography.titleSmall)
                if (festivals.isNotEmpty()) {
                    OutlinedButton(onClick = { festival = (festival + 1) % festivals.size }, modifier = Modifier.fillMaxWidth()) {
                        Text("Festival: ${festivals[festival % festivals.size].id} (tap for next)")
                    }
                    val f = festivals[festival % festivals.size]
                    for ((label, state) in listOf("Progressing" to Progression.PROGRESSING, "Nearly maxed" to Progression.NEARLY_MAXED, "Partially maxed" to Progression.PARTIALLY_MAXED, "Fully maxed" to Progression.FULLY_MAXED, "Missing data" to null)) {
                        OutlinedButton(
                            onClick = {
                                out = WishStyle.entries.joinToString("\n\n") { st ->
                                    val c = FestivalPersonalizer.compose(f, LocalDate.now(), sample(state), "Chief", allowed = listOf(st))
                                    "${st.key}: ${c.text}"
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("$label: all styles") }
                    }
                }
            }
        },
    )
}
