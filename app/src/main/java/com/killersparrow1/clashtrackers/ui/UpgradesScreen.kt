package com.killersparrow1.clashtrackers.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.killersparrow1.clashtrackers.R
import com.killersparrow1.clashtrackers.core.LabPlanner
import com.killersparrow1.clashtrackers.core.PlanConfig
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
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** How many builder upgrades the tab lists (the widget shows the first of the same plan). */
private const val PICKS = 5

/** How many researches the tab lists (the widget shows the first). */
private const val LAB_PICKS = 5

/**
 * The Upgrades tab: the same plan as the Next upgrades widget with more picks, how far each track is, and the
 * settings behind it (targets per track and a few priorities), then the lab plan and its list. Changes apply to the
 * widget too.
 */
@Composable
internal fun UpgradesPage(selectedTag: String?, export: VillageExport?, now: Long) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { StateRepository(context.applicationContext) }
    var config by remember(PlanConfigStore.version) { mutableStateOf(PlanConfigStore.get(context)) }
    var labList by remember(LabListStore.version) { mutableStateOf(LabListStore.get(context)) }
    var adding by remember { mutableStateOf(false) }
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
                NextUpgradesText.apprenticeLine(context, plan?.apprentice, rec, names, now, zone, locale, use24h)?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
                }
            }
        }
        item(key = "lab") {
            val lab = plan?.lab
            val owned = remember(export) { runCatching { LabPlanner.owned(MaxDataStore.get(context), export) }.getOrDefault(emptyList()) }
                .associateBy { it.first }
            SectionCard(stringResource(R.string.upgrades_lab_title)) {
                Text(stringResource(R.string.upgrades_lab_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (labList.isEmpty()) {
                    Text(stringResource(R.string.upgrades_lab_empty), style = MaterialTheme.typography.bodyMedium)
                } else if (lab != null) {
                    lab.doneAt?.let { at ->
                        val days = "${((at - now + 43_200) / 86_400).coerceAtLeast(0)} ${NextUpgradesText.units(context).d}"
                        Text(stringResource(R.string.upgrades_lab_done_at, NextUpgradesText.labDate(at, zone, locale), days), style = MaterialTheme.typography.titleMedium)
                    }
                    NextUpgradesText.labDaysLate(lab, rec)?.let { late ->
                        Text(
                            context.resources.getQuantityString(R.plurals.upgrades_lab_late, late, late),
                            style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (lab.picks.isEmpty()) Text(stringResource(R.string.lab_done_detail), style = MaterialTheme.typography.bodyMedium)
                    lab.picks.forEachIndexed { i, pick ->
                        if (i > 0) HorizontalDivider()
                        PlanRow(pick.itemId, pick.toLevel, NextUpgradesText.labTitle(context, names, pick),
                            NextUpgradesText.labDetail(context, pick, now, zone, locale, use24h), pick.finishesInBedtime,
                            NextUpgradesText.labReason(context, pick, lab, names, zone, locale), pick.cost, pick.resource)
                    }
                }
                if (labList.isNotEmpty()) {
                    Text(stringResource(R.string.upgrades_lab_list), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                    labList.forEachIndexed { i, id ->
                        LabListRow(id, owned[id]?.second, owned[id]?.third, names.name(id),
                            onUp = if (i > 0) ({ saveLab(labList.toMutableList().apply { add(i - 1, removeAt(i)) }) }) else null,
                            onDown = if (i < labList.lastIndex) ({ saveLab(labList.toMutableList().apply { add(i + 1, removeAt(i)) }) }) else null,
                            onRemove = { saveLab(labList - id) },
                        )
                    }
                }
                // Everything unlocked and not in the list: the ones with levels left first, then by name.
                val others = owned.values.filter { it.first !in labList }
                    .sortedWith(compareBy({ it.second >= it.third }, { names.name(it.first) }))
                if (others.isNotEmpty()) {
                    TextButton(onClick = { adding = !adding }) {
                        Text(if (adding) stringResource(R.string.upgrades_lab_hide) else stringResource(R.string.upgrades_lab_add, others.size))
                    }
                }
                if (adding) {
                    for ((id, level, max) in others) LabListRow(id, level, max, names.name(id), onAdd = { saveLab(labList + id) })
                }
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
            Text(reason, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * A troop or spell in the lab list (with up, down and remove) or one to add (with [onAdd]): picture, name and level.
 * [level] and [max] are null when it is not unlocked.
 */
@Composable
private fun LabListRow(
    id: Int, level: Int?, max: Int?, name: String,
    onUp: (() -> Unit)? = null, onDown: (() -> Unit)? = null, onRemove: (() -> Unit)? = null, onAdd: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val bitmap = remember(id, level) { WidgetIcons.get(context).bitmapForLevel(id, level, with(density) { 32.dp.roundToPx() })?.asImageBitmap() }
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (bitmap != null) Image(bitmap, contentDescription = null, modifier = Modifier.iconTile(32.dp)) else Spacer(Modifier.size(32.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            if (level != null && max != null) {
                Text(
                    if (level >= max) stringResource(R.string.upgrades_lab_maxed, level) else stringResource(R.string.upgrades_lab_level, level, max),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (onAdd != null) SymbolButton("+", stringResource(R.string.upgrades_lab_add_one), onAdd)
        if (onUp != null || onDown != null || onRemove != null) {
            SymbolButton("↑", stringResource(R.string.upgrades_lab_up), onUp)
            SymbolButton("↓", stringResource(R.string.upgrades_lab_down), onDown)
            SymbolButton("✕", stringResource(R.string.upgrades_lab_remove), onRemove)
        }
    }
}

/** A small button showing [symbol], read out as [label]; greyed out without [onClick]. */
@Composable
private fun SymbolButton(symbol: String, label: String, onClick: (() -> Unit)?) {
    TextButton(onClick = { onClick?.invoke() }, enabled = onClick != null, modifier = Modifier.semantics { contentDescription = label }) {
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
