package com.killersparrow1.clashtrackers.update

import android.content.Context
import com.killersparrow1.clashtrackers.core.SeasonRule
import com.killersparrow1.clashtrackers.core.SeasonRules
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Header decoration dates from `config/seasons.json` in the project's GitHub repo, so a date or an on/off can change
 * without a new app version. Fetched quietly when the app opens (at most about once a day), checked on the phone
 * ([SeasonRules.parse]) and only then saved. Anything wrong leaves what is saved, or the built-in dates, in use.
 * Dev builds read the `dev` branch; release builds read `main`.
 */
object SeasonConfigUpdater {
    private const val PREFS = "season_config"
    private const val MIN_GAP_MS = 20L * 3_600_000
    private const val MAX_BYTES = 20_000

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    internal fun url(c: Context): String {
        val branch = if (c.packageName.endsWith(".dev")) "dev" else "main"
        return "https://raw.githubusercontent.com/Killersparrow1/clash-Trackers/$branch/config/seasons.json"
    }

    /** The saved rules, or null when nothing usable has been saved. */
    fun stored(c: Context): List<SeasonRule>? = prefs(c).getString("text", null)?.let { SeasonRules.parse(it) }

    suspend fun refreshIfDue(c: Context) {
        val now = System.currentTimeMillis()
        if (now - prefs(c).getLong("checked", 0L) in 0 until MIN_GAP_MS) return
        prefs(c).edit().putLong("checked", now).apply()
        try {
            val text = withContext(Dispatchers.IO) { download(url(c)) }
            val rules = SeasonRules.parse(text)
            if (rules == null) {
                DataUpdater.log(c, "Season dates: the file was not usable, kept the earlier dates")
                return
            }
            if (text == prefs(c).getString("text", null)) {
                DataUpdater.log(c, "Season dates: no change (${rules.size} entries)")
            } else {
                prefs(c).edit().putString("text", text).apply()
                DataUpdater.log(c, "Season dates: updated (${rules.size} entries)")
            }
        } catch (e: Exception) {
            DataUpdater.log(c, "Season dates check failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun download(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("User-Agent", "ClashTrackers-season-dates")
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
