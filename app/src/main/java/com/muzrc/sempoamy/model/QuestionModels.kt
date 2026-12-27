package com.muzrc.sempoamy.model

enum class QuestionSource(val key: String) {
    AI_ONLINE("ai_online"),
    AI_CACHE("ai_cache"),
    OFFLINE_LOCAL("offline_local");

    companion object {
        fun fromKey(key: String?): QuestionSource {
            return entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: OFFLINE_LOCAL
        }
    }
}

enum class DifficultyLevel(val level: Int, val maxTarget: Long) {
    LEVEL_1(1, 30L),
    LEVEL_2(2, 99L),
    LEVEL_3(3, 999L);

    companion object {
        fun fromInt(value: Int): DifficultyLevel {
            return entries.firstOrNull { it.level == value } ?: LEVEL_1
        }
    }
}

enum class EngineConnectionState {
    AI_ONLINE,
    CHECKING_ONLINE,
    OFFLINE_AUTO_FALLBACK,
    OFFLINE_NO_KEY,
    OFFLINE_FORCED
}

data class AbacusQuestion(
    val id: String,
    val prompt: String,
    val expression: String,
    val targetNumber: Long,
    val hint: String,
    val level: Int,
    val language: String,
    val source: QuestionSource
)
