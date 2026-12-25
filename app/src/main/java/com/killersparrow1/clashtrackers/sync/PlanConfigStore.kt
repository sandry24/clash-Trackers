package com.killersparrow1.clashtrackers.sync

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.killersparrow1.clashtrackers.core.PlanConfig
import com.killersparrow1.clashtrackers.core.TrackType
import kotlin.math.roundToInt

/**
 * The Upgrades tab's settings (targets and priorities), one set for every village: they describe how you play,
 * not a village. Targets are kept as whole percents; anything not saved uses [PlanConfig.DEFAULT].
 */
object PlanConfigStore {
    private const val PREFS = "plan_config"
    private const val HERO = "hero."
    private const val TRACK = "track."
    /** Heroes on a break, by id. */
    private const val BREAKS = "hero_breaks"
    /** Main heroes (never wait for a builder), by id. */
    private const val MAIN = "main_heroes"

    /** Bumped on every save so screens that read it redraw. */
    var version by mutableIntStateOf(0)
        private set

    fun get(context: Context): PlanConfig {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val d = PlanConfig.DEFAULT
        val heroes = d.heroTargets.toMutableMap()
        val targets = d.targets.toMutableMap()
        for ((key, value) in p.all) {
            val pct = (value as? Int) ?: continue
            when {
                key.startsWith(HERO) -> key.removePrefix(HERO).toIntOrNull()?.let { heroes[it] = pct / 100.0 }
                key.startsWith(TRACK) -> runCatching { TrackType.valueOf(key.removePrefix(TRACK)) }.getOrNull()?.let { targets[it] = pct / 100.0 }
            }
        }
        return PlanConfig(
            heroTargets = heroes,
            defaultHeroTarget = d.defaultHeroTarget,
            targets = targets,
            labFirst = p.getBoolean("lab_first", d.labFirst),
            // Before the per-hero choice there was one switch: off meant no hero jumps the queue.
            mainHeroes = p.getStringSet(MAIN, null)?.mapNotNull { it.toIntOrNull() }?.toSet()
                ?: if (p.getBoolean("main_heroes_first", true)) d.mainHeroes else emptySet(),
            heroLimit = p.getInt("hero_limit", d.heroLimit),
            offenseFirst = p.getBoolean("offense_first", d.offenseFirst),
            apprenticeOnHeroes = p.getBoolean("apprentice_heroes", d.apprenticeOnHeroes),
            awakeSwitch = p.getBoolean("awake_switch", d.awakeSwitch),
            catchUp = p.getBoolean("catch_up", d.catchUp),
            heroBreaks = p.getStringSet(BREAKS, null).orEmpty().mapNotNull { it.toIntOrNull() }.toSet(),
            goblinBuilder = p.getBoolean("goblin_builder", d.goblinBuilder),
            goblinResearcher = p.getBoolean("goblin_researcher", d.goblinResearcher),
        )
    }

    fun save(context: Context, config: PlanConfig) {
        val e = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear()
        config.heroTargets.forEach { (id, v) -> e.putInt("$HERO$id", (v * 100).roundToInt()) }
        config.targets.forEach { (t, v) -> e.putInt("$TRACK${t.name}", (v * 100).roundToInt()) }
        e.putBoolean("lab_first", config.labFirst)
            .putStringSet(MAIN, config.mainHeroes.map { it.toString() }.toSet())
            .putInt("hero_limit", config.heroLimit)
            .putBoolean("offense_first", config.offenseFirst)
            .putBoolean("apprentice_heroes", config.apprenticeOnHeroes)
            .putBoolean("awake_switch", config.awakeSwitch)
            .putBoolean("catch_up", config.catchUp)
            .putBoolean("goblin_builder", config.goblinBuilder)
            .putBoolean("goblin_researcher", config.goblinResearcher)
            .putStringSet(BREAKS, config.heroBreaks.map { it.toString() }.toSet())
            .apply()
        version++
    }

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        version++
    }
}
