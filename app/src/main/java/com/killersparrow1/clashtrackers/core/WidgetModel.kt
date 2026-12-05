package com.killersparrow1.clashtrackers.core

/**
 * When a job counts as finished. The widget rows, the notifications and the alarms all use this.
 *
 * A job with [GRACE_SEC] seconds or less left is already finished. So a redraw that lands just
 * before the finish (an alarm delivered early, or `now` truncated to whole seconds) draws
 * "Completed ✓", not a chronometer that would tick past zero into negative numbers.
 */
object Finish {
    const val GRACE_SEC = 2L

    fun isDone(finishAt: Long, now: Long): Boolean = finishAt - now <= GRACE_SEC
}

/**
 * Everything the widget shows. Built without Android so it
 * can be unit tested; the RemoteViews renderer only maps it onto views.
 */
data class WidgetModel(
    val hasData: Boolean,
    val playerName: String,
    val townHall: Int?,
    /** Running regular builder jobs (the Goblin is not counted). */
    val buildersBusy: Int,
    val buildersTotal: Int,
    /** The event Goblin Builder's job is still running: header shows `+ Goblin`. */
    val goblinWorking: Boolean,
    val bite: BoostPill,
    val builderPotion: BoostPill,
    val researchPotion: BoostPill,
    val petPotion: BoostPill,
    /** Builder Base Clock Tower potion; tap adds 30 minutes (one potion). */
    val clockTowerPotion: BoostPill = BoostPill(BoostType.CLOCK_TOWER_POTION, null),
    /** One row per builder job (finished ones say Completed); free builders get no rows. */
    val builderRows: List<WidgetRow>,
    val labRow: WidgetRow,
    val petRow: WidgetRow,
    /** Helper status (or the sync-failed message), left side of the footer. */
    val footerLeft: List<FooterPart>,
    /** `synced 14m ago`, right side of the footer. */
    val footerRight: String,
    val syncFailed: Boolean,
    /**
     * Next time (epoch s) something other than a countdown's own ticking changes: a job finishing,
     * a potion/helper window edge (progress bars), a pill's minutes, the footer's sync age.
     */
    val nextChangeAt: Long?,
    /** Builder Base builder jobs (empty when none are running, which hides the section). */
    val bbRows: List<WidgetRow> = emptyList(),
    /** Star Laboratory row: the running upgrade, or an idle row (like the Laboratory's) when the village has one and it is free; null without a Star Laboratory. */
    val starLabRow: WidgetRow? = null,
    val accountTag: String = "",
    val widgetTheme: String = "material_you",
    /** Lab jobs after [labRow]: the Goblin researcher works in parallel, so two lab jobs can run at once. */
    val extraLabRows: List<WidgetRow> = emptyList(),
    /** Localized labels/units used while building; keep for the renderer and the Support preview. */
    val text: WidgetText = WidgetText.EN,
    /** Study Soup button on the Lab line. */
    val soup: BoostPill = BoostPill(BoostType.STUDY_SOUP, null),
    /** Clock Tower cooldown chip on the Builder Base line; null when there is no valid cooldown to show. */
    val clockTower: ClockTowerPill? = null,
    /** Town Hall 19 theme shown in the app ("archer", ...), or null for the plain picture. */
    val townHallTheme: String? = null,
    /** Themes the account owns and can pick from (only Town Hall 19); the picker needs two or more. */
    val townHallThemes: List<String> = emptyList(),
) {
    /** Show the Builder Base section only when there is something running or just finished there. */
    val showBuilderBase: Boolean get() = bbRows.isNotEmpty() || (starLabRow != null && starLabRow.kind != RowKind.IDLE)
    val buildersLabel: String get() = "${text.builders} $buildersBusy/$buildersTotal"
    val title: String get() = townHall?.let { "$playerName ${text.formatTownHall(it)}" } ?: playerName
    /** Every lab row, soonest finish first (just [labRow] unless the Goblin researcher is also working). */
    val labRows: List<WidgetRow> get() = listOf(labRow) + extraLabRows
    val allRows: List<WidgetRow> get() = builderRows + labRows + petRow + bbRows + listOfNotNull(starLabRow)

    /** The running timer that finishes first, Home Village and Builder Base together; null when nothing runs. */
    val nextRow: WidgetRow? get() = allRows.filter { it.kind == RowKind.RUNNING && it.finishAt != null }.minByOrNull { it.finishAt!! }

    /** Picks the top [maxRows] soonest finishing running timers across builders, lab, and pets. */
    fun topTimers(maxRows: Int = 3): Pair<List<WidgetRow>, Int> {
        val running = (builderRows + labRows + listOf(petRow))
            .filter { it.kind == RowKind.RUNNING && it.finishAt != null }
            .sortedBy { it.finishAt }
        val selected = running.take(maxRows)
        return selected to maxOf(0, running.size - selected.size)
    }
}

/** A potion/snack button on a section line: `Bite` / `+1` when idle, minutes left when running. */
data class BoostPill(
    val type: BoostType,
    val secondsLeft: Long?,
    /** A boost of this type is running or queued, so the small `−` (undo) is shown. */
    val canUndo: Boolean = secondsLeft != null,
    val localized: WidgetText = WidgetText.EN,
) {
    val active: Boolean get() = secondsLeft != null
    val text: String
        get() = secondsLeft?.let(localized::formatPill)
            ?: when (type) {
                BoostType.BUILDER_BITE -> localized.bite
                BoostType.STUDY_SOUP -> localized.soup
                else -> localized.plusOne
            }
}

/**
 * Read-only chip: time until the Builder Base Clock Tower can be used again (gold while its boost runs).
 * When the cooldown is over, or the export shows none, it stays as a gold check mark ([ready]).
 */
data class ClockTowerPill(
    val secondsLeft: Long,
    val boostActive: Boolean,
    val level: Int? = null,
    val localized: WidgetText = WidgetText.EN,
    val ready: Boolean = false,
) {
    val text: String get() = if (ready) READY_MARK else localized.formatPill(secondsLeft)
    /** Drawn in the highlighted (gold) style: a running boost, or ready to use. */
    val highlighted: Boolean get() = boostActive || ready

    companion object { const val READY_MARK = "\u2713" }
}

enum class FooterTone { NORMAL, IDLE, ERROR }

data class FooterPart(val text: String, val tone: FooterTone = FooterTone.NORMAL)

enum class RowKind { RUNNING, COMPLETED, IDLE }

/** The small button at the right of a row. */
enum class RowButton {
    /** Space kept, nothing drawn (pets, finished rows). */
    NONE,
    /** Green `+`: link the helper here. */
    LINK,
    /** Gold badge: the Builder's Apprentice works on this job. */
    APPRENTICE,
    /** Gold badge: the Lab Assistant works on this job. */
    LAB_ASSISTANT,
}

data class WidgetRow(
    val kind: RowKind,
    /** `Inferno Tower`, `Cake-A-Pult Damage`, `Laboratory`. */
    val name: String,
    /** Shown after the arrow, e.g. `12`; `(new)` without an arrow for a building under construction. */
    val levelText: String?,
    val showArrow: Boolean,
    /** Icon files to try in order: `assets/icons/<id>.webp` (or `.png`). */
    val iconIds: List<Int>,
    /** Placeholder when no icon file exists, e.g. `IT`. */
    val initials: String,
    val finishAt: Long?,
    /** Wall-clock seconds until [finishAt] at build time. */
    val remaining: Long,
    /** 0..1, how much of the full upgrade is done. */
    val progress: Float,
    val button: RowButton,
    val goblin: Boolean = false,
    val jobKey: String? = null,
    /** Level being upgraded to, so the widget can pick that level's art (`<id>_<level>.webp`); null = one icon for all levels. */
    val iconLevel: Int? = null,
    val text: WidgetText = WidgetText.EN,
) {
    /** `Inferno Tower → 12`, `Super Wizard Tower (new)`. */
    val label: String
        get() = when {
            levelText == null -> name
            showArrow -> "$name → $levelText"
            else -> "$name $levelText"
        }

    /** Text when the per-second countdown is off (or for previews): `1d 20h`, `Completed`, `Idle`. */
    val staticStatus: String
        get() = when (kind) {
            RowKind.RUNNING -> text.formatRemaining(remaining)
            RowKind.COMPLETED -> text.completed
            RowKind.IDLE -> text.idle
        }
}

object WidgetModelBuilder {
    const val COMPLETED = "Completed"
    const val IDLE = "Idle"
    const val SYNC_FAILED = "Sync failed — copy data and tap Sync"
    const val NO_DATA = "Copy village data in Clash, then tap Sync"

    fun build(
        state: AppState,
        settings: AppSettings,
        names: NameMap,
        times: UpgradeTimes,
        now: Long,
        accountTag: String = "",
        widgetTheme: String = "material_you",
        text: WidgetText = WidgetText.EN,
        goldPass: GoldPassReduction = GoldPassReduction.NONE,
    ): WidgetModel {
        val export = state.export
        val pills = { type: BoostType ->
            BoostPill(type, boostLeft(state.boosts, type, now), state.boosts.any { it.type == type && it.end > now }, text)
        }
        if (export == null) {
            return WidgetModel(
                hasData = false, playerName = settings.displayName, townHall = null,
                buildersBusy = 0, buildersTotal = settings.totalBuilders(null), goblinWorking = false,
                bite = pills(BoostType.BUILDER_BITE), builderPotion = pills(BoostType.BUILDER_POTION),
                researchPotion = pills(BoostType.RESEARCH_POTION), petPotion = pills(BoostType.PET_POTION),
                clockTowerPotion = pills(BoostType.CLOCK_TOWER_POTION),
                builderRows = emptyList(),
                labRow = idleRow(text.laboratory, LABORATORY, text), petRow = idleRow(text.petHouse, PET_HOUSE, text),
                footerLeft = if (state.syncFailed) listOf(FooterPart(text.syncFailed, FooterTone.ERROR)) else emptyList(),
                soup = pills(BoostType.STUDY_SOUP),
                footerRight = "", syncFailed = state.syncFailed, nextChangeAt = null,
                accountTag = accountTag,
                widgetTheme = widgetTheme,
                text = text,
            )
        }

        val engine = TimerEngine(settings.boosts)
        val at = maxOf(now, export.timestamp) // the engine starts at T0
        val finish = export.jobs.associate {
            it.key to engine.finishTime(it, export, state.links, state.boosts, state.activeBoosts.modifiers, state.eventSettings.events)
        }
        fun running(job: Job) = !Finish.isDone(finish.getValue(job.key), now)

        fun row(job: Job): WidgetRow {
            val finishAt = finish.getValue(job.key)
            val done = Finish.isDone(finishAt, now)
            val workLeft = if (done) 0L else engine.remainingAt(job, export, state.links, state.boosts, state.activeBoosts.modifiers, state.eventSettings.events, at)
            // The game data has the base time. With a Gold Pass the real upgrade was shorter, so try that first;
            // it is only used when it still covers what is left, otherwise fall back to the base time.
            val base = times.fullTime(job)
            val full = base?.let { goldPass.reduce(it, job.category) }?.takeIf { it >= job.remainingAtT0 }
                ?: base?.takeIf { it >= job.remainingAtT0 }
                ?: maxOf(state.firstRemaining[job.key] ?: 0L, job.remainingAtT0)
            val title = names.title(job)
            val button = when {
                done -> RowButton.NONE
                job.key == state.links.apprenticeJobKey -> RowButton.APPRENTICE
                job.key == state.links.labAssistantJobKey -> RowButton.LAB_ASSISTANT
                job.category == JobCategory.PET -> RowButton.NONE
                else -> RowButton.LINK
            }
            return WidgetRow(
                kind = if (done) RowKind.COMPLETED else RowKind.RUNNING,
                name = title,
                levelText = if (job.isNewBuilding) text.newSuffix else job.targetLevel.toString(),
                showArrow = !job.isNewBuilding,
                iconIds = listOfNotNull(job.dataId, job.typeDataId, job.parentDataId).distinct(),
                initials = initials(title),
                finishAt = finishAt,
                remaining = if (done) 0 else finishAt - now,
                progress = if (done || full <= 0) 1f else (1.0 - workLeft.toDouble() / full).coerceIn(0.0, 1.0).toFloat(),
                button = button,
                goblin = job.isGoblin,
                jobKey = job.key,
                iconLevel = if (job.source == JobSource.MODULE) null else job.targetLevel,
                text = text,
            )
        }

        fun sorted(jobs: List<Job>) = jobs.sortedBy { finish.getValue(it.key) }

        // Free builders get no rows; finished jobs stay as "Completed" until the next sync.
        // The Goblin's row disappears once it is done (it is not one of the player's builders).
        val builderRows = sorted(export.builderJobs).filter { !it.isGoblin || running(it) }.map(::row)
        // Two lab jobs can run at once (regular research + the Goblin researcher): show all of them.
        val labRowsSorted = sorted(export.labJobs).map(::row)
        val labRow = labRowsSorted.firstOrNull() ?: idleRow(text.laboratory, LABORATORY, text, export.labLevel)
        val petRow = sorted(export.petJobs).firstOrNull()?.let(::row) ?: idleRow(text.petHouse, PET_HOUSE, text)

        // Builder Base: plain countdowns (no helpers or potions there). Free builders get no rows.
        val bbRows = sorted(export.bbBuilderJobs).map(::row)
        // Like the Laboratory: a free Star Laboratory still gets a row (picture of its current level), as long as the village has one.
        val starLabRow = sorted(export.starLabJobs).firstOrNull()?.let(::row)
            ?: if (export.hasStarLab) idleRow(text.starLab, GameIds.STAR_LABORATORY, text, export.starLabLevel) else null

        val footerLeft = if (state.syncFailed) {
            listOf(FooterPart(text.syncFailed, FooterTone.ERROR))
        } else {
            helperStatus(
                apprentice = runningJob(state.links.apprenticeJobKey, export, ::running)?.let { shortName(it, names) },
                assistant = runningJob(state.links.labAssistantJobKey, export, ::running)?.let { shortName(it, names) },
                text = text,
            )
        }

        // Edges after which the model itself changes (countdown text edges are added by WidgetSchedule).
        // Clock Tower cooldown: absolute end = export time + remaining; hidden once it has passed.
        val ctEnd = export.clockTowerCooldownRemaining?.let { export.timestamp + it }
        val ctBoostEnd = export.clockTowerBoostRemaining?.let { export.timestamp + it }
        val clockTower = when {
            ctEnd != null && ctEnd > now ->
                ClockTowerPill(ctEnd - now, boostActive = ctBoostEnd != null && ctBoostEnd > now, level = export.clockTowerLevel, localized = text)
            // The village has a Clock Tower and its cooldown is over (or none was exported): ready to use.
            export.clockTowerLevel != null ->
                ClockTowerPill(0, boostActive = false, level = export.clockTowerLevel, localized = text, ready = true)
            else -> null
        }
        val edges = buildList {
            clockTower?.takeIf { !it.ready }?.let { add(now + pillEdgeIn(it.secondsLeft)); add(ctEnd!!) }
            ctBoostEnd?.takeIf { it > now }?.let { add(it) }
            // A row turns Completed GRACE_SEC before its finish; redraw again GRACE_SEC after it as a safety net.
            finish.values.forEach { add(it - Finish.GRACE_SEC); add(it + Finish.GRACE_SEC) }
            export.jobs.filter(::running).forEach { job ->
                engine.boostsFor(job, export, state.links, state.boosts).mapNotNull { it.nextEdgeAfter(at) }.forEach(::add)
            }
            state.boosts.filter { it.end > now }.forEach { add(if (it.start > now) it.start else it.end) }
            BoostType.entries.forEach { type -> boostLeft(state.boosts, type, now)?.let { add(now + pillEdgeIn(it)) } }
            add(export.timestamp + agoEdge(now - export.timestamp))
        }

        return WidgetModel(
            hasData = true,
            playerName = settings.displayName,
            townHall = export.townHallLevel,
            buildersBusy = export.regularBuilderJobs.count(::running),
            buildersTotal = settings.totalBuilders(export),
            goblinWorking = export.builderJobs.any { it.isGoblin && running(it) },
            bite = pills(BoostType.BUILDER_BITE),
            builderPotion = pills(BoostType.BUILDER_POTION),
            researchPotion = pills(BoostType.RESEARCH_POTION),
            petPotion = pills(BoostType.PET_POTION),
            clockTowerPotion = pills(BoostType.CLOCK_TOWER_POTION),
            soup = pills(BoostType.STUDY_SOUP),
            builderRows = builderRows,
            labRow = labRow,
            petRow = petRow,
            footerLeft = footerLeft,
            footerRight = "${text.synced} ${text.formatAgo(now - export.timestamp)}",
            syncFailed = state.syncFailed,
            nextChangeAt = edges.filter { it > now }.minOrNull(),
            bbRows = bbRows,
            starLabRow = starLabRow,
            accountTag = accountTag,
            widgetTheme = widgetTheme,
            extraLabRows = labRowsSorted.drop(1),
            text = text,
            clockTower = clockTower,
            townHallTheme = TownHallThemes.resolve(export.townHallLevel, export.buildingVariants, settings.townHallTheme),
            townHallThemes = TownHallThemes.owned(export.townHallLevel, export.buildingVariants),
        )
    }

    const val LABORATORY = GameIds.LABORATORY
    const val PET_HOUSE = 1000068

    private fun idleRow(name: String, iconId: Int, text: WidgetText = WidgetText.EN, iconLevel: Int? = null) = WidgetRow(
        kind = RowKind.IDLE, name = name, levelText = null, showArrow = false, iconIds = listOf(iconId),
        initials = initials(name), finishAt = null, remaining = 0, progress = 1f, button = RowButton.NONE,
        iconLevel = iconLevel, text = text,
    )

    private fun runningJob(key: String?, export: VillageExport, running: (Job) -> Boolean): Job? =
        key?.let { k -> export.jobs.firstOrNull { it.key == k } }?.takeIf(running)

    /** Heroes by their title (`King`, `Champion`), everything else by its full name. */
    private fun shortName(job: Job, names: NameMap): String {
        val title = names.title(job)
        return if (job.source == JobSource.HERO) title.substringAfterLast(' ') else title
    }

    /**
     * `Apprentice idle · Assistant idle`, `Apprentice idle · Assistant: Baby Dragon`,
     * `Helpers: King · Baby Dragon`. Idle parts are drawn in orange.
     */
    fun helperStatus(
        apprentice: String?,
        assistant: String?,
        text: WidgetText = WidgetText.EN,
    ): List<FooterPart> =
        if (apprentice != null && assistant != null) {
            listOf(FooterPart(text.formatHelpers(apprentice, assistant)))
        } else {
            listOf(
                apprentice?.let { FooterPart(text.formatApprentice(it)) } ?: FooterPart(text.apprenticeIdle, FooterTone.IDLE),
                FooterPart(" · "),
                assistant?.let { FooterPart(text.formatAssistant(it)) } ?: FooterPart(text.assistantIdle, FooterTone.IDLE),
            )
        }

    /** `IT` for Inferno Tower, `S` for Scattershot (first letters of the first two words). */
    fun initials(name: String): String =
        name.split(' ').mapNotNull { w -> w.firstOrNull { it.isLetterOrDigit() } }
            .take(2).joinToString("").uppercase()

    /**
     * Seconds left on the running chain of [type] boosts at [now] (back-to-back windows count as one
     * run up to the end of the last one), or null if none is running.
     */
    fun boostLeft(boosts: List<BoostUse>, type: BoostType, now: Long): Long? {
        val windows = boosts.filter { it.type == type }.sortedBy { it.start }
        val current = windows.firstOrNull { now >= it.start && now < it.end } ?: return null
        var end = current.end
        for (w in windows) if (w.start <= end && w.end > end) end = w.end
        return end - now
    }

    /** Pill text: `42m`, `1h 50m`, `2h`. Minutes are rounded up so a running boost never shows `0m`. */
    fun formatPill(seconds: Long): String = WidgetText.EN.formatPill(seconds)

    /** Seconds until [formatPill] of a boost with [left] seconds changes. */
    private fun pillEdgeIn(left: Long): Long = left - 60 * ((left - 1) / 60)

    /** Seconds after T0 when [formatAgo] next changes, given [elapsed] seconds since T0. */
    private fun agoEdge(elapsed: Long): Long {
        val s = elapsed.coerceAtLeast(0)
        val unit = when {
            s < 3600 -> 60L
            s < 2 * 86400 -> 3600L
            else -> 86400L
        }
        return (s / unit + 1) * unit
    }

    /** `1d 20h`, `5h 12m`, `12m`. Minutes are rounded up so a running job never shows `0m`. */
    fun formatRemaining(seconds: Long): String = WidgetText.EN.formatRemaining(seconds)

    /** `just now`, `12m ago`, `4h ago`, `3d ago`. */
    fun formatAgo(seconds: Long): String = WidgetText.EN.formatAgo(seconds)
}

/** When the widget must be re-rendered next. */
object WidgetSchedule {
    /**
     * Epoch ms of the next re-render: the model's own next change, or the next countdown format edge
     * ([Countdown.segment]) with [liveCountdown], or the next change of the `1d 20h` text without it.
     */
    fun nextUpdateMs(model: WidgetModel, nowMs: Long, liveCountdown: Boolean): Long? {
        val candidates = buildList {
            model.nextChangeAt?.let { add(it * 1000) }
            model.allRows.filter { it.kind == RowKind.RUNNING && it.finishAt != null }.forEach { row ->
                val finishAt = row.finishAt!!
                // The row turns Completed GRACE_SEC before the finish, so the chronometer never reaches zero.
                add((finishAt - Finish.GRACE_SEC) * 1000)
                if (liveCountdown) {
                    Countdown.segment(finishAt, nowMs)?.let { add(it.nextEdgeMs) }
                } else {
                    staticTextEdge(finishAt, nowMs / 1000)?.let { add(it * 1000) }
                }
            }
        }
        return candidates.filter { it > nowMs }.minOrNull()
    }

    /** Epoch s when [WidgetModelBuilder.formatRemaining] of a job finishing at [finishAt] next changes. */
    fun staticTextEdge(finishAt: Long, now: Long): Long? {
        val left = finishAt - now
        if (left <= 0) return null
        val minutes = (left + 59) / 60
        // Under a day the text shows minutes; from a day up it only shows whole hours.
        val nextMinutes = if (minutes > 24 * 60) 60 * (minutes / 60) - 1 else minutes - 1
        val edge = finishAt - nextMinutes * 60
        return if (edge > now) edge else null
    }
}
