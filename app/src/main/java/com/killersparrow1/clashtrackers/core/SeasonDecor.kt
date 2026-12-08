package com.killersparrow1.clashtrackers.core

import java.time.LocalDate

/** Small header decorations, each with its own date window (device-local). Earlier entries win when windows overlap. */
enum class Decor { SANTA_HAT, DIYA, LANTERN, PARTY_HAT, WITCH_HAT;

    val label: String get() = when (this) {
        SANTA_HAT -> "Winter cap"
        DIYA -> "Lamp"
        LANTERN -> "Lantern"
        PARTY_HAT -> "Party cap"
        WITCH_HAT -> "Autumn hat"
    }
}

object SeasonDecor {
    /** The decoration for [date] under [rules] (the built-in ones unless a settings file changed them), or null. */
    fun forDate(date: LocalDate, rules: List<SeasonRule> = SeasonRules.DEFAULT): Decor? = SeasonRules.pick(date, rules)
}
