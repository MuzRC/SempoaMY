package com.muzrc.sempoamy.data

import android.content.Context
import android.content.SharedPreferences
import java.util.Calendar
import java.util.Locale

class DailyStatsManager(context: Context) {

    data class StatsSnapshot(
        val todaySolved: Int,
        val currentStreak: Int,
        val bestStreak: Int
    )

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun recordSolved(): StatsSnapshot {
        val today = todayDateKey()
        val yesterday = yesterdayDateKey()
        val lastDate = prefs.getString(KEY_LAST_DATE, "") ?: ""

        var todaySolved = prefs.getInt(KEY_TODAY_SOLVED, 0)
        var currentStreak = prefs.getInt(KEY_CURRENT_STREAK, 0)
        var bestStreak = prefs.getInt(KEY_BEST_STREAK, 0)

        when (lastDate) {
            today -> {
                todaySolved += 1
                if (currentStreak <= 0) currentStreak = 1
            }
            yesterday -> {
                todaySolved = 1
                currentStreak = (currentStreak + 1).coerceAtLeast(1)
            }
            else -> {
                todaySolved = 1
                currentStreak = 1
            }
        }

        if (currentStreak > bestStreak) {
            bestStreak = currentStreak
        }

        prefs.edit()
            .putString(KEY_LAST_DATE, today)
            .putInt(KEY_TODAY_SOLVED, todaySolved)
            .putInt(KEY_CURRENT_STREAK, currentStreak)
            .putInt(KEY_BEST_STREAK, bestStreak)
            .apply()

        return StatsSnapshot(todaySolved, currentStreak, bestStreak)
    }

    fun getSnapshot(): StatsSnapshot {
        val today = todayDateKey()
        val yesterday = yesterdayDateKey()
        val lastDate = prefs.getString(KEY_LAST_DATE, "") ?: ""

        val savedToday = prefs.getInt(KEY_TODAY_SOLVED, 0)
        val savedStreak = prefs.getInt(KEY_CURRENT_STREAK, 0)
        val bestStreak = prefs.getInt(KEY_BEST_STREAK, 0)

        val todaySolved = if (lastDate == today) savedToday else 0
        val activeStreak = if (lastDate == today || lastDate == yesterday) savedStreak else 0

        return StatsSnapshot(
            todaySolved = todaySolved,
            currentStreak = activeStreak,
            bestStreak = bestStreak
        )
    }

    fun resetAll() {
        prefs.edit().clear().apply()
    }

    private fun todayDateKey(): String {
        val cal = Calendar.getInstance()
        return formatDate(cal)
    }

    private fun yesterdayDateKey(): String {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -1)
        return formatDate(cal)
    }

    private fun formatDate(cal: Calendar): String {
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
    }

    companion object {
        private const val PREF_NAME = "sempoamy_daily_stats"
        private const val KEY_LAST_DATE = "last_solved_date"
        private const val KEY_TODAY_SOLVED = "today_solved"
        private const val KEY_CURRENT_STREAK = "current_streak"
        private const val KEY_BEST_STREAK = "best_streak"
    }
}
