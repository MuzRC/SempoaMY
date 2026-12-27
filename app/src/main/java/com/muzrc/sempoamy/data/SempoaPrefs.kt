package com.muzrc.sempoamy.data

import android.content.Context
import android.content.SharedPreferences
import com.muzrc.sempoamy.model.AbacusType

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

    var starsCount: Int
        get() = prefs.getInt(KEY_STARS, 0)
        set(value) = prefs.edit().putInt(KEY_STARS, value.coerceAtLeast(0)).apply()

    var onlinePreferred: Boolean
        get() = prefs.getBoolean(KEY_ONLINE_PREFERRED, true)
        set(value) = prefs.edit().putBoolean(KEY_ONLINE_PREFERRED, value).apply()

    fun addStar(delta: Int = 1): Int {
        val updated = (starsCount + delta).coerceAtLeast(0)
        starsCount = updated
        return updated
    }

    companion object {
        private const val PREF_NAME = "sempoamy_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_ABACUS_TYPE = "abacus_type"
        private const val KEY_ROD_COUNT = "rod_count"
        private const val KEY_HAPTICS = "haptics_enabled"
        private const val KEY_STARS = "stars_count"
        private const val KEY_ONLINE_PREFERRED = "online_preferred"

        const val THEME_DARK = 0
        const val THEME_LIGHT = 1

        const val LANG_BM = "ms"
        const val LANG_EN = "en"

        const val DEFAULT_ROD_COUNT = 5
    }
}
