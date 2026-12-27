package com.muzrc.sempoamy.engine

import android.content.Context
import android.content.SharedPreferences
import com.muzrc.sempoamy.model.AbacusQuestion
import com.muzrc.sempoamy.model.QuestionSource
import org.json.JSONArray
import org.json.JSONObject

class QuestionCacheStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun enqueueBatch(language: String, level: Int, items: List<AbacusQuestion>) {
        if (items.isEmpty()) return
        val key = bucketKey(language, level)
        val existing = readBucket(key)
        val combined = (existing + items).takeLast(MAX_PER_BUCKET)
        writeBucket(key, combined)
    }

    @Synchronized
    fun popNext(language: String, level: Int): AbacusQuestion? {
        val key = bucketKey(language, level)
        val list = readBucket(key).toMutableList()
        if (list.isEmpty()) return null
        val first = list.removeAt(0)
        writeBucket(key, list)
        return first
    }

    @Synchronized
    fun count(language: String, level: Int): Int {
        return readBucket(bucketKey(language, level)).size
    }

    @Synchronized
    fun totalCount(): Int {
        var total = 0
        for (key in prefs.all.keys) {
            if (key.startsWith("q_")) {
                total += readBucket(key).size
            }
        }
        return total
    }

    @Synchronized
    fun clearAll() {
        prefs.edit().clear().apply()
    }

    private fun bucketKey(language: String, level: Int): String = "q_${language}_l${level}"

    private fun readBucket(key: String): List<AbacusQuestion> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        val result = mutableListOf<AbacusQuestion>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val prompt = obj.optString("prompt", "").trim()
                val target = obj.optLong("targetNumber", -1L)
                if (prompt.isEmpty() || target <= 0L) continue
                result.add(
                    AbacusQuestion(
                        id = obj.optString("id", "cache_$i"),
                        prompt = prompt,
                        expression = obj.optString("expression", ""),
                        targetNumber = target,
                        hint = obj.optString("hint", ""),
                        level = obj.optInt("level", 1),
                        language = obj.optString("language", "ms"),
                        source = QuestionSource.fromKey(obj.optString("source", QuestionSource.AI_CACHE.key))
                    )
                )
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return result
    }

    private fun writeBucket(key: String, items: List<AbacusQuestion>) {
        val arr = JSONArray()
        for (item in items) {
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("prompt", item.prompt)
            obj.put("expression", item.expression)
            obj.put("targetNumber", item.targetNumber)
            obj.put("hint", item.hint)
            obj.put("level", item.level)
            obj.put("language", item.language)
            obj.put("source", item.source.key)
            arr.put(obj)
        }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    companion object {
        private const val PREF_NAME = "sempoamy_question_cache"
        private const val MAX_PER_BUCKET = 25
    }
}
