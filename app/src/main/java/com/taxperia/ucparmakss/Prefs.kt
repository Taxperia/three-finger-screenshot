package com.taxperia.ucparmakss

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo

object Prefs {
    const val KEY_ENABLED = "enabled"
    const val KEY_HOLD_MS = "hold_ms"
    const val KEY_VIBRATE = "vibrate"
    const val KEY_SKIP_GAMES = "skip_games"
    const val KEY_EXCLUDED = "excluded"

    const val HOLD_MIN_MS = 400
    const val HOLD_MAX_MS = 1500
    const val HOLD_DEFAULT_MS = 800

    fun get(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun enabled(c: Context) = get(c).getBoolean(KEY_ENABLED, true)
    fun holdMs(c: Context) = get(c).getInt(KEY_HOLD_MS, HOLD_DEFAULT_MS).coerceIn(HOLD_MIN_MS, HOLD_MAX_MS)
    fun vibrate(c: Context) = get(c).getBoolean(KEY_VIBRATE, true)
    fun skipGames(c: Context) = get(c).getBoolean(KEY_SKIP_GAMES, false)

    fun excluded(c: Context): Set<String> = get(c).getStringSet(KEY_EXCLUDED, emptySet())?.toSet() ?: emptySet()

    fun setExcluded(c: Context, set: Set<String>) {
        get(c).edit().putStringSet(KEY_EXCLUDED, HashSet(set)).apply()
    }

    fun isGame(c: Context, pkg: String): Boolean = try {
        val ai = c.packageManager.getApplicationInfo(pkg, 0)
        @Suppress("DEPRECATION")
        ai.category == ApplicationInfo.CATEGORY_GAME || (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
    } catch (_: Exception) {
        false
    }

    /** Bu uygulama öndeyken hareket yok sayılsın mı? */
    fun isBlockedApp(c: Context, pkg: String): Boolean =
        pkg in excluded(c) || (skipGames(c) && isGame(c, pkg))
}
