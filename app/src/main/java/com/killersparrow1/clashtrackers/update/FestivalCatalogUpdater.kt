package com.killersparrow1.clashtrackers.update

import android.content.Context
import com.killersparrow1.clashtrackers.core.festival.FestivalCatalog
import com.killersparrow1.clashtrackers.core.festival.FestivalCatalogParser
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Extra and updated festival wishes from `config/festivals.json` in the project's GitHub repo, so the wording, the
 * dates and the list can change without a new app version. The file is an override: an entry with the same id as a
 * bundled festival replaces it (use `"enabled": false` to switch one off), and new ids are added.
 *
 * Fetched quietly when the app opens (at most about once a day), checked on the phone with the same strict parser as
 * the bundled file, and only then saved. Anything wrong keeps what is saved, or just the bundled festivals.
 * Dev builds read the `dev` branch; release builds read `main`.
 */
object FestivalCatalogUpdater {
    private const val PREFS = "festival_catalog"
    private const val MIN_GAP_MS = 20L * 3_600_000
    private const val MAX_BYTES = 300_000
    private const val MAX_ENTRIES = 80

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    internal fun url(c: Context): String {
        val branch = if (c.packageName.endsWith(".dev")) "dev" else "main"
        return "https://raw.githubusercontent.com/Killersparrow1/clash-Trackers/$branch/config/festivals.json"
    }

    /** The saved override, or null when none is saved or it is no longer valid. */
    fun stored(c: Context): FestivalCatalog? = prefs(c).getString("text", null)?.let { FestivalCatalogParser.parse(it) }

    suspend fun refreshIfDue(c: Context) {
        val now = System.currentTimeMillis()
        if (now - prefs(c).getLong("checked", 0L) in 0 until MIN_GAP_MS) return
        refresh(c)
    }

    /** Fetches now, whatever the schedule says. Returns what happened in one line (also written to the log). */
    suspend fun refresh(c: Context): String {
        prefs(c).edit().putLong("checked", System.currentTimeMillis()).apply()
        val result = try {
            val text = withContext(Dispatchers.IO) { download(url(c)) }
            val cat = FestivalCatalogParser.parse(text)
            when {
                cat == null -> "the file was not usable, kept the earlier wishes"
                cat.festivals.size > MAX_ENTRIES -> "the file has too many entries, kept the earlier wishes"
                text == prefs(c).getString("text", null) -> "no change (${cat.festivals.size} entries)"
                else -> {
                    prefs(c).edit().putString("text", text).apply()
                    // The planner reads the catalogue, so plan again with the new one.
                    runCatching { com.killersparrow1.clashtrackers.notify.festival.FestivalScheduler.reschedule(c) }
                    "updated (${cat.festivals.size} entries)"
                }
            }
        } catch (e: Exception) {
            "check failed: ${e.message ?: e.javaClass.simpleName}"
        }
        val line = "Festival wishes: $result"
        DataUpdater.log(c, line)
        return line
    }

    private fun download(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("User-Agent", "ClashTrackers-festival-wishes")
            if (conn.responseCode != 200) throw IOException("The file answered ${conn.responseCode}")
            if (conn.contentLengthLong > MAX_BYTES) throw IOException("The file is too large")
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.size > MAX_BYTES) throw IOException("The file is too large")
            return bytes.toString(Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }
}
