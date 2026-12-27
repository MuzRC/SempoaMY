package com.muzrc.sempoamy.data

import android.content.Context
import android.content.SharedPreferences
import com.muzrc.sempoamy.model.AbacusType
import com.muzrc.sempoamy.model.DifficultyLevel

class SempoaPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    var themeMode: Int
        get() = prefs.getInt(KEY_THEME_MODE, THEME_DARK)
        set(value) = prefs.edit().putInt(KEY_THEME_MODE, value).apply()

    var language: String
        get() = prefs.getString(KEY_LANGUAGE, LANG_BM) ?: LANG_BM
        set(value) = prefs.edit().putString(KEY_LANGUAGE, value).apply()

    var abacusType: AbacusType
        get() = AbacusType.fromKey(prefs.getString(KEY_ABACUS_TYPE, AbacusType.SOROBAN.key))
        set(value) = prefs.edit().putString(KEY_ABACUS_TYPE, value.key).apply()

    var rodCount: Int
        get() = prefs.getInt(KEY_ROD_COUNT, DEFAULT_ROD_COUNT).coerceIn(4, 5)
        set(value) = prefs.edit().putInt(KEY_ROD_COUNT, value.coerceIn(4, 5)).apply()

    var hapticsEnabled: Boolean
        get() = prefs.getBoolean(KEY_HAPTICS, true)
        set(value) = prefs.edit().putBoolean(KEY_HAPTICS, value).apply()

    var soundEnabled: Boolean
        get() = prefs.getBoolean(KEY_SOUND, true)
        set(value) = prefs.edit().putBoolean(KEY_SOUND, value).apply()

    var starsCount: Int
        get() = prefs.getInt(KEY_STARS, 0)
        set(value) = prefs.edit().putInt(KEY_STARS, value.coerceAtLeast(0)).apply()

    var onlinePreferred: Boolean
        get() = prefs.getBoolean(KEY_ONLINE_PREFERRED, true)
        set(value) = prefs.edit().putBoolean(KEY_ONLINE_PREFERRED, value).apply()

    var geminiApiKey: String
        get() = prefs.getString(KEY_GEMINI_API_KEY, "")?.trim() ?: ""
        set(value) = prefs.edit().putString(KEY_GEMINI_API_KEY, value.trim()).apply()

    var difficultyLevel: DifficultyLevel
        get() = DifficultyLevel.fromInt(prefs.getInt(KEY_DIFFICULTY_LEVEL, DifficultyLevel.LEVEL_1.level))
        set(value) = prefs.edit().putInt(KEY_DIFFICULTY_LEVEL, value.level).apply()

    var totalSolvedCount: Int
        get() = prefs.getInt(KEY_TOTAL_SOLVED, 0)
        set(value) = prefs.edit().putInt(KEY_TOTAL_SOLVED, value.coerceAtLeast(0)).apply()

    fun addStar(delta: Int = 1): Int {
        val updated = (starsCount + delta).coerceAtLeast(0)
        starsCount = updated
        return updated
    }

    fun incrementSolved(): Int {
        val updated = totalSolvedCount + 1
        totalSolvedCount = updated
        return updated
    }

    companion object {
        private const val PREF_NAME = "sempoamy_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_ABACUS_TYPE = "abacus_type"
        private const val KEY_ROD_COUNT = "rod_count"
        private const val KEY_HAPTICS = "haptics_enabled"
        private const val KEY_SOUND = "sound_enabled"
        private const val KEY_STARS = "stars_count"
        private const val KEY_ONLINE_PREFERRED = "online_preferred"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key_byok"
        private const val KEY_DIFFICULTY_LEVEL = "difficulty_level"
        private const val KEY_TOTAL_SOLVED = "total_solved_count"

        const val THEME_DARK = 0
        const val THEME_LIGHT = 1

        const val LANG_BM = "ms"
        const val LANG_EN = "en"

        const val DEFAULT_ROD_COUNT = 5
    }
}
