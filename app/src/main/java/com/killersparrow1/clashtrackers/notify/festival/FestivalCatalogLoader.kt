package com.killersparrow1.clashtrackers.notify.festival

import android.content.Context
import com.killersparrow1.clashtrackers.core.festival.FestivalCatalog
import com.killersparrow1.clashtrackers.core.festival.FestivalCatalogParser

/** The bundled assets/festivals.json, with the downloaded override (config/festivals.json in the repo) laid over it. */
object FestivalCatalogLoader {
    fun asset(c: Context): FestivalCatalog =
        runCatching { c.assets.open("festivals.json").bufferedReader().use { it.readText() } }.getOrNull()
            ?.let { FestivalCatalogParser.parse(it) } ?: FestivalCatalog(0, emptyList())

    fun load(c: Context): FestivalCatalog =
        FestivalCatalogParser.merge(asset(c), runCatching { com.killersparrow1.clashtrackers.update.FestivalCatalogUpdater.stored(c) }.getOrNull())
}
