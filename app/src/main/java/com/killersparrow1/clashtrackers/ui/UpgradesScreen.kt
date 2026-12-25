package com.killersparrow1.clashtrackers.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.killersparrow1.clashtrackers.R
import com.killersparrow1.clashtrackers.core.LabListText
import com.killersparrow1.clashtrackers.core.LabPick
import com.killersparrow1.clashtrackers.core.LabPlan
import com.killersparrow1.clashtrackers.core.LabPlanner
import com.killersparrow1.clashtrackers.core.LabRow
import com.killersparrow1.clashtrackers.core.NameMap
import com.killersparrow1.clashtrackers.core.PlanConfig
import com.killersparrow1.clashtrackers.core.Recommendation
import com.killersparrow1.clashtrackers.core.TrackStatus
import com.killersparrow1.clashtrackers.core.TrackType
import com.killersparrow1.clashtrackers.core.VillageExport
import com.killersparrow1.clashtrackers.data.MaxDataStore
import com.killersparrow1.clashtrackers.data.Names
import com.killersparrow1.clashtrackers.data.StateRepository
import com.killersparrow1.clashtrackers.sync.GoldPassStore
import com.killersparrow1.clashtrackers.sync.LabListStore
import com.killersparrow1.clashtrackers.sync.PlanConfigStore
import com.killersparrow1.clashtrackers.widget.NextUpgradesPlan
import com.killersparrow1.clashtrackers.widget.NextUpgradesText
import com.killersparrow1.clashtrackers.widget.NextUpgradesUpdater
import com.killersparrow1.clashtrackers.widget.WidgetIcons
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** How many builder upgrades the tab lists (the widget shows the first of the same plan). */
private const val PICKS = 5

/** How many researches the tab lists (the widget shows the first). */
private const val LAB_PICKS = 3

/** How many rows of the lab priority list show before "Show all". */
private const val LAB_ROWS = 5

/**
 * The Upgrades tab: the same plan as the Next upgrades widget with more picks, how far each track is, and the
 * settings behind it (targets per track and a few priorities), and the lab plan with its priority list
 * ([LabListCard]). Changes apply to the widget too.
 */
@Composable
internal fun UpgradesPage(selectedTag: String?, export: VillageExport?, now: Long) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { StateRepository(context.applicationContext) }
    var config by remember(PlanConfigStore.version) { mutableStateOf(PlanConfigStore.get(context)) }
    var labList by remember(LabListStore.version) { mutableStateOf(LabListStore.get(context)) }
    var plan by remember { mutableStateOf<NextUpgradesPlan.Result?>(null) }
    // Recomputed on a sync (a new export), a settings or lab list change, a Gold Pass change and every minute.
    LaunchedEffect(selectedTag, export, PlanConfigStore.version, LabListStore.version, GoldPassStore.version, now / 60) {
        plan = selectedTag?.let { tag -> runCatching { NextUpgradesPlan.compute(context, repo, tag, now, PICKS, LAB_PICKS) }.getOrNull() }
    }
    fun save(c: PlanConfig) {
        config = c
        PlanConfigStore.save(context, c)
        scope.launch { runCatching { NextUpgradesUpdater.updateAll(context, force = true) } }
    }
    fun saveLab(list: List<Int>) {
        labList = list
        LabListStore.save(context, list)
        scope.launch { runCatching { NextUpgradesUpdater.updateAll(context, force = true) } }
    }

    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().scrollBlur(rememberScrollBlur(listState)),
        contentPadding = listPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (export == null) {
            item { Text(stringResource(R.string.welcome_sub), style = MaterialTheme.typography.bodyLarge) }
            return@LazyColumn
        }
        val rec = plan?.rec ?: return@LazyColumn
        val zone = ZoneId.systemDefault()
        val locale = context.resources.configuration.locales[0]
        val use24h = android.text.format.DateFormat.is24HourFormat(context)
        val names = Names.get(context)
        item(key = "next") {
            SectionCard(stringResource(R.string.upgrades_next_title)) {
                Text(NextUpgradesText.ready(context, rec, now, zone, locale), style = MaterialTheme.typography.titleMedium)
                SoonLoot(NextUpgradesText.soonCost(rec, plan?.lab))
                NextUpgradesText.breaks(context, config.heroBreaks, names)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
                }
                if (rec.picks.isEmpty()) Text(stringResource(R.string.next_nothing), style = MaterialTheme.typography.bodyMedium)
                rec.picks.forEachIndexed { i, pick ->
                    if (i > 0) HorizontalDivider()
                    PlanRow(pick.itemId, pick.toLevel, NextUpgradesText.title(context, names, pick), NextUpgradesText.detail(context, pick, now, zone, locale, use24h),
                        pick.finishesInBedtime, NextUpgradesText.reason(context, pick, rec, names), pick.cost, pick.resource)
                }
                rec.goblin?.let { pick ->
                    HorizontalDivider()
                    PlanRow(pick.itemId, pick.toLevel, NextUpgradesText.title(context, names, pick), NextUpgradesText.detail(context, pick, now, zone, locale, use24h),
                        pick.finishesInBedtime, stringResource(R.string.upgrades_goblin_reason, stringResource(R.string.goblin_builder), NextUpgradesText.reason(context, pick, rec, names)),
                        pick.cost, pick.resource)
                }
                NextUpgradesText.apprenticeLine(context, plan?.apprentice, rec, names, now, zone, locale, use24h)?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
                }
            }
        }
        plan?.lab?.let { lab ->
            item(key = "lab") {
                SectionCard(stringResource(R.string.upgrades_lab_title)) {
                    if (lab.picks.isEmpty()) Text(stringResource(R.string.lab_done_detail), style = MaterialTheme.typography.bodyMedium)
                    lab.picks.forEachIndexed { i, pick ->
                        if (i > 0) HorizontalDivider()
                        LabPickRow(pick, pick.awakeInsteadOf?.let { stringResource(R.string.lab_reason_awake, names.name(it)) }.orEmpty(), now, zone, locale, use24h)
                    }
                    lab.goblin?.let { pick ->
                        HorizontalDivider()
                        LabPickRow(pick, stringResource(R.string.goblin_researcher), now, zone, locale, use24h)
                    }
                }
            }
            item(key = "lab_list") { LabListCard(lab, rec, labList, export, now, zone, locale, ::saveLab) }
        }
        item(key = "goblins") {
            SectionCard(stringResource(R.string.upgrades_goblins_title)) {
                Text(stringResource(R.string.upgrades_goblins_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Toggle(R.string.goblin_builder, R.string.upgrades_goblin_builder_sub, config.goblinBuilder) { save(config.copy(goblinBuilder = it)) }
                Toggle(R.string.goblin_researcher, R.string.upgrades_goblin_researcher_sub, config.goblinResearcher) { save(config.copy(goblinResearcher = it)) }
            }
        }
        item(key = "heroes") {
            SectionCard(stringResource(R.string.upgrades_heroes_title)) {
                Text(stringResource(R.string.upgrades_heroes_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Unlocked heroes (and any still ticked).
                val heroes = rec.tracks.filter { it.id.type == TrackType.HERO && (it.done > 0 || it.id.heroId in config.mainHeroes) }
                for (hero in heroes) {
                    val id = hero.id.heroId ?: continue
                    val main = id in config.mainHeroes
                    ToggleRow(NextUpgradesText.trackLabel(context, hero.id, names), if (main) stringResource(R.string.upgrades_main_hero_on) else null, main) {
                        save(config.copy(mainHeroes = if (it) config.mainHeroes + id else config.mainHeroes - id))
                    }
                }
                HeroLimitRow(config.heroLimit, heroes.size.coerceAtLeast(1)) { save(config.copy(heroLimit = it)) }
            }
        }
        item(key = "breaks") {
            SectionCard(stringResource(R.string.upgrades_breaks_title)) {
                Text(stringResource(R.string.upgrades_breaks_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Unlocked heroes (and any still on a break).
                val heroes = rec.tracks.filter { it.id.type == TrackType.HERO && (it.done > 0 || it.id.heroId in config.heroBreaks) }
                for (hero in heroes) {
                    val id = hero.id.heroId ?: continue
                    val onBreak = id in config.heroBreaks
                    ToggleRow(NextUpgradesText.trackLabel(context, hero.id, names), if (onBreak) stringResource(R.string.upgrades_break_on) else null, onBreak) {
                        save(config.copy(heroBreaks = if (it) config.heroBreaks + id else config.heroBreaks - id))
                    }
                }
            }
        }
        item(key = "targets") {
            SectionCard(stringResource(R.string.upgrades_targets_title)) {
                Text(stringResource(R.string.upgrades_targets_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Heroes first, then the groups, resource buildings included.
                val shown = rec.tracks.filter { it.total > 0 }
                for (status in shown) {
                    TrackRow(NextUpgradesText.trackLabel(context, status.id, names), status) { pct ->
                        val v = pct / 100.0
                        save(
                            if (status.id.type == TrackType.HERO) config.copy(heroTargets = config.heroTargets + (status.id.heroId!! to v))
                            else config.copy(targets = config.targets + (status.id.type to v)),
                        )
                    }
                }
            }
        }
        item(key = "priorities") {
            SectionCard(stringResource(R.string.upgrades_priorities_title)) {
                Toggle(R.string.upgrades_lab_first, R.string.upgrades_lab_first_sub, config.labFirst) { save(config.copy(labFirst = it)) }
                Toggle(R.string.upgrades_offense_first, R.string.upgrades_offense_first_sub, config.offenseFirst) { save(config.copy(offenseFirst = it)) }
                Toggle(R.string.upgrades_apprentice_heroes, R.string.upgrades_apprentice_heroes_sub, config.apprenticeOnHeroes) { save(config.copy(apprenticeOnHeroes = it)) }
                Toggle(R.string.upgrades_awake_switch, R.string.upgrades_awake_switch_sub, config.awakeSwitch) { save(config.copy(awakeSwitch = it)) }
                Toggle(R.string.upgrades_catch_up, R.string.upgrades_catch_up_sub, config.catchUp) { save(config.copy(catchUp = it)) }
            }
        }
        item(key = "reset") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = {
                    PlanConfigStore.reset(context)
                    config = PlanConfigStore.get(context)
                    scope.launch { runCatching { NextUpgradesUpdater.updateAll(context, force = true) } }
                }) { Text(stringResource(R.string.upgrades_reset)) }
            }
        }
    }
}

/** "Loot for the next 24 h" with each resource needed: what the builder upgrades and research starting by then cost. */
@Composable
private fun SoonLoot(soon: List<Pair<Int, Long>>) {
    if (soon.isEmpty()) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.next_soon_title), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        soon.forEach { (resource, cost) ->
            Image(painterResource(resourceIcon(resource)), contentDescription = null, modifier = Modifier.padding(start = 10.dp).size(14.dp))
            Text(compact(cost), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 3.dp))
        }
    }
}

/**
 * One suggested upgrade or research: picture, "X-Bow 1 → 2" with its price on the right, length and times (a red "!"
 * when it ends in bedtime), and why. The title is cut before the price, so the row never wraps.
 */
@Composable
private fun PlanRow(itemId: Int, toLevel: Int, title: String, detail: String, bedtime: Boolean, reason: String, cost: Long, resource: Int) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val bitmap = remember(itemId, toLevel) {
        WidgetIcons.get(context).bitmapForLevel(itemId, toLevel, with(density) { 40.dp.roundToPx() })?.asImageBitmap()
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (bitmap != null) Image(bitmap, contentDescription = null, modifier = Modifier.iconTile(40.dp)) else Spacer(Modifier.size(40.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                if (cost > 0) {
                    Image(painterResource(resourceIcon(resource)), contentDescription = null, modifier = Modifier.padding(start = 8.dp).size(14.dp))
                    Text(compact(cost), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 3.dp))
                }
            }
            Row {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f, fill = false))
                if (bedtime) {
                    Text(" !", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                }
            }
            if (reason.isNotEmpty()) Text(reason, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** A suggested research, like [PlanRow]. */
@Composable
private fun LabPickRow(pick: LabPick, reason: String, now: Long, zone: ZoneId, locale: Locale, use24h: Boolean) {
    val context = LocalContext.current
    PlanRow(
        pick.itemId, pick.toLevel, NextUpgradesText.labTitle(context, Names.get(context), pick), NextUpgradesText.labDetail(context, pick, now, zone, locale, use24h),
        pick.finishesInBedtime, reason, pick.cost, pick.resource,
    )
}

/**
 * The lab priority list: everything with research left, top first, with when each is done and a line where the TH-ready
 * date falls. It is ordered with the arrows, by tapping a row and typing its place, or as text (also through an AI).
 *
 * @param placed the player's stored order; [save] stores a new one.
 */
@Composable
private fun LabListCard(
    lab: LabPlan, rec: Recommendation, placed: List<Int>, export: VillageExport, now: Long, zone: ZoneId, locale: Locale, save: (List<Int>) -> Unit,
) {
    val context = LocalContext.current
    val names = Names.get(context)
    var all by rememberSaveable { mutableStateOf(false) }
    var moving by remember { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf(false) }
    // Also what is not unlocked yet, so it can be given a place before it is.
    val locked = remember(export) { runCatching { LabPlanner.locked(MaxDataStore.get(context), export) }.getOrDefault(emptyList()) }
    val order = lab.rows.map { it.itemId }
    val open = lab.open
    val visible = open.map { it.itemId }
    fun move(id: Int, to: Int) = save(LabPlanner.move(order, lab.rows.count { it.placed }, visible, id, to))

    SectionCard(stringResource(R.string.upgrades_lab_list)) {
        Text(
            if (rec.ready) stringResource(R.string.upgrades_lab_left, lab.left.size)
            else stringResource(R.string.upgrades_lab_by_ready, lab.doneBy(rec.thReadyAt), lab.left.size),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(stringResource(R.string.upgrades_lab_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row {
            TextButton(onClick = { editing = true }) { Text(stringResource(R.string.upgrades_lab_edit)) }
            TextButton(onClick = {
                copyText(context, assistantText(context, lab, locked, rec, now, names))
                Toast.makeText(context, R.string.upgrades_lab_copied, Toast.LENGTH_LONG).show()
            }) { Text(stringResource(R.string.upgrades_lab_copy_ai)) }
        }
        val shown = if (all) open else open.take(LAB_ROWS)
        val marker = lab.markerIn(open, rec.thReadyAt)
        val firstUnplaced = open.indexOfFirst { !it.placed }
        for (i in 0..shown.size) {
            if (i == marker && open.isNotEmpty()) {
                ReadyMarker(
                    if (rec.ready) stringResource(R.string.next_ready_now, rec.townHall + 1)
                    else stringResource(R.string.upgrades_lab_marker, NextUpgradesText.labDate(rec.thReadyAt, zone, locale)),
                )
            }
            if (i == shown.size) break
            if (i == firstUnplaced) {
                Text(stringResource(R.string.upgrades_lab_unplaced), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            }
            val row = shown[i]
            LabListRow(
                i + 1, row, names.name(row.itemId), rec, zone, locale,
                onTap = { moving = row.itemId },
                onUp = if (i > 0) ({ move(row.itemId, i - 1) }) else null,
                onDown = if (i < open.lastIndex) ({ move(row.itemId, i + 1) }) else null,
            )
        }
        if (all) {
            val maxed = lab.rows.count { it.maxed }
            if (maxed > 0) {
                Text(
                    pluralStringResource(R.plurals.upgrades_lab_maxed, maxed, maxed),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        if (open.size > LAB_ROWS) {
            TextButton(onClick = { all = !all }) {
                Text(if (all) stringResource(R.string.upgrades_lab_show_less) else stringResource(R.string.upgrades_lab_show_all, open.size))
            }
        }
    }
    moving?.let { id ->
        MoveDialog(names.name(id), visible.indexOf(id) + 1, visible.size, onClose = { moving = null }) { place -> moving = null; move(id, place - 1) }
    }
    if (editing) {
        EditListDialog(LabListText.format(order, names::name), order, locked, names, onClose = { editing = false }) { ids ->
            editing = false
            save(LabPlanner.replace(placed, ids))
        }
    }
}

/** The question for an AI assistant, with every name, its level and its research time. */
private fun assistantText(context: Context, lab: LabPlan, locked: List<Int>, rec: Recommendation, now: Long, names: NameMap): String {
    val data = MaxDataStore.get(context)
    fun days(seconds: Long) = String.format(Locale.ROOT, "%.1f days", seconds / 86_400.0)
    val items = lab.rows.map { r ->
        val note = when {
            r.locked -> "not unlocked yet, ${days(r.seconds)} to max"
            r.maxed -> "level ${r.level}, maxed for this Town Hall"
            else -> "level ${r.level} of ${r.maxLevel}, ${days(r.seconds)} left"
        }
        LabListText.Item(names.name(r.itemId), note)
    } + locked.filter { id -> lab.rows.none { it.itemId == id } }.mapNotNull { id ->
        data.items[id]?.let { LabListText.Item(names.name(id), "not unlocked yet, ${days(LabPlanner.secondsLeft(it, 1, LabPlanner.maxLevel(it, rec.townHall)))} to max") }
    }
    return LabListText.forAssistant(rec.townHall, if (rec.ready) 0 else (rec.thReadyAt - now + 43_200) / 86_400, items)
}

private fun copyText(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Clash Trackers lab list", text))
}

private fun pasteText(context: Context): String? =
    context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()

/** The line in the lab list where the TH-ready date falls: what is above it gets done in time. */
@Composable
private fun ReadyMarker(text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), thickness = 2.dp, color = MaterialTheme.colorScheme.tertiary)
        Text(
            text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
        HorizontalDivider(Modifier.weight(1f), thickness = 2.dp, color = MaterialTheme.colorScheme.tertiary)
    }
}

/** A row of the lab priority list: its place, picture, name, level and when it is done, and the arrows. */
@Composable
private fun LabListRow(place: Int, row: LabRow, name: String, rec: Recommendation, zone: ZoneId, locale: Locale, onTap: () -> Unit, onUp: (() -> Unit)?, onDown: (() -> Unit)?) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val bitmap = remember(row.itemId, row.level) {
        WidgetIcons.get(context).bitmapForLevel(row.itemId, row.level, with(density) { 32.dp.roundToPx() })?.asImageBitmap()
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onTap).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(place.toString(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(24.dp))
        if (bitmap != null) Image(bitmap, contentDescription = null, modifier = Modifier.iconTile(32.dp)) else Spacer(Modifier.size(32.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val done = row.doneAt
            val sub = if (done == null) stringResource(R.string.upgrades_lab_locked, NextUpgradesText.units(context).format(row.seconds)) else {
                val level = row.level ?: 0
                val byReady = row.levelAt(rec.thReadyAt)
                // Halfway at the TH-ready date: the level it gets to by then.
                if (!rec.ready && byReady > level && byReady < row.maxLevel) stringResource(R.string.upgrades_lab_level_by, level, row.maxLevel, byReady)
                else stringResource(R.string.upgrades_lab_level, level, row.maxLevel, NextUpgradesText.shortDate(done, zone, locale))
            }
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SymbolButton("\u2191", stringResource(R.string.upgrades_lab_up), onUp)
        SymbolButton("\u2193", stringResource(R.string.upgrades_lab_down), onDown)
    }
}

/** "Healer": type its new place, or send it to the top. */
@Composable
private fun MoveDialog(name: String, place: Int, count: Int, onClose: () -> Unit, onMove: (Int) -> Unit) {
    var text by remember { mutableStateOf(place.toString()) }
    val to = text.toIntOrNull()?.takeIf { it in 1..count }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(name) },
        text = {
            OutlinedTextField(
                text, { v -> text = v.filter(Char::isDigit).take(3) }, singleLine = true, isError = to == null,
                label = { Text(stringResource(R.string.upgrades_lab_move_to, count)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = { TextButton(onClick = { to?.let(onMove) }, enabled = to != null) { Text(stringResource(R.string.upgrades_lab_move)) } },
        dismissButton = { TextButton(onClick = { onMove(1) }) { Text(stringResource(R.string.upgrades_lab_top)) } },
    )
}

/** The list as text, one name per line: edit it, or paste an AI's answer. Says what it read before anything is saved. */
@Composable
private fun EditListDialog(start: String, order: List<Int>, locked: List<Int>, names: NameMap, onClose: () -> Unit, onSave: (List<Int>) -> Unit) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf(start) }
    val parsed = remember(text) { LabListText.parse(text, (order + locked).distinct(), names::name) }
    val leftOut = order.count { it !in parsed.ids }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.upgrades_lab_list)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.upgrades_lab_edit_hint), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 320.dp))
                Text(
                    listOfNotNull(
                        stringResource(R.string.upgrades_lab_found, parsed.ids.size),
                        if (leftOut > 0) pluralStringResource(R.plurals.upgrades_lab_left_out, leftOut, leftOut) else null,
                    ).joinToString(" \u00b7 "),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (parsed.unknown.isNotEmpty()) {
                    Text(
                        stringResource(R.string.upgrades_lab_unknown, parsed.unknown.joinToString(", ")), maxLines = 3, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(parsed.ids) }, enabled = parsed.ids.isNotEmpty()) { Text(stringResource(R.string.upgrades_lab_save)) } },
        dismissButton = {
            Row {
                TextButton(onClick = onClose) { Text(stringResource(R.string.upgrades_lab_cancel)) }
                TextButton(onClick = { pasteText(context)?.let { text = it } }) { Text(stringResource(R.string.upgrades_lab_paste)) }
            }
        },
    )
}

/** A small button showing [symbol], read out as [label]; greyed out without [onClick]. */
@Composable
private fun SymbolButton(symbol: String, label: String, onClick: (() -> Unit)?) {
    TextButton(
        onClick = { onClick?.invoke() }, enabled = onClick != null, contentPadding = PaddingValues(0.dp),
        modifier = Modifier.size(44.dp).semantics { contentDescription = label },
    ) {
        Text(symbol, style = MaterialTheme.typography.titleMedium)
    }
}

/** A track's progress bar and its target, set in steps of 5%. */
@Composable
private fun TrackRow(label: String, status: TrackStatus, onTarget: (Int) -> Unit) {
    var target by remember(status.id, status.target) { mutableFloatStateOf((status.target * 100).toFloat()) }
    val done = (status.done * 100).toInt()
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.upgrades_track_value, done, target.roundToInt()), style = MaterialTheme.typography.bodyMedium)
        }
        LinearProgressIndicator(
            progress = { status.done.toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            color = if (status.done >= target / 100f) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
        )
        Slider(
            value = target,
            onValueChange = { target = (it / 5f).roundToInt() * 5f },
            onValueChangeFinished = { onTarget(target.roundToInt()) },
            valueRange = 0f..100f,
            steps = 19,
        )
    }
}

@Composable
private fun Toggle(title: Int, sub: Int, checked: Boolean, onChange: (Boolean) -> Unit) =
    ToggleRow(stringResource(title), stringResource(sub), checked, onChange)

/** "Heroes upgrading at once": No limit, or 1 up to [max], with − and + buttons. */
@Composable
private fun HeroLimitRow(limit: Int, max: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(R.string.upgrades_hero_limit), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.upgrades_hero_limit_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // 0 = no limit: − from no limit goes to one below the number of heroes, + past the number of heroes is no limit.
        TextButton(onClick = { onChange(if (limit <= 0) (max - 1).coerceAtLeast(1) else (limit - 1).coerceAtLeast(1)) }, enabled = limit != 1) { Text("−") }
        Text(
            if (limit <= 0) stringResource(R.string.upgrades_hero_limit_none) else limit.toString(),
            style = MaterialTheme.typography.bodyLarge,
        )
        TextButton(onClick = { onChange(if (limit <= 0 || limit + 1 >= max) 0 else limit + 1) }, enabled = limit > 0) { Text("+") }
    }
}

@Composable
private fun ToggleRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
