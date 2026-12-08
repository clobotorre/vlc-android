package org.videolan.vlc.media.queue

import android.content.Context
import android.content.SharedPreferences
import org.videolan.resources.AppContextProvider
import org.videolan.tools.Settings
import java.util.Random

/**
 * Persistent "last played" timestamps. Used by the shuffle to avoid
 * repeating tracks played in the last [WINDOW_DAYS] days, even across restarts.
 */
object ShuffleHistory {
    private const val PREFS_NAME = "shuffle_history"
    const val KEY_WINDOW_DAYS = "shuffle_avoid_days"
    private const val DEFAULT_WINDOW_DAYS = 7
    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val MAX_AGE_DAYS = 90

    private val prefs: SharedPreferences by lazy {
        AppContextProvider.appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val timestamps: HashMap<String, Long> by lazy {
        val map = HashMap<String, Long>()
        val cutoff = System.currentTimeMillis() - MAX_AGE_DAYS * DAY_MS
        val editor = prefs.edit()
        for ((key, value) in prefs.all) {
            if (value !is Long) continue
            if (value < cutoff) editor.remove(key) else map[key] = value
        }
        editor.apply()
        map
    }

    @Synchronized
    fun markPlayed(key: String, now: Long = System.currentTimeMillis()) {
        timestamps[key] = now
        prefs.edit().putLong(key, now).apply()
    }

    @Synchronized
    fun lastPlayedAt(key: String): Long = timestamps[key] ?: 0L

    fun playedRecently(key: String, now: Long = System.currentTimeMillis()): Boolean {
        val t = lastPlayedAt(key)
        val days = Settings.getInstance(AppContextProvider.appContext).getInt(KEY_WINDOW_DAYS, DEFAULT_WINDOW_DAYS)
        return days > 0 && t != 0L && now - t < days * DAY_MS
    }

    /**
     * Random index among those not played in the last [WINDOW_DAYS] days.
     * If all were played recently, random among the least recently played.
     */
    fun pick(indices: List<Int>, keyOf: (Int) -> String?, random: Random): Int {
        val now = System.currentTimeMillis()
        val fresh = indices.filter { i -> keyOf(i)?.let { !playedRecently(it, now) } ?: true }
        if (fresh.isNotEmpty()) return fresh[random.nextInt(fresh.size)]
        val oldest = indices.minOf { i -> keyOf(i)?.let { lastPlayedAt(it) } ?: 0L }
        val oldestIdx = indices.filter { i -> (keyOf(i)?.let { lastPlayedAt(it) } ?: 0L) == oldest }
        return oldestIdx[random.nextInt(oldestIdx.size)]
    }

    /** Random start index for "play shuffled" entry points, avoiding recently played tracks. */
    fun randomStart(size: Int, keyOf: (Int) -> String?): Int =
        pick((0 until size).toList(), keyOf, java.security.SecureRandom())
}
