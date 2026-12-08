@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.killersparrow1.clashtrackers.ui

import androidx.compose.ui.res.stringResource
import com.killersparrow1.clashtrackers.core.formatTimestamp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import com.killersparrow1.clashtrackers.data.MaxDataStore
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.killersparrow1.clashtrackers.R
import com.killersparrow1.clashtrackers.core.GameIds
import com.killersparrow1.clashtrackers.core.HelperState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.killersparrow1.clashtrackers.core.AccountMeta
import com.killersparrow1.clashtrackers.core.ActiveBoostState
import com.killersparrow1.clashtrackers.core.Countdown
import com.killersparrow1.clashtrackers.core.EventSettings
import com.killersparrow1.clashtrackers.core.RowButton
import com.killersparrow1.clashtrackers.core.RowKind
import com.killersparrow1.clashtrackers.core.VillageExport
import com.killersparrow1.clashtrackers.core.SyncLogEntry
import com.killersparrow1.clashtrackers.core.WidgetModel
import com.killersparrow1.clashtrackers.sync.SyncRunner
import com.killersparrow1.clashtrackers.widget.WidgetIcons

@Composable
fun TimerDashboard(
    model: WidgetModel,
    lastSync: SyncLogEntry?,
    activeBoostState: ActiveBoostState,
    eventSettings: EventSettings,
    accounts: List<AccountMeta>,
    selectedTag: String?,
    now: Long,
    busy: Boolean,
    export: VillageExport? = null,
    onSync: () -> Unit,
    onUpdateBoosts: ((ActiveBoostState) -> ActiveBoostState) -> Unit,
    onUpdateEvents: ((EventSettings) -> EventSettings) -> Unit,
    onSelectAccount: (String) -> Unit,
    onRenameAccount: (String, String) -> Unit,
    onDeleteAccount: (String) -> Unit,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    onPickTheme: (String) -> Unit = {},
) {
    var filter by rememberSaveable { mutableStateOf(TimerFilter.ALL) }
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    VillageMaxedGate(export, selectedTag, model.playerName)
    val scrollBlur = rememberScrollBlur(gridState)
    // The clock ticks every second and hands this screen a new model; while the list is being scrolled or flung it keeps
    // the last one and catches up the moment it stops, so scrolling is not interrupted by a recomposition of every card.
    val scrolling = gridState.isScrollInProgress
    var settled by remember { mutableStateOf(model to now) }
    LaunchedEffect(model, now, scrolling) { if (!scrolling) settled = model to now }
    val shown = if (scrolling) settled.first else model
    val shownNow = if (scrolling) settled.second else now
    val timers = remember(shown, filter) { shown.timers(filter) }

    // Filters collapse when the list is pushed up and come back when it is pulled down (or at the very top).
    var filtersVisible by remember { mutableStateOf(true) }
    val atTop by remember { derivedStateOf { gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0 } }
    val scrollConnection = remember {
        object : NestedScrollConnection {
            private var travelled = 0f
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy != 0f) {
                    // Direction change resets the distance, so a small wobble never toggles the filters.
                    if (travelled != 0f && (travelled > 0f) != (dy > 0f)) travelled = 0f
                    travelled += dy
                    if (travelled < -12f) filtersVisible = false else if (travelled > 12f) filtersVisible = true
                }
                return Offset.Zero
            }
        }
    }
    val showFilters = filtersVisible || atTop

    // The account switcher floats over the top of the list and hides with transform and opacity only, so the list is never
    // re-measured while you scroll; the list leaves room for it in its own top padding.
    val hasBar = accounts.isNotEmpty()
    val bobContext = androidx.compose.ui.platform.LocalContext.current
    val bobGoldPass = remember(model.accountTag, com.killersparrow1.clashtrackers.sync.GoldPassStore.version) {
        com.killersparrow1.clashtrackers.sync.GoldPassStore.reduction(bobContext, model.accountTag)
    }
    val bobPlan = remember(export, MaxDataStore.version, bobGoldPass) { export?.let { com.killersparrow1.clashtrackers.core.BobPlanner.compute(MaxDataStore.get(bobContext), it, bobGoldPass) } }
    val barHide by androidx.compose.animation.core.animateFloatAsState(if (showFilters) 0f else 1f, label = "accountBarHide")
    Box(modifier.fillMaxSize().nestedScroll(scrollConnection)) {
      CompositionLocalProvider(LocalTopInset provides (LocalTopInset.current + if (hasBar) AccountBarHeight else 0.dp)) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (wide) 2 else 1),
            state = gridState,
            modifier = Modifier.fillMaxSize().scrollBlur(scrollBlur),
            contentPadding = listPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (shown.hasData) {
                item(key = "village", span = { GridItemSpan(maxLineSpan) }) { VillageOverviewCard(shown, lastSync, busy, onSync, onPickTheme) }
            } else {
                item(key = "welcome", span = { GridItemSpan(maxLineSpan) }) {
                    SectionCard(stringResource(R.string.welcome_title)) {
                        Text(stringResource(R.string.welcome_sub), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.welcome_step1))
                        Text(stringResource(R.string.welcome_step2))
                        Text(stringResource(R.string.welcome_step3))
                        Text(
                            stringResource(R.string.welcome_privacy),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(
                            onClick = { showHelp = true },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(stringResource(R.string.help_link)) }
                    }
                }
            }

            if (!shown.hasData) {
                item(key = "sync", span = { GridItemSpan(maxLineSpan) }) { SyncCard(lastSync, busy, onSync) }
            }

            item(key = "gold_pass_banner", span = { GridItemSpan(maxLineSpan) }) { GoldPassBanner(selectedTag, shownNow) }

            if (shown.hasData) {
                item(key = "stats", span = { GridItemSpan(maxLineSpan) }) { StatTiles(shown) }
            }

            if (shown.hasData) {
                item(key = "heading", span = { GridItemSpan(maxLineSpan) }) {
                    UpgradesHeader(filter, { filter = it }, calendar, { calendar = it })
                }
                if (calendar) {
                    item(key = "calendar", span = { GridItemSpan(maxLineSpan) }) { TimerCalendar(shown, export, shownNow, filter) }
                } else if (timers.isEmpty()) {
                    item(key = "empty_filter", span = { GridItemSpan(maxLineSpan) }) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            shape = MaterialTheme.shapes.large,
                        ) {
                            Text(
                                stringResource(R.string.no_timers_in, stringResource(filter.labelRes)),
                                modifier = Modifier.padding(20.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (!calendar) items(timers, key = { it.row.jobKey ?: "${it.category}_${it.row.name}" }) { timer ->
                    TimerCard(timer, shown.townHall, export?.let { com.killersparrow1.clashtrackers.core.Bedtime.builderHall(it) })
                }
            }
        }
      }
      if (hasBar) {
        Box(
            Modifier.align(Alignment.TopStart).fillMaxWidth().height(AccountBarHeight)
                .graphicsLayer {
                    translationY = -AccountBarHeight.toPx() * barHide
                    alpha = 1f - barHide
                }
                .background(MaterialTheme.colorScheme.background),
        ) {
            AccountSwitcherBar(accounts, selectedTag, onSelectAccount, onRenameAccount, onDeleteAccount)
            // The 6th builder (B.O.B.) tracker sits opposite the account button.
            Row(
                Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectedTag != null) GoldPassChip(selectedTag, now)
                if (bobPlan != null && !bobPlan.unlocked) BobChip(bobPlan)
            }
        }
      }
    }
    if (showHelp) HelpDialog(onDismiss = { showHelp = false })
}

/** Height of the floating account switcher: a 32 dp chip with 8 dp above and below. */
private val AccountBarHeight = 48.dp

/**
 * Round picture of an account's Town Hall at its level, like a profile photo.
 * Uses `assets/townhall/th_<level>.webp` (384 px, kept apart from `assets/icons` because the CI icon step rewrites that folder at 64 px);
 * until the level is known it shows the plain Town Hall icon. (Extra files placed in assets/icons by hand
 * are deleted by that step, so no new files are needed.)
 */
@Composable
private fun AccountPicture(townHall: Int?, size: androidx.compose.ui.unit.Dp = 28.dp) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val bitmap = remember(townHall, size) {
        val px = with(density) { size.roundToPx() }
        WidgetIcons.get(context).townHall(townHall, px)?.asImageBitmap()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(2.dp),
        )
    }
}

@Composable
private fun AccountSwitcherBar(
    accounts: List<AccountMeta>,
    selectedTag: String?,
    onSelect: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val selectedAccount = accounts.firstOrNull { it.tag == selectedTag } ?: accounts.firstOrNull()

    var sheetOpen by remember { mutableStateOf(false) }
    // One compact button; tapping it opens the Accounts sheet (every account, Rename / Delete for the current one, how to add another).
    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        AssistChip(
            onClick = { sheetOpen = true },
            label = { Text("${selectedAccount?.displayName ?: ""}${selectedAccount?.townHall?.let { " \u00B7 TH$it" } ?: ""} \u25BE") },
            leadingIcon = { AccountPicture(selectedAccount?.townHall) },
        )
    }

    if (sheetOpen) {
        ModalBottomSheet(onDismissRequest = { sheetOpen = false }) {
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.accounts_title), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        stringResource(R.string.accounts_count, accounts.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.size(8.dp))
                accounts.forEach { acct ->
                    val selected = acct.tag == selectedAccount?.tag
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                            .clickable { sheetOpen = false; onSelect(acct.tag) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            Modifier.size(52.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier),
                            contentAlignment = Alignment.Center,
                        ) { AccountPicture(acct.townHall, 44.dp) }
                        Column(Modifier.weight(1f)) {
                            Text(acct.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                listOfNotNull(acct.townHall?.let { stringResource(R.string.town_hall, it) }, acct.tag).joinToString(" \u00B7 "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (selected) Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                    if (selected) {
                        Row(Modifier.padding(start = 66.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { sheetOpen = false; showRenameDialog = true }) { Text(stringResource(R.string.action_rename)) }
                            if (accounts.size > 1) {
                                TextButton(onClick = { sheetOpen = false; showDeleteConfirm = true }) {
                                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.accounts_add), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Text(
                    stringResource(R.string.accounts_add_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showRenameDialog && selectedAccount != null) {
        PlayerNameDialog(
            current = selectedAccount.name,
            firstLaunch = false,
            onDone = { newName ->
                onRename(selectedAccount.tag, newName)
                showRenameDialog = false
            },
            onDismiss = { showRenameDialog = false },
        )
    }

    if (showDeleteConfirm && selectedAccount != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.delete_account_title, selectedAccount.tag)) },
            text = { Text(stringResource(R.string.delete_account_text)) },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(selectedAccount.tag)
                    showDeleteConfirm = false
                }) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

/** One card for the village: name, Town Hall (with its picture), the next finish, the sync button and when it last ran. */
@Composable
private fun VillageOverviewCard(
    model: WidgetModel, last: SyncLogEntry?, busy: Boolean, onSync: () -> Unit, onPickTheme: (String) -> Unit,
) {
    var pickTheme by rememberSaveable { mutableStateOf(false) }
    val failed = last?.ok == false
    var showDetails by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val autoSync = remember { com.killersparrow1.clashtrackers.sync.ClipboardAutoSync.enabled(context) }
    val density = LocalDensity.current
    val picture = remember(model.townHall, model.townHallTheme) {
        WidgetIcons.get(context).townHall(model.townHall, with(density) { 96.dp.roundToPx() }, model.townHallTheme)?.asImageBitmap()
    }
    val canPick = model.townHallThemes.size > 1
    // A one-time bubble on the picture tells Town Hall 19 players they can change the theme.
    var hint by remember { mutableStateOf(canPick && !ThemeHint.seen(context)) }
    fun closeHint() { hint = false; ThemeHint.markSeen(context) }
    LaunchedEffect(hint) { if (hint) { kotlinx.coroutines.delay(9_000); closeHint() } }
    Card(
        modifier = Modifier.fillMaxWidth().wiggleOnTap(),
        colors = CardDefaults.cardColors(
            containerColor = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(model.playerName, style = MaterialTheme.typography.headlineMedium)
                    Text(
                        listOfNotNull(
                            model.townHall?.let { stringResource(R.string.town_hall, it) },
                            if (model.goblinWorking) stringResource(R.string.goblin_working) else null,
                            if (model.showBuilderBase) stringResource(R.string.bb_active) else null,
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (picture != null) {
                    Spacer(Modifier.size(12.dp))
                    Box {
                        Image(
                            bitmap = picture, contentDescription = null,
                            modifier = Modifier.iconTile(96.dp)
                                .then(if (canPick) Modifier.clickable { closeHint(); pickTheme = true } else Modifier),
                        )
                        if (hint) {
                            androidx.compose.ui.window.Popup(
                                alignment = Alignment.TopEnd,
                                offset = androidx.compose.ui.unit.IntOffset(0, with(density) { (-44).dp.roundToPx() }),
                                onDismissRequest = { closeHint() },
                            ) {
                                Surface(
                                    onClick = { closeHint() },
                                    shape = MaterialTheme.shapes.extraLarge,
                                    color = MaterialTheme.colorScheme.inverseSurface,
                                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                                    shadowElevation = 6.dp,
                                ) {
                                    Text(
                                        stringResource(R.string.th_theme_bubble),
                                        style = MaterialTheme.typography.labelLarge,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (pickTheme && canPick) {
                ThemePickerDialog(model.townHall, model.townHallTheme, model.townHallThemes, onPickTheme) { pickTheme = false }
            }
            model.nextRunningTimer()?.let { next ->
                next.row.finishAt?.let {
                    // Highlighted like the completion chip on the timer cards, so the next finish stands out.
                    Text(
                        stringResource(R.string.next_finish, next.row.name, Countdown.text(next.row.remaining, stringResource(R.string.time_day_short))),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
            if (failed) {
                Text(stringResource(R.string.sync_failed), style = MaterialTheme.typography.titleMedium)
                last?.let { SelectionContainer { Text(SyncRunner.plainText(it.message), style = MaterialTheme.typography.bodyMedium) } }
                Text(stringResource(R.string.sync_retry_hint), style = MaterialTheme.typography.bodyMedium)
            }
            // The village is read from the clipboard automatically, so the button is only for a failed sync or when auto-sync is off.
            if (failed || !autoSync) {
                Button(
                    onClick = onSync,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight),
                    shapes = ButtonDefaults.shapesFor(ButtonDefaults.MediumContainerHeight),
                    contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
                ) {
                    if (busy) {
                        LoadingIndicator(Modifier.size(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Icon(painterResource(R.drawable.ic_sync), contentDescription = null, modifier = Modifier.size(ButtonDefaults.MediumIconSize))
                    }
                    Spacer(Modifier.size(8.dp))
                    Text(
                        stringResource(if (busy) R.string.syncing else if (failed) R.string.sync_retry else R.string.sync_from_clipboard),
                        style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight),
                    )
                }
            }
            if (last != null && !failed) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.sync_last), style = MaterialTheme.typography.labelLarge)
                        Text(formatTimestamp(last.at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { showDetails = !showDetails }) {
                        Text(stringResource(if (showDetails) R.string.hide_details else R.string.sync_details))
                    }
                }
                if (showDetails) {
                    SelectionContainer { Text(SyncRunner.plainText(last.message), style = MaterialTheme.typography.bodyMedium) }
                    Text(stringResource(R.string.sync_copy_hint), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun SyncCard(last: SyncLogEntry?, busy: Boolean, onSync: () -> Unit) {
    val failed = last?.ok == false
    var showDetails by rememberSaveable { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth().wiggleOnTap(),
        colors = CardDefaults.cardColors(
            containerColor = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        stringResource(if (failed) R.string.sync_failed else if (last != null) R.string.sync_last else R.string.sync_village),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    last?.let { Text(formatTimestamp(it.at), style = MaterialTheme.typography.bodySmall) }
                }
                if (last != null && !failed) {
                    TextButton(onClick = { showDetails = !showDetails }) {
                        Text(stringResource(if (showDetails) R.string.hide_details else R.string.sync_details))
                    }
                }
            }
            if (failed) {
                last?.let { SelectionContainer { Text(SyncRunner.plainText(it.message), style = MaterialTheme.typography.bodyMedium) } }
                Text(stringResource(R.string.sync_retry_hint), style = MaterialTheme.typography.bodyMedium)
            }
            if (last == null) {
                Text(stringResource(R.string.sync_clip_hint), style = MaterialTheme.typography.bodyMedium)
            }
            Button(
                onClick = onSync,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight),
                shapes = ButtonDefaults.shapesFor(ButtonDefaults.MediumContainerHeight),
                contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
            ) {
                if (busy) {
                    LoadingIndicator(Modifier.size(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Icon(painterResource(R.drawable.ic_sync), contentDescription = null, modifier = Modifier.size(ButtonDefaults.MediumIconSize))
                }
                Spacer(Modifier.size(8.dp))
                Text(
                    stringResource(if (busy) R.string.syncing else if (failed) R.string.sync_retry else R.string.sync_from_clipboard),
                    style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight),
                )
            }
            if (last != null && !failed && showDetails) {
                SelectionContainer { Text(SyncRunner.plainText(last.message), style = MaterialTheme.typography.bodyMedium) }
                Text(stringResource(R.string.sync_copy_hint), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun TimerCard(timer: DashboardTimer, townHall: Int?, builderHall: Int? = null) {
    val row = timer.row
    Card(
        modifier = Modifier.fillMaxWidth().wiggleOnTap(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val categoryLabel = when (timer.category) {
                TimerFilter.BUILDER_BASE -> stringResource(R.string.filter_bb)
                TimerFilter.BUILDERS -> stringResource(if (row.goblin) R.string.cat_goblin_builder else R.string.cat_home_builder)
                TimerFilter.LAB -> stringResource(R.string.cat_lab)
                TimerFilter.PETS -> stringResource(R.string.cat_pets)
                else -> stringResource(timer.category.labelRes)
            }
            Text(
                categoryLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val context = LocalContext.current
            val iconPx = with(LocalDensity.current) { 48.dp.roundToPx() }
            val icon = remember(row.iconIds, row.iconLevel, iconPx) {
                val icons = WidgetIcons.get(context)
                row.iconIds.firstNotNullOfOrNull { icons.bitmapForLevel(it, row.iconLevel, iconPx) }?.asImageBitmap()
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (icon != null) {
                    Image(
                        bitmap = icon,
                        contentDescription = null,
                        modifier = Modifier.iconTile(48.dp),
                    )
                }
                Text(row.label.replace(" → ", " ➛ "), style = MaterialTheme.typography.titleLargeEmphasized)
            }
            // The highest level this item can reach at your Town Hall, from the game data (home village items only).
            val maxData = remember(MaxDataStore.version) { MaxDataStore.get(context) }
            val maxLevel = remember(row.iconIds, row.iconLevel, row.kind, townHall, builderHall, maxData) {
                val level = row.iconLevel
                // Home village items are capped by the Town Hall, Builder Base items by the Builder Hall.
                val th = if (timer.category == TimerFilter.BUILDER_BASE) builderHall else townHall
                // A free Laboratory / Star Laboratory row only shows the building's picture: there is no upgrade to compare.
                if (level == null || th == null || row.kind == RowKind.IDLE) null
                else row.iconIds.firstNotNullOfOrNull { maxData.items[it] }
                    ?.let { item -> item.steps.indexOfLast { it.townHall <= th } + 1 }
                    ?.takeIf { it > 0 }
            }
            if (maxLevel != null && row.iconLevel != null) {
                Text(
                    stringResource(
                        when {
                            timer.category == TimerFilter.BUILDER_BASE ->
                                if (row.iconLevel >= maxLevel) R.string.timer_reaches_max_bb else R.string.timer_max_level_bb
                            row.iconLevel >= maxLevel -> R.string.timer_reaches_max
                            else -> R.string.timer_max_level
                        },
                        row.iconLevel, maxLevel, (if (timer.category == TimerFilter.BUILDER_BASE) builderHall else townHall) ?: 0,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            BasicText(
                if (row.kind == RowKind.RUNNING) Countdown.text(row.remaining, stringResource(R.string.time_day_short)) else row.staticStatus,
                style = MaterialTheme.typography.displaySmallEmphasized.copy(
                    fontFeatureSettings = "tnum",
                    color = MaterialTheme.colorScheme.primary,
                ),
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = 36.sp),
            )
            if (row.kind != RowKind.IDLE) {
                LinearWavyProgressIndicator(
                    progress = { row.progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.percent_complete, (row.progress.coerceIn(0f, 1f) * 100).toInt()), style = MaterialTheme.typography.bodySmall)
            }
            if (row.kind == RowKind.RUNNING) {
                row.finishAt?.let {
                    // Highlighted completion time (same finishAt the countdown uses), so it stands out on the card.
                    Row(
                        Modifier
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            stringResource(R.string.finishes_at, formatTimestamp(it)),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                val helper = when (row.button) {
                    RowButton.APPRENTICE -> stringResource(R.string.apprentice_assigned)
                    RowButton.LAB_ASSISTANT -> stringResource(R.string.assistant_assigned)
                    else -> null
                }
                helper?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
            } else {
                Text(
                    stringResource(if (row.kind == RowKind.COMPLETED) R.string.row_completed_hint else R.string.row_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Three quick numbers under the village card: builders busy, when a builder frees up, when the lab is free. */
@Composable
private fun StatTiles(model: WidgetModel) {
    val dayUnit = stringResource(R.string.time_day_short)
    val nextFree = if (model.buildersBusy < model.buildersTotal) stringResource(R.string.stat_free_now)
    else model.builderRows.filter { it.kind == RowKind.RUNNING && !it.goblin }.minOfOrNull { it.remaining }
        ?.let { Countdown.text(it, dayUnit) } ?: "—"
    val labRunning = (listOf(model.labRow) + model.extraLabRows).filter { it.kind == RowKind.RUNNING }
    val nextLab = if (labRunning.isEmpty()) stringResource(R.string.stat_free_now)
    else Countdown.text(labRunning.minOf { it.remaining }, dayUnit)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatTile(stringResource(R.string.stat_builders), "${model.buildersBusy} / ${model.buildersTotal}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
        StatTile(stringResource(R.string.stat_next_free), nextFree, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
        StatTile(stringResource(R.string.stat_next_lab), nextLab, MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
    }
}

@Composable
private fun StatTile(label: String, value: String, accent: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(value, style = MaterialTheme.typography.titleLarge, color = accent, maxLines = 1)
        }
    }
}

/** A dismissible nudge on Day 4 / Day 8 when a Gold Pass player may have unlocked a bigger builder boost. */
/** A small chip that shows the Gold Pass answer and opens the same popup as the monthly question. */
@Composable
private fun GoldPassChip(tag: String, now: Long) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var open by rememberSaveable { mutableStateOf(false) }
    val answer = remember(tag, com.killersparrow1.clashtrackers.sync.GoldPassStore.version) {
        com.killersparrow1.clashtrackers.sync.GoldPassStore.answer(context, tag)
    }
    androidx.compose.material3.AssistChip(
        onClick = { open = true },
        label = { Text(stringResource(if (answer.gold) R.string.gold_pass_title_short else R.string.gold_pass_chip_f2p)) },
        leadingIcon = {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(if (answer.gold) R.drawable.gold_pass else R.drawable.silver_pass),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
    )
    if (open) {
        GoldPassDialog(
            initial = answer,
            onSave = { gold, b, r ->
                com.killersparrow1.clashtrackers.sync.GoldPassStore.save(
                    context, tag, com.killersparrow1.clashtrackers.core.GoldPassLogic.monthKey(now), gold, b, r,
                )
                open = false
                scope.launch { com.killersparrow1.clashtrackers.sync.SyncRunner.refreshWidgets(context.applicationContext, "app") }
            },
            onLater = { open = false },
            laterLabel = stringResource(android.R.string.cancel),
        )
    }
}

@Composable
private fun GoldPassBanner(tag: String?, now: Long) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var open by rememberSaveable { mutableStateOf(false) }
    val month = com.killersparrow1.clashtrackers.core.GoldPassLogic.monthKey(now)
    val day = com.killersparrow1.clashtrackers.core.GoldPassLogic.dayOfSeason(now)
    val answer = remember(tag, com.killersparrow1.clashtrackers.sync.GoldPassStore.version) {
        com.killersparrow1.clashtrackers.sync.GoldPassStore.answer(context, tag)
    }
    val dismissed = remember(tag, month, com.killersparrow1.clashtrackers.sync.GoldPassStore.version) {
        com.killersparrow1.clashtrackers.sync.GoldPassStore.dismissedTarget(context, tag, month)
    }
    // Only for this month's answer, and only until the player updates it or dismisses this step.
    val target = if (answer.month == month)
        com.killersparrow1.clashtrackers.core.GoldPassLogic.bannerTarget(day, answer.gold, answer.builder)?.takeIf { it > dismissed }
    else null
    if (target == null) return

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.gold_pass_banner, day, target),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.Button(onClick = { open = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.gold_pass_banner_update))
                }
                androidx.compose.material3.TextButton(
                    onClick = { com.killersparrow1.clashtrackers.sync.GoldPassStore.dismissBanner(context, tag, month, target) },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.gold_pass_banner_dismiss)) }
            }
        }
    }
    if (open) {
        GoldPassDialog(
            initial = answer,
            laterLabel = stringResource(android.R.string.cancel),
            onSave = { gold, b, r ->
                com.killersparrow1.clashtrackers.sync.GoldPassStore.save(context, tag, month, gold, b, r)
                open = false
                scope.launch { com.killersparrow1.clashtrackers.sync.SyncRunner.refreshWidgets(context.applicationContext, "settings") }
            },
            onLater = { open = false },
        )
    }
}

/** Pick which Town Hall 19 theme this account uses (the export lists owned themes but not the one shown). */
@Composable
private fun ThemePickerDialog(townHall: Int?, current: String?, themes: List<String>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.th_theme_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.th_theme_hint), style = MaterialTheme.typography.bodyMedium)
                themes.forEach { theme ->
                    val picture = remember(theme) {
                        WidgetIcons.get(context).townHall(townHall, with(density) { 64.dp.roundToPx() }, theme)?.asImageBitmap()
                    }
                    val label = when (theme) {
                        "archer" -> R.string.th_theme_archer
                        "barbarian" -> R.string.th_theme_barbarian
                        else -> R.string.th_theme_wizard
                    }
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                            .clickable { onPick(theme); onDismiss() }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (picture != null) Image(bitmap = picture, contentDescription = null, modifier = Modifier.size(48.dp))
                        Text(stringResource(label), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        RadioButton(selected = theme == current, onClick = null)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

/** Remembers that the "tap to change theme" bubble was shown, so it appears once. */
private object ThemeHint {
    private const val PREFS = "th_theme_hint"
    fun seen(c: android.content.Context) = runCatching { c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean("seen", false) }.getOrDefault(true)
    fun markSeen(c: android.content.Context) { runCatching { c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean("seen", true).apply() } }
}
