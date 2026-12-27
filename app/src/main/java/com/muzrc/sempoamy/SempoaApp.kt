package com.muzrc.sempoamy

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.muzrc.sempoamy.data.SempoaPrefs

class SempoaApp : Application() {

    override fun onCreate() {
        super.onCreate()
        val prefs = SempoaPrefs(this)
        applySavedTheme(prefs.themeMode)
    }

    companion object {
        fun applySavedTheme(themeMode: Int) {
            val nightMode = if (themeMode == SempoaPrefs.THEME_LIGHT) {
                AppCompatDelegate.MODE_NIGHT_NO
            } else {
                AppCompatDelegate.MODE_NIGHT_YES
            }
            AppCompatDelegate.setDefaultNightMode(nightMode)
        }
    }
}
