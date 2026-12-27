package com.muzrc.sempoamy.engine

import com.muzrc.sempoamy.data.SempoaPrefs
import com.muzrc.sempoamy.model.AbacusQuestion
import com.muzrc.sempoamy.model.AbacusType
import com.muzrc.sempoamy.model.DifficultyLevel
import com.muzrc.sempoamy.model.QuestionSource
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class GeminiQuestionClient {

    enum class ErrorType {
        NONE,
        NO_KEY,
        AUTH_ERROR,
        RATE_LIMIT,
        NETWORK_ERROR,
        PARSE_ERROR
    }

    data class BatchResult(
        val questions: List<AbacusQuestion>,
        val errorType: ErrorType = ErrorType.NONE,
        val errorMessage: String = ""
    ) {
        val isSuccess: Boolean get() = errorType == ErrorType.NONE && questions.isNotEmpty()
    }

    data class KeyTestResult(
        val isSuccess: Boolean,
        val errorType: ErrorType,
        val detail: String
    )

    fun fetchQuestionBatch(
        apiKey: String,
        level: DifficultyLevel,
        abacusType: AbacusType,
        language: String,
        rodCount: Int,
        batchSize: Int = DEFAULT_BATCH_SIZE
    ): BatchResult {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return BatchResult(emptyList(), ErrorType.NO_KEY, "API key is empty")
        }

        val isEn = language == SempoaPrefs.LANG_EN
        val maxRodVal = if (rodCount >= 5) 9999L else 999L
        val maxTarget = level.maxTarget.coerceAtMost(maxRodVal)

        val promptText = buildGenerationPrompt(
            level = level,
            abacusType = abacusType,
            isEn = isEn,
            maxTarget = maxTarget,
            batchSize = batchSize
        )

        val response = executeGenerateContent(
            apiKey = trimmedKey,
            promptText = promptText,
            temperature = 0.7,
            expectJson = true
        )

        if (response.errorType != ErrorType.NONE) {
            return BatchResult(emptyList(), response.errorType, response.errorDetail)
        }

        val parsed = parseQuestionsJson(
            rawText = response.text,
            level = level,
            abacusType = abacusType,
            language = language,
            maxTarget = maxTarget
        )

        return if (parsed.isNotEmpty()) {
            BatchResult(parsed, ErrorType.NONE)
        } else {
            BatchResult(emptyList(), ErrorType.PARSE_ERROR, "No valid questions parsed")
        }
    }

    fun testConnection(apiKey: String): KeyTestResult {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return KeyTestResult(false, ErrorType.NO_KEY, "API key empty")
        }
        val response = executeGenerateContent(
            apiKey = trimmedKey,
            promptText = "Reply with JSON {\"ok\":true}",
            temperature = 0.0,
            expectJson = true,
            connectTimeoutMs = 5000,
            readTimeoutMs = 8000
        )
        return if (response.errorType == ErrorType.NONE && response.text.isNotBlank()) {
            KeyTestResult(true, ErrorType.NONE, "OK")
        } else {
            KeyTestResult(false, response.errorType, response.errorDetail)
        }
    }

    private data class RawApiResponse(
        val text: String,
        val errorType: ErrorType,
        val errorDetail: String = ""
    )

    private fun executeGenerateContent(
        apiKey: String,
        promptText: String,
        temperature: Double,
        expectJson: Boolean,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS
    ): RawApiResponse {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(ENDPOINT_URL)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("x-goog-api-key", apiKey)
            }

            val partObj = JSONObject().put("text", promptText)
            val contentObj = JSONObject().put("parts", JSONArray().put(partObj))
            val genConfig = JSONObject().put("temperature", temperature)
            if (expectJson) {
                genConfig.put("responseMimeType", "application/json")
            }

            val payload = JSONObject()
                .put("contents", JSONArray().put(contentObj))
                .put("generationConfig", genConfig)

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }

            if (code !in 200..299) {
                val errType = when (code) {
                    400, 401, 403 -> ErrorType.AUTH_ERROR
                    429 -> ErrorType.RATE_LIMIT
                    else -> ErrorType.NETWORK_ERROR
                }
                return RawApiResponse("", errType, "HTTP $code")
            }

            val root = JSONObject(body)
            val candidates = root.optJSONArray("candidates")
            val firstCandidate = candidates?.optJSONObject(0)
            val content = firstCandidate?.optJSONObject("content")
            val parts = content?.optJSONArray("parts")
            val text = parts?.optJSONObject(0)?.optString("text", "")?.trim().orEmpty()

            if (text.isEmpty()) {
                RawApiResponse("", ErrorType.PARSE_ERROR, "Empty response text")
            } else {
                RawApiResponse(text, ErrorType.NONE)
            }
        } catch (e: Exception) {
            RawApiResponse("", ErrorType.NETWORK_ERROR, e.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }

    private fun buildGenerationPrompt(
        level: DifficultyLevel,
        abacusType: AbacusType,
        isEn: Boolean,
        maxTarget: Long,
        batchSize: Int
    ): String {
        val langName = if (isEn) {
            "simple friendly English for 8-10 year old children"
        } else {
            "Bahasa Melayu Malaysia yang ringkas dan mesra kanak-kanak berumur 8-10 tahun"
        }

        val abacusName = if (abacusType == AbacusType.SUANPAN) {
            "Suanpan (2 top beads worth 5 each, 5 bottom beads worth 1 each)"
        } else {
            "Soroban (1 top bead worth 5, 4 bottom beads worth 1 each)"
        }

        val levelRule = when (level) {
            DifficultyLevel.LEVEL_1 ->
                "Level 1 (Beginner): mix of direct number building and simple addition/subtraction with final answer between 1 and $maxTarget."
            DifficultyLevel.LEVEL_2 ->
                "Level 2 (Intermediate): fun short everyday story problems with 2-digit addition or subtraction, final answer between 10 and $maxTarget."
            DifficultyLevel.LEVEL_3 ->
                "Level 3 (Challenge): fun story problems with 2-3 digit addition, subtraction, or 3-number mixed operations (A + B - C), final answer between 25 and $maxTarget."
        }

        return buildString {
            appendLine("Generate exactly $batchSize unique math questions for kids learning the $abacusName abacus.")
            appendLine("Language: $langName.")
            appendLine("Difficulty: $levelRule")
            appendLine("Strict rules:")
            appendLine("- Every targetNumber MUST be an exact positive integer from 1 to $maxTarget matching the math in prompt and expression.")
            appendLine("- Double-check all arithmetic so targetNumber is 100% mathematically accurate.")
            appendLine("- Keep prompt short (max 18 words) and fun for children.")
            appendLine("- Provide a short step-by-step abacus bead hint in the same language.")
            appendLine("- Return ONLY a valid JSON array of objects with exact keys: prompt (string), expression (string), targetNumber (integer), hint (string).")
        }
    }

    private fun parseQuestionsJson(
        rawText: String,
        level: DifficultyLevel,
        abacusType: AbacusType,
        language: String,
        maxTarget: Long
    ): List<AbacusQuestion> {
        val cleaned = rawText
            .replace(Regex("^```[a-zA-Z]*\\s*"), "")
            .replace(Regex("\\s*```$"), "")
            .trim()

        val isEn = language == SempoaPrefs.LANG_EN
        val array: JSONArray = try {
            if (cleaned.startsWith("[")) {
                JSONArray(cleaned)
            } else {
                val obj = JSONObject(cleaned)
                obj.optJSONArray("questions") ?: JSONArray()
            }
        } catch (_: Exception) {
            return emptyList()
        }

        val list = mutableListOf<AbacusQuestion>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val prompt = item.optString("prompt", "").trim()
            val expression = item.optString("expression", "").trim()
            val target = item.optLong("targetNumber", -1L)
            val rawHint = item.optString("hint", "").trim()

            if (prompt.isEmpty() || target !in 1L..maxTarget) continue

            val finalHint = if (rawHint.isNotEmpty()) {
                rawHint
            } else {
                AbacusHintBuilder.buildHint(target, abacusType, isEn)
            }

            list.add(
                AbacusQuestion(
                    id = "ai_${UUID.randomUUID().toString().take(8)}",
                    prompt = prompt,
                    expression = expression,
                    targetNumber = target,
                    hint = finalHint,
                    level = level.level,
                    language = language,
                    source = QuestionSource.AI_ONLINE
                )
            )
        }
        return list
    }

    companion object {
        private const val ENDPOINT_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent"
        private const val DEFAULT_BATCH_SIZE = 10
        private const val CONNECT_TIMEOUT_MS = 6000
        private const val READ_TIMEOUT_MS = 12000
    }
}
