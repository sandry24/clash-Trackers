package com.killersparrow1.clashtrackers.ui

import kotlin.math.roundToInt
import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.material3.RadioButton
import com.killersparrow1.clashtrackers.locale.LanguageManager
import com.killersparrow1.clashtrackers.sync.SyncRunner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.killersparrow1.clashtrackers.R
import androidx.compose.ui.res.stringResource
import android.Manifest
import com.killersparrow1.clashtrackers.companion.CompanionPrefs
import com.killersparrow1.clashtrackers.companion.CompanionService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.killersparrow1.clashtrackers.sync.ClipboardAutoSync
import androidx.compose.runtime.rememberCoroutineScope
import com.killersparrow1.clashtrackers.sync.ClockTowerTracking
import com.killersparrow1.clashtrackers.sync.IdleAlert
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import com.killersparrow1.clashtrackers.sync.GoldPassStore
import com.killersparrow1.clashtrackers.core.GoldPassLogic
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.killersparrow1.clashtrackers.core.AppSettings
import com.killersparrow1.clashtrackers.core.BoostSettings
import com.killersparrow1.clashtrackers.core.GameIds
import com.killersparrow1.clashtrackers.core.VillageExport
import com.killersparrow1.clashtrackers.notify.EventAlerts
import com.killersparrow1.clashtrackers.notify.Notifier
import com.killersparrow1.clashtrackers.ui.theme.AppFont
import com.killersparrow1.clashtrackers.ui.theme.AppFontStore

private const val H = 3600L

/** Personalization: how the widgets look (more looks for the app itself are planned here). */
@Composable
fun PersonalizationSection(settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // App look and Widget compatibility open one at a time: opening one closes the other.
        var openCard by rememberSaveable { mutableIntStateOf(-1) }
        CollapsibleCard(
            stringResource(R.string.look_title), "look",
            expanded = openCard == 0, onToggle = { openCard = if (openCard == 0) -1 else 0 },
        ) { AppLookPicker() }
        CollapsibleCard(
            stringResource(R.string.settings_section_widget), "widget_compat",
            expanded = openCard == 1, onToggle = { openCard = if (openCard == 1) -1 else 1 },
        ) {
            WidgetThemeSetting(settings, onChange)
            SwitchRow(stringResource(R.string.settings_live_countdown), settings.liveCountdown) { on -> onChange { it.copy(liveCountdown = on) } }
            Text(
                stringResource(R.string.settings_live_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SectionCard(stringResource(R.string.font_title)) { AppFontPicker() }
        SectionCard(stringResource(R.string.tabbar_title)) {
            SwitchRow(stringResource(R.string.tabbar_floating), settings.floatingTabBar) { on -> onChange { it.copy(floatingTabBar = on) } }
            Text(
                stringResource(R.string.tabbar_floating_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (GlassSetting.supported && settings.floatingTabBar) {
                val glassContext = LocalContext.current
                SwitchRow(stringResource(R.string.glass_switch), GlassSetting.enabled) { on -> GlassSetting.setEnabled(glassContext, on) }
                Text(
                    stringResource(R.string.glass_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (GlassSetting.enabled) {
                    HapticSlider(
                        value = GlassSetting.strength.toFloat(),
                        onValueChange = { v -> GlassSetting.setStrength(glassContext, v.roundToInt()) },
                        valueRange = GlassSetting.LOW.toFloat()..GlassSetting.HIGH.toFloat(),
                        steps = 1,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    )
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        listOf(
                            GlassSetting.LOW to R.string.glass_soft,
                            GlassSetting.MEDIUM to R.string.glass_medium,
                            GlassSetting.HIGH to R.string.glass_strong,
                        ).forEach { (value, label) ->
                            Text(
                                stringResource(label),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (GlassSetting.strength == value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        if (ScrollBlurSetting.supported) {
            // On at High by default (needs Android 13).
            SectionCard(stringResource(R.string.scroll_blur_title)) {
                val context = LocalContext.current
                Text(stringResource(R.string.scroll_blur_desc), style = MaterialTheme.typography.bodyMedium)
                // Three stops: Off, Low, High. The stop labels sit under the track and the chosen one is highlighted.
                val stops = listOf(
                    ScrollBlurSetting.OFF to R.string.scroll_blur_off,
                    ScrollBlurSetting.LOW to R.string.scroll_blur_low,
                    ScrollBlurSetting.HIGH to R.string.scroll_blur_high,
                )
                HapticSlider(
                    value = ScrollBlurSetting.level.toFloat(),
                    onValueChange = { v ->
                        val level = v.roundToInt().coerceIn(ScrollBlurSetting.OFF, ScrollBlurSetting.HIGH)
                        if (level != ScrollBlurSetting.level) ScrollBlurSetting.set(context, level)
                    },
                    valueRange = ScrollBlurSetting.OFF.toFloat()..ScrollBlurSetting.HIGH.toFloat(),
                    steps = 1,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    stops.forEach { (value, label) ->
                        Text(
                            stringResource(label),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (ScrollBlurSetting.level == value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        SectionCard(stringResource(R.string.settings_language)) {
            LanguageSetting()
        }
    }
}

/** Settings retain their existing storage and ranges; only the editing surface changes. */
@Composable
fun SettingsSection(
    settings: AppSettings,
    export: VillageExport?,
    now: Long,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
    selectedTag: String? = null,
) {
    val context = LocalContext.current
    val b = settings.boosts
    fun boosts(f: (BoostSettings) -> BoostSettings) = onChange { it.copy(boosts = f(it.boosts)) }
    var permissionTick by remember { mutableIntStateOf(0) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionTick++ }
    val notificationsAllowed = remember(now, permissionTick) { Notifier.allowed(context) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SectionCard(stringResource(R.string.settings_section_notifications)) {
            SwitchRow(stringResource(R.string.settings_finish_alerts), settings.notificationsEnabled) { on ->
                onChange { it.copy(notificationsEnabled = on) }
                if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Notifier.allowed(context)) {
                    askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            Text(stringResource(R.string.settings_alert_desc), style = MaterialTheme.typography.bodyMedium)
            var homeOn by remember { mutableStateOf(Notifier.homeAlerts(context)) }
            var bbOn by remember { mutableStateOf(Notifier.builderBaseAlerts(context)) }
            Text(stringResource(R.string.settings_alerts_villages), style = MaterialTheme.typography.titleSmall)
            // One slider: Home Base on the left, Builder Base in the middle, both on the far right.
            var villages by remember { mutableIntStateOf(if (homeOn && !bbOn) 0 else if (bbOn && !homeOn) 1 else 2) }
            HapticSlider(
                value = villages.toFloat(),
                onValueChange = { v ->
                    val next = v.roundToInt().coerceIn(0, 2)
                    if (next != villages) {
                        villages = next
                        homeOn = next != 1
                        bbOn = next != 0
                        Notifier.setHomeAlerts(context, homeOn)
                        Notifier.setBuilderBaseAlerts(context, bbOn)
                    }
                },
                valueRange = 0f..2f,
                steps = 1,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(R.string.settings_alerts_home, R.string.settings_alerts_bb, R.string.settings_alerts_both).forEachIndexed { i, label ->
                    Text(
                        stringResource(label),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (villages == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                stringResource(
                    when (villages) {
                        0 -> R.string.settings_alerts_home_desc
                        1 -> R.string.settings_alerts_bb_desc
                        else -> R.string.settings_alerts_both_desc
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            var respectDnd by remember { mutableStateOf(Notifier.respectDnd(context)) }
            SwitchRow(stringResource(R.string.settings_follow_dnd), respectDnd) { on ->
                respectDnd = on
                Notifier.setRespectDnd(context, on)
            }
            Text(stringResource(R.string.settings_follow_dnd_desc), style = MaterialTheme.typography.bodyMedium)
            var liveOn by remember { mutableStateOf(com.killersparrow1.clashtrackers.notify.LiveStatus.enabled(context)) }
            val liveScope = rememberCoroutineScope()
            SwitchRow(stringResource(R.string.settings_live_status), liveOn) { on ->
                liveOn = on
                com.killersparrow1.clashtrackers.notify.LiveStatus.setEnabled(context, on)
                liveScope.launch { SyncRunner.refreshWidgets(context.applicationContext, "settings") }
            }
            Text(stringResource(R.string.settings_live_status_desc), style = MaterialTheme.typography.bodyMedium)
            var idleOn by remember { mutableStateOf(IdleAlert.enabled(context)) }
            var idleHours by remember { mutableIntStateOf(IdleAlert.hours(context)) }
            val idleScope = rememberCoroutineScope()
            SwitchRow(stringResource(R.string.settings_idle_alert), idleOn) { on ->
                idleOn = on
                IdleAlert.setEnabled(context, on)
                idleScope.launch { SyncRunner.refreshWidgets(context.applicationContext, "settings") }
            }
            Text(stringResource(R.string.settings_idle_alert_desc, idleHours), style = MaterialTheme.typography.bodyMedium)
            if (idleOn) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IdleAlert.CHOICES.forEach { h ->
                        FilterChip(
                            selected = idleHours == h,
                            onClick = {
                                idleHours = h
                                IdleAlert.setHours(context, h)
                                idleScope.launch { SyncRunner.refreshWidgets(context.applicationContext, "settings") }
                            },
                            label = { Text("$h h") },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }
            if (settings.notificationsEnabled && !notificationsAllowed) {
                Text(stringResource(R.string.settings_notif_blocked), color = MaterialTheme.colorScheme.error)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    OutlinedButton(onClick = { askPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                        Text(stringResource(R.string.settings_allow_notif))
                    }
                }
                OutlinedButton(onClick = { openNotificationSettings(context); permissionTick++ }) { Text(stringResource(R.string.settings_notif_settings)) }
            }
            Text(
                stringResource(R.string.settings_battery_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = { openAppSettings(context) }) { Text(stringResource(R.string.settings_battery_btn)) }
        }
        SectionCard(stringResource(R.string.helper_settings_title)) {
            var helperOn by remember { mutableStateOf(com.killersparrow1.clashtrackers.notify.HelperAlerts.enabled(context)) }
            SwitchRow(stringResource(R.string.helper_settings_enable), helperOn) { on ->
                helperOn = on; com.killersparrow1.clashtrackers.notify.HelperAlerts.setEnabled(context, on)
            }
            Text(stringResource(R.string.helper_settings_desc), style = MaterialTheme.typography.bodyMedium)
        }
        SectionCard(stringResource(R.string.ev_settings_title)) {
            var evOn by remember { mutableStateOf(EventAlerts.enabled(context)) }
            var lead by remember { mutableStateOf(EventAlerts.leadSec(context)) }
            SwitchRow(stringResource(R.string.ev_settings_enable), evOn) { on -> evOn = on; EventAlerts.setEnabled(context, on) }
            Text(stringResource(R.string.ev_settings_desc), style = MaterialTheme.typography.bodyMedium)
            if (evOn) {
                Text(stringResource(R.string.ev_settings_lead), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        3600L to R.string.ev_lead_1h, 6 * 3600L to R.string.ev_lead_6h, 24 * 3600L to R.string.ev_lead_24h,
                    ).forEach { (sec, label) ->
                        androidx.compose.material3.FilterChip(
                            selected = lead == sec,
                            onClick = { lead = sec; EventAlerts.setLeadSec(context, sec) },
                            label = { Text(stringResource(label)) },
                        )
                    }
                }
            }
        }
        SectionCard(stringResource(R.string.settings_section_clock_tower)) {
            val ctScope = rememberCoroutineScope()
            var ctTrack by remember { mutableStateOf(ClockTowerTracking.enabled(context)) }
            SwitchRow(stringResource(R.string.settings_clock_tower), ctTrack) { on ->
                ctTrack = on
                ClockTowerTracking.setEnabled(context, on)
                ctScope.launch { SyncRunner.refreshWidgets(context.applicationContext, "settings") }
            }
            Text(stringResource(R.string.settings_clock_tower_desc), style = MaterialTheme.typography.bodyMedium)
            var ctAlert by remember { mutableStateOf(ClockTowerTracking.alertEnabled(context)) }
            SwitchRow(stringResource(R.string.settings_clock_tower_alert), ctAlert) { on ->
                ctAlert = on
                ClockTowerTracking.setAlertEnabled(context, on)
                ctScope.launch { SyncRunner.refreshWidgets(context.applicationContext, "settings") }
            }
            Text(stringResource(R.string.settings_clock_tower_alert_desc), style = MaterialTheme.typography.bodyMedium)
        }
        if (CompanionPrefs.AVAILABLE) SectionCard(stringResource(R.string.companion_section)) {
            var cOn by remember { mutableStateOf(CompanionPrefs.enabled(context)) }
            var cBar by remember { mutableStateOf(CompanionPrefs.bar(context)) }
            var cNotif by remember { mutableStateOf(CompanionPrefs.notification(context)) }
            var cTick by remember { mutableIntStateOf(0) }
            val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
            androidx.compose.runtime.DisposableEffect(owner) {
                val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) cTick++ }
                owner.lifecycle.addObserver(obs)
                onDispose { owner.lifecycle.removeObserver(obs) }
            }
            val serviceOn = remember(cTick) { CompanionPrefs.serviceEnabled(context) }
            val notifOk = remember(cTick, permissionTick) { Notifier.allowed(context) }
            SwitchRow(stringResource(R.string.companion_enable), cOn) { on ->
                cOn = on; CompanionPrefs.setEnabled(context, on); CompanionService.refresh()
            }
            Text(stringResource(R.string.companion_enable_desc), style = MaterialTheme.typography.bodyMedium)
            // The accessibility reminder can be paused ("Remind me later") or stopped ("Don't ask again") from its pop-up; this brings it back.
            var reminderTick by remember { mutableIntStateOf(0) }
            val reminderPaused = remember(reminderTick, cTick) { !AccessibilityReminder.shouldAsk(context) }
            if (!serviceOn && reminderPaused) {
                Text(
                    stringResource(if (AccessibilityReminder.never(context)) R.string.access_reminder_off else R.string.access_reminder_paused),
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedButton(onClick = { AccessibilityReminder.reset(context); reminderTick++ }) {
                    Text(stringResource(R.string.access_reminder_on))
                }
            }
            if (cOn) {
                SwitchRow(stringResource(R.string.companion_bar), cBar) { on -> cBar = on; CompanionPrefs.setBar(context, on); CompanionService.refresh() }
                if (cBar) Text(stringResource(R.string.companion_bar_hint), style = MaterialTheme.typography.bodySmall)
                SwitchRow(stringResource(R.string.companion_notification), cNotif) { on ->
                    cNotif = on; CompanionPrefs.setNotification(context, on); CompanionService.refresh()
                }
                Text(
                    stringResource(if (serviceOn) R.string.companion_access_on else R.string.companion_access_off),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (!serviceOn) {
                    OutlinedButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) { Text(stringResource(R.string.companion_open_access)) }
                }
                if (cNotif && !notifOk) {
                    Text(stringResource(R.string.companion_notif_missing), style = MaterialTheme.typography.bodyMedium)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        OutlinedButton(onClick = { askPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                            Text(stringResource(R.string.companion_grant_notif))
                        }
                    }
                }
                Text(stringResource(R.string.companion_hint), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }) { Text(stringResource(R.string.companion_open_app_info)) }
            }
        }
        ShizukuCard()
        SectionCard(stringResource(R.string.settings_section_gold_pass)) {
            val gpScope = rememberCoroutineScope()
            var gpOpen by remember { mutableStateOf(false) }
            val gp = remember(selectedTag, GoldPassStore.version) { GoldPassStore.answer(context, selectedTag) }
            Text(
                if (gp.month == null) stringResource(R.string.gold_pass_not_set)
                else if (gp.gold) stringResource(R.string.gold_pass_summary_gold, gp.builder, gp.research)
                else stringResource(R.string.gold_pass_silver_summary),
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(onClick = { gpOpen = true }) { Text(stringResource(R.string.gold_pass_change)) }
            var gpAsk by remember { mutableStateOf(GoldPassStore.askMonthly(context)) }
            SwitchRow(stringResource(R.string.gold_pass_ask_monthly), gpAsk) { on -> gpAsk = on; GoldPassStore.setAskMonthly(context, on) }
            if (gpOpen) {
                GoldPassDialog(
                    initial = gp,
                    laterLabel = stringResource(android.R.string.cancel),
                    onSave = { gold, b, r ->
                        GoldPassStore.save(context, selectedTag, GoldPassLogic.monthKey(now), gold, b, r)
                        gpOpen = false
                        gpScope.launch { SyncRunner.refreshWidgets(context.applicationContext, "settings") }
                    },
                    onLater = { gpOpen = false },
                )
            }
        }
        SectionCard(stringResource(R.string.settings_section_builders)) {
            val derived = export?.derivedTotalBuilders ?: AppSettings.DEFAULT_TOTAL_BUILDERS
            NumberSetting(
                title = stringResource(R.string.settings_total_builders),
                value = settings.totalBuildersOverride,
                automatic = derived,
                range = 1..10,
                unit = stringResource(R.string.unit_builders),
                description = stringResource(R.string.settings_builders_desc),
                automaticLabel = stringResource(R.string.settings_auto_builders),
            ) { value -> onChange { it.copy(totalBuildersOverride = value) } }
            SwitchRow(stringResource(R.string.settings_boost_goblin), b.boostsApplyToGoblin) { on ->
                boosts { it.copy(boostsApplyToGoblin = on) }
            }
        }
        CollapsibleCard(stringResource(R.string.settings_section_potions), "settings_potions") {
            Text(stringResource(R.string.settings_potions_desc), style = MaterialTheme.typography.bodyMedium)
            HoursSetting(stringResource(R.string.potion_builder), b.builderPotionSavingSec, 1..47) { value -> boosts { it.copy(builderPotionSavingSec = value) } }
            HoursSetting(stringResource(R.string.potion_bite), b.builderBiteSavingSec, 1..23) { value -> boosts { it.copy(builderBiteSavingSec = value) } }
            HoursSetting(stringResource(R.string.potion_soup), b.studySoupSavingSec, 1..23) { value -> boosts { it.copy(studySoupSavingSec = value) } }
            HoursSetting(stringResource(R.string.potion_research), b.researchPotionSavingSec, 1..47) { value -> boosts { it.copy(researchPotionSavingSec = value) } }
            HoursSetting(stringResource(R.string.potion_pet), b.petPotionSavingSec, 1..47) { value -> boosts { it.copy(petPotionSavingSec = value) } }
        }
        CollapsibleCard(stringResource(R.string.settings_section_helpers), "settings_helpers") {
            Text(stringResource(R.string.settings_helpers_desc), style = MaterialTheme.typography.bodyMedium)
            NumberSetting(
                title = stringResource(R.string.helper_apprentice),
                value = b.apprenticeSavingSecOverride?.div(H)?.toInt(),
                automatic = export?.helper(GameIds.HELPER_BUILDERS_APPRENTICE)?.level,
                range = 1..24,
                unit = stringResource(R.string.unit_hours_per_session),
                automaticLabel = stringResource(R.string.settings_auto_helper),
            ) { value -> boosts { it.copy(apprenticeSavingSecOverride = value?.times(H)) } }
            NumberSetting(
                title = stringResource(R.string.helper_lab_assistant),
                value = b.labAssistantSavingSecOverride?.div(H)?.toInt(),
                automatic = export?.helper(GameIds.HELPER_LAB_ASSISTANT)?.level,
                range = 1..24,
                unit = stringResource(R.string.unit_hours_per_session),
                automaticLabel = stringResource(R.string.settings_auto_helper),
            ) { value -> boosts { it.copy(labAssistantSavingSecOverride = value?.times(H)) } }
            NumberSetting(
                title = stringResource(R.string.settings_helper_interval),
                value = (b.helperPeriodSec / H).toInt(),
                range = 2..48,
                unit = stringResource(R.string.unit_hours),
                description = stringResource(R.string.settings_interval_desc),
            ) { value -> value?.let { hours -> boosts { it.copy(helperPeriodSec = hours * H) } } }
        }
        OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.settings_reset))
        }
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.settings_reset_title)) },
            text = { Text(stringResource(R.string.settings_reset_text)) },
            confirmButton = {
                TextButton(onClick = {
                    onChange { AppSettings(liveCountdown = it.liveCountdown, playerName = it.playerName) }
                    confirmReset = false
                }) { Text(stringResource(R.string.action_reset)) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun HoursSetting(title: String, seconds: Long, range: IntRange, onSet: (Long) -> Unit) {
    NumberSetting(
        title = title,
        value = (seconds / H).toInt(),
        range = range,
        unit = stringResource(R.string.unit_hours_saved),
        description = stringResource(R.string.speed_x, seconds / H + 1),
    ) { value -> value?.let { onSet(it * H) } }
}

@Composable
private fun NumberSetting(
    title: String,
    value: Int?,
    range: IntRange,
    unit: String,
    description: String? = null,
    automatic: Int? = null,
    automaticLabel: String? = null,
    onSet: (Int?) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val valueLabel = when {
        value != null -> stringResource(R.string.value_unit, value, unit.lowercase())
        automatic != null -> stringResource(R.string.automatic_value, automatic, unit.lowercase())
        else -> stringResource(R.string.automatic_missing)
    }
    val current = value ?: automatic ?: range.first
    SettingRow(
        title, valueLabel, description,
    ) { editing = true }
    if (editing) {
        SettingValueDialog(
            title = title,
            initialValue = value ?: automatic ?: range.first,
            range = range,
            unit = unit,
            automaticLabel = automaticLabel,
            onSave = { onSet(it); editing = false },
            onDismiss = { editing = false },
        )
    }
}

@Composable
private fun SettingRow(title: String, value: String, description: String? = null, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    ListItem(
        trailingContent = trailing,
        headlineContent = { Text(title, style = MaterialTheme.typography.titleSmall) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(value, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyLarge)
                description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = stringResource(R.string.edit_title, title), onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

/** A tick-box option on a rounded tile: the whole tile toggles, the box only shows the state. */
@Composable
internal fun CheckRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val tile = if (checked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest
    val spring = remember { androidx.compose.animation.core.Animatable(1f) }
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.CompositionLocalProvider(LocalTapHaptic provides false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            .background(tile)
            .glassTouch(spring, 1.15f, tick = false)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { Haptics.toggle(view, it); onChange(it) })
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        androidx.compose.material3.Checkbox(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.graphicsLayer { scaleX = spring.value; scaleY = spring.value },
        )
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val spring = remember { androidx.compose.animation.core.Animatable(1f) }
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.CompositionLocalProvider(LocalTapHaptic provides false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .glassTouch(spring, 1.15f, tick = false)
            .toggleable(value = checked, role = Role.Switch, onValueChange = { Haptics.toggle(view, it); onChange(it) }).padding(vertical = 8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.graphicsLayer { scaleX = spring.value; scaleY = spring.value },
        )
    }
    }
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }.onFailure { openAppSettings(context) }
}

fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}


/** Language picker: "System default" plus every language listed in res/xml/locales_config.xml. */
@Composable
private fun LanguageSetting() {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    val systemLabel = stringResource(R.string.language_system)
    val languages = remember { LanguageManager.available(context) }
    val options = listOf(LanguageManager.SYSTEM to systemLabel) + languages
    val currentLabel = options.firstOrNull { LanguageManager.isSelected(context, it.first) }?.second ?: systemLabel
    SettingRow(stringResource(R.string.language_row), currentLabel, stringResource(R.string.language_desc)) { open = true }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.settings_language)) },
            text = {
                Column {
                    options.forEach { (tag, name) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .clickable(role = Role.RadioButton) {
                                    open = false
                                    chooseLanguage(context, tag)
                                },
                        ) {
                            RadioButton(selected = LanguageManager.isSelected(context, tag), onClick = null)
                            Text(name, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

private fun chooseLanguage(context: Context, tag: String) {
    val app = context.applicationContext
    LanguageManager.set(context, tag)
    // Android 13+ recreates the activity itself; older versions need it done here.
    if (Build.VERSION.SDK_INT < 33) {
        var c: Context = context
        while (c is ContextWrapper && c !is Activity) c = c.baseContext
        (c as? Activity)?.recreate()
    }
    // Redraw the home-screen widgets in the new language (after the new locale is in effect).
    CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
        delay(600)
        runCatching { SyncRunner.refreshWidgets(app, "language") }
    }
}

/** Widget theme: a list like the app look, each with three colour dots. A theme picked here is for every widget. */
@Composable
private fun WidgetThemeSetting(settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit) {
    val context = LocalContext.current
    val dynamic = if (android.os.Build.VERSION.SDK_INT >= 31) {
        if (androidx.compose.foundation.isSystemInDarkTheme()) androidx.compose.material3.dynamicDarkColorScheme(context)
        else androidx.compose.material3.dynamicLightColorScheme(context)
    } else MaterialTheme.colorScheme
    val you = listOf(dynamic.primary, dynamic.secondaryContainer, dynamic.tertiary)
    val themes = listOf(
        Triple("material_you", R.string.widget_theme_material_you, you),
        Triple("clash", R.string.widget_theme_clash, listOf(Color(0xFF3D2B1F), Color(0xFFFFD24A), Color(0xFF6FD36A))),
        Triple("dark", R.string.widget_theme_dark, listOf(Color(0xFF101418), Color(0xFF2A2F37), Color(0xFFFFD24A))),
        Triple("black", R.string.widget_theme_black, listOf(Color(0xFF000000), dynamic.primary, dynamic.tertiary)),
        Triple("light", R.string.widget_theme_light, listOf(Color(0xFFF2F2F2), Color(0xFFD0D5DD), Color(0xFFFFB35C))),
    ) + if (com.killersparrow1.clashtrackers.widget.WinterVillageGate.active(context)) {
        listOf(Triple(com.killersparrow1.clashtrackers.widget.WinterVillageGate.themeId(context), R.string.widget_theme_winter, listOf(Color(0xFFF4FAFF), Color(0xFFC62828), Color(0xFF2E7D4F))))
    } else emptyList()
    Text(stringResource(R.string.widget_theme), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Column(Modifier.selectableGroup()) {
        for ((key, label, dots) in themes) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .selectable(selected = settings.widgetTheme == key, role = Role.RadioButton) {
                        if (com.killersparrow1.clashtrackers.core.WinterVillage.isWinter(key)) {
                            com.killersparrow1.clashtrackers.widget.WinterVillageGate.rememberPrevious(context, 0, settings.widgetTheme)
                        }
                        onChange { it.copy(widgetTheme = key) }
                        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
                            delay(300)
                            // A theme picked here is for every widget; each widget's own choice (from its settings) is dropped.
                            runCatching { com.killersparrow1.clashtrackers.data.StateRepository(context).clearWidgetThemes() }
                            runCatching { SyncRunner.refreshWidgets(context, "theme") }
                        }
                    },
            ) {
                RadioButton(selected = settings.widgetTheme == key, onClick = null)
                Text(stringResource(label), modifier = Modifier.padding(start = 12.dp).weight(1f), style = MaterialTheme.typography.bodyLarge)
                Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                    for (c in dots) {
                        androidx.compose.foundation.layout.Box(
                            Modifier.size(22.dp)
                                .background(c, androidx.compose.foundation.shape.CircleShape)
                                .border(1.dp, MaterialTheme.colorScheme.outline, androidx.compose.foundation.shape.CircleShape),
                        )
                    }
                }
            }
        }
    }
}

/** The app's own look: a list of looks, each with three colour dots; the change shows at once. */
@Composable
private fun AppLookPicker() {
    val context = LocalContext.current
    val current = com.killersparrow1.clashtrackers.ui.theme.AppLookStore.get(context)
    Text(stringResource(R.string.look_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.selectableGroup()) {
        for (look in com.killersparrow1.clashtrackers.ui.theme.AppLook.entries) {
            val label = when (look) {
                com.killersparrow1.clashtrackers.ui.theme.AppLook.MATERIAL_YOU -> R.string.look_material_you
                com.killersparrow1.clashtrackers.ui.theme.AppLook.MATERIAL_LIGHT -> R.string.look_material_light
                com.killersparrow1.clashtrackers.ui.theme.AppLook.MATERIAL_DARK -> R.string.look_material_dark
                com.killersparrow1.clashtrackers.ui.theme.AppLook.CLEAN -> R.string.look_clean
                com.killersparrow1.clashtrackers.ui.theme.AppLook.CLASSIC -> R.string.look_classic
                com.killersparrow1.clashtrackers.ui.theme.AppLook.GAME -> R.string.look_game
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .selectable(selected = look == current, role = Role.RadioButton) {
                        com.killersparrow1.clashtrackers.ui.theme.AppLookStore.set(context, look)
                    },
            ) {
                RadioButton(selected = look == current, onClick = null)
                // Every look has a small icon.
                val icon = when (look) {
                    com.killersparrow1.clashtrackers.ui.theme.AppLook.MATERIAL_YOU -> R.drawable.ic_look_palette
                    com.killersparrow1.clashtrackers.ui.theme.AppLook.MATERIAL_LIGHT -> R.drawable.ic_look_light
                    com.killersparrow1.clashtrackers.ui.theme.AppLook.MATERIAL_DARK -> R.drawable.ic_look_dark
                    com.killersparrow1.clashtrackers.ui.theme.AppLook.CLEAN -> R.drawable.ic_look_clean
                    com.killersparrow1.clashtrackers.ui.theme.AppLook.CLASSIC -> R.drawable.ic_look_classic
                    com.killersparrow1.clashtrackers.ui.theme.AppLook.GAME -> R.drawable.ic_look_game
                }
                if (icon != null) {
                    androidx.compose.material3.Icon(
                        androidx.compose.ui.res.painterResource(icon), contentDescription = null,
                        modifier = Modifier.padding(start = 12.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(stringResource(label), modifier = Modifier.padding(start = 12.dp).weight(1f), style = MaterialTheme.typography.bodyLarge)
                Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                    for (c in look.swatch) {
                        androidx.compose.foundation.layout.Box(
                            Modifier.size(22.dp)
                                .background(androidx.compose.ui.graphics.Color(c), androidx.compose.foundation.shape.CircleShape)
                                .border(1.dp, MaterialTheme.colorScheme.outline, androidx.compose.foundation.shape.CircleShape),
                        )
                    }
                }
            }
        }
    }
}

/** The font of titles as an Android drop-down: Lilita One, the phone's own font, and the official Clash font. */
@Composable
private fun AppFontPicker() {
    val context = LocalContext.current
    val store = AppFontStore
    val current = store.get(context)
    val choices = AppFont.entries
    fun label(f: AppFont) = when (f) {
        AppFont.CLASH -> R.string.font_clash
        AppFont.SYSTEM -> R.string.font_system
        AppFont.SUPERCELL -> R.string.font_supercell
    }
    var open by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        androidx.compose.material3.OutlinedCard(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(label(current)), modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = store.family(context, current), fontSize = (16f * store.scale(current)).sp),
                )
                androidx.compose.material3.Icon(
                    androidx.compose.ui.res.painterResource(R.drawable.ic_dropdown), contentDescription = null,
                    modifier = Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (font in choices) {
                androidx.compose.material3.DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(label(font)),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = store.family(context, font), fontSize = (16f * store.scale(font)).sp),
                        )
                    },
                    onClick = { store.set(context, font); open = false },
                )
            }
        }
    }
}
