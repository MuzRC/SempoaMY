package com.muzrc.sempoamy.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import com.muzrc.sempoamy.data.SempoaPrefs
import com.muzrc.sempoamy.model.AbacusQuestion
import com.muzrc.sempoamy.model.AbacusType
import com.muzrc.sempoamy.model.DifficultyLevel
import com.muzrc.sempoamy.model.EngineConnectionState
import com.muzrc.sempoamy.model.QuestionSource
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class HybridQuestionEngine(
    context: Context,
    private val prefs: SempoaPrefs
) {
    interface Listener {
        fun onQuestionReady(question: AbacusQuestion)
        fun onConnectionStateChanged(state: EngineConnectionState)
    }

    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val offlineGenerator = OfflineQuestionGenerator()
    private val geminiClient = GeminiQuestionClient()
    private val cacheStore = QuestionCacheStore(appContext)

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val isFetching = AtomicBoolean(false)
    private var networkCallbackRegistered = false

    @Volatile
    var currentState: EngineConnectionState = EngineConnectionState.OFFLINE_NO_KEY
        private set

    private var listener: Listener? = null

    // Auto-recovery tracking while in automatic offline fallback
    @Volatile
    private var retryAfterTimestampMs: Long = 0L

    @Volatile
    private var offlineQuestionsSinceLastRetry: Int = 0

    @Volatile
    private var activeLevel: DifficultyLevel = DifficultyLevel.LEVEL_1

    @Volatile
    private var activeAbacusType: AbacusType = AbacusType.SOROBAN

    @Volatile
    private var activeLanguage: String = SempoaPrefs.LANG_BM

    @Volatile
    private var activeRodCount: Int = SempoaPrefs.DEFAULT_ROD_COUNT

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            // Device regained network while in automatic offline fallback -> silently test online!
            if (prefs.onlinePreferred && prefs.geminiApiKey.isNotBlank()) {
                retryAfterTimestampMs = 0L
                triggerSilentOnlineRecovery()
            }
        }

        override fun onLost(network: Network) {
            if (!isNetworkAvailable() && prefs.onlinePreferred && prefs.geminiApiKey.isNotBlank()) {
                val cachedCount = cacheStore.count(activeLanguage, activeLevel.level)
                if (cachedCount == 0) {
                    updateState(EngineConnectionState.OFFLINE_AUTO_FALLBACK)
                }
            }
        }
    }

    fun setListener(l: Listener?) {
        listener = l
        refreshStaticState()
    }

    fun startMonitoring() {
        if (networkCallbackRegistered) return
        val cm = connectivityManager ?: return
        try {
            cm.registerDefaultNetworkCallback(networkCallback)
            networkCallbackRegistered = true
        } catch (_: Exception) {
            networkCallbackRegistered = false
        }
        refreshStaticState()
    }

    fun stopMonitoring() {
        if (!networkCallbackRegistered) return
        val cm = connectivityManager ?: return
        try {
            cm.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {
            // Ignore unregister errors on OEM devices
        }
        networkCallbackRegistered = false
    }

    fun shutdown() {
        stopMonitoring()
        listener = null
        executor.shutdownNow()
    }

    fun refreshStaticState() {
        val state = when {
            !prefs.onlinePreferred -> EngineConnectionState.OFFLINE_FORCED
            prefs.geminiApiKey.isBlank() -> EngineConnectionState.OFFLINE_NO_KEY
            isNetworkAvailable() && System.currentTimeMillis() >= retryAfterTimestampMs ->
                EngineConnectionState.AI_ONLINE
            cacheStore.count(activeLanguage, activeLevel.level) > 0 ->
                EngineConnectionState.AI_ONLINE
            else -> EngineConnectionState.OFFLINE_AUTO_FALLBACK
        }
        updateState(state)
    }

    fun forceRetryOnlineNow() {
        if (!prefs.onlinePreferred) {
            updateState(EngineConnectionState.OFFLINE_FORCED)
            return
        }
        if (prefs.geminiApiKey.isBlank()) {
            updateState(EngineConnectionState.OFFLINE_NO_KEY)
            return
        }
        retryAfterTimestampMs = 0L
        offlineQuestionsSinceLastRetry = 0
        triggerSilentOnlineRecovery()
    }

    fun requestNextQuestion(
        level: DifficultyLevel,
        abacusType: AbacusType,
        language: String,
        rodCount: Int
    ) {
        activeLevel = level
        activeAbacusType = abacusType
        activeLanguage = language
        activeRodCount = rodCount

        // 1. User manually forced Offline mode -> never call network
        if (!prefs.onlinePreferred) {
            updateState(EngineConnectionState.OFFLINE_FORCED)
            deliverQuestion(offlineGenerator.generate(level, abacusType, language, rodCount))
            return
        }

        // 2. BYOK key not configured yet -> seamless offline
        val apiKey = prefs.geminiApiKey.trim()
        if (apiKey.isEmpty()) {
            updateState(EngineConnectionState.OFFLINE_NO_KEY)
            deliverQuestion(offlineGenerator.generate(level, abacusType, language, rodCount))
            return
        }

        // 3. Check cached AI question batch first for instant 0ms response
        val cached = cacheStore.popNext(language, level.level)
        if (cached != null) {
            val remaining = cacheStore.count(language, level.level)
            val taggedQuestion = cached.copy(
                source = if (isNetworkAvailable()) QuestionSource.AI_ONLINE else QuestionSource.AI_CACHE
            )
            updateState(
                if (isNetworkAvailable() || remaining > 0) {
                    EngineConnectionState.AI_ONLINE
                } else {
                    EngineConnectionState.OFFLINE_AUTO_FALLBACK
                }
            )
            deliverQuestion(taggedQuestion)

            // Prefetch next batch silently when cache runs low
            if (remaining <= PREFETCH_THRESHOLD && isNetworkAvailable() && canRetryOnlineNow()) {
                triggerSilentOnlineRecovery()
            }
            return
        }

        // 4. Cache empty: if offline or in cooldown, serve offline immediately & schedule periodic online test
        val now = System.currentTimeMillis()
        if (!isNetworkAvailable() || now < retryAfterTimestampMs) {
            updateState(EngineConnectionState.OFFLINE_AUTO_FALLBACK)
            offlineQuestionsSinceLastRetry++
            deliverQuestion(offlineGenerator.generate(level, abacusType, language, rodCount))

            // Even while in Offline fallback, test online periodically when network exists
            if (isNetworkAvailable() && offlineQuestionsSinceLastRetry >= RETRY_EVERY_N_OFFLINE) {
                retryAfterTimestampMs = 0L
                offlineQuestionsSinceLastRetry = 0
                triggerSilentOnlineRecovery()
            }
            return
        }

        // 5. Online Default fetch for fresh batch of 10 AI questions
        if (!isFetching.compareAndSet(false, true)) {
            deliverQuestion(offlineGenerator.generate(level, abacusType, language, rodCount))
            return
        }

        updateState(EngineConnectionState.CHECKING_ONLINE)
        executor.execute {
            try {
                val result = geminiClient.fetchQuestionBatch(
                    apiKey = apiKey,
                    level = level,
                    abacusType = abacusType,
                    language = language,
                    rodCount = rodCount
                )

                if (result.isSuccess) {
                    val list = result.questions
                    val first = list.first()
                    if (list.size > 1) {
                        cacheStore.enqueueBatch(language, level.level, list.drop(1))
                    }
                    retryAfterTimestampMs = 0L
                    offlineQuestionsSinceLastRetry = 0
                    updateState(EngineConnectionState.AI_ONLINE)
                    deliverQuestion(first)
                } else {
                    applyFailureCooldown(result.errorType)
                    updateState(EngineConnectionState.OFFLINE_AUTO_FALLBACK)
                    deliverQuestion(offlineGenerator.generate(level, abacusType, language, rodCount))
                }
            } finally {
                isFetching.set(false)
            }
        }
    }

    private fun triggerSilentOnlineRecovery() {
        if (!prefs.onlinePreferred) return
        val apiKey = prefs.geminiApiKey.trim()
        if (apiKey.isEmpty() || !isNetworkAvailable()) return
        if (!isFetching.compareAndSet(false, true)) return

        val level = activeLevel
        val abacusType = activeAbacusType
        val language = activeLanguage
        val rodCount = activeRodCount

        executor.execute {
            try {
                val result = geminiClient.fetchQuestionBatch(
                    apiKey = apiKey,
                    level = level,
                    abacusType = abacusType,
                    language = language,
                    rodCount = rodCount
                )
                if (result.isSuccess) {
                    cacheStore.enqueueBatch(language, level.level, result.questions)
                    retryAfterTimestampMs = 0L
                    offlineQuestionsSinceLastRetry = 0
                    updateState(EngineConnectionState.AI_ONLINE)
                } else {
                    applyFailureCooldown(result.errorType)
                    if (cacheStore.count(language, level.level) == 0) {
                        updateState(EngineConnectionState.OFFLINE_AUTO_FALLBACK)
                    }
                }
            } finally {
                isFetching.set(false)
            }
        }
    }

    private fun applyFailureCooldown(errorType: GeminiQuestionClient.ErrorType) {
        val delayMs = when (errorType) {
            GeminiQuestionClient.ErrorType.AUTH_ERROR -> COOLDOWN_AUTH_MS
            GeminiQuestionClient.ErrorType.RATE_LIMIT -> COOLDOWN_RATE_LIMIT_MS
            else -> COOLDOWN_NETWORK_MS
        }
        retryAfterTimestampMs = System.currentTimeMillis() + delayMs
    }

    private fun canRetryOnlineNow(): Boolean = System.currentTimeMillis() >= retryAfterTimestampMs

    private fun isNetworkAvailable(): Boolean {
        val cm = connectivityManager ?: return false
        return try {
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            false
        }
    }

    private fun updateState(newState: EngineConnectionState) {
        currentState = newState
        mainHandler.post {
            listener?.onConnectionStateChanged(newState)
        }
    }

    private fun deliverQuestion(question: AbacusQuestion) {
        mainHandler.post {
            listener?.onQuestionReady(question)
        }
    }

    companion object {
        private const val PREFETCH_THRESHOLD = 3
        private const val RETRY_EVERY_N_OFFLINE = 5
        private const val COOLDOWN_NETWORK_MS = 90_000L
        private const val COOLDOWN_RATE_LIMIT_MS = 180_000L
        private const val COOLDOWN_AUTH_MS = 300_000L
    }
}
