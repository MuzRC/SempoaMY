package com.muzrc.sempoamy

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import com.muzrc.sempoamy.audio.BeadSoundEngine
import com.muzrc.sempoamy.data.DailyStatsManager
import com.muzrc.sempoamy.data.SempoaPrefs
import com.muzrc.sempoamy.engine.AbacusHintBuilder
import com.muzrc.sempoamy.engine.HybridQuestionEngine
import com.muzrc.sempoamy.model.AbacusQuestion
import com.muzrc.sempoamy.model.AbacusType
import com.muzrc.sempoamy.model.DifficultyLevel
import com.muzrc.sempoamy.model.EngineConnectionState
import com.muzrc.sempoamy.security.ParentPinSecurity
import com.muzrc.sempoamy.ui.AbacusView
import com.muzrc.sempoamy.ui.ParentAiSettingsDialog
import com.muzrc.sempoamy.ui.ParentPinDialog
import com.muzrc.sempoamy.util.LocaleHelper

class MainActivity : AppCompatActivity(),
    AbacusView.OnValueChangeListener,
    HybridQuestionEngine.Listener {

    private lateinit var prefs: SempoaPrefs
    private lateinit var dailyStats: DailyStatsManager
    private lateinit var pinSecurity: ParentPinSecurity
    private lateinit var soundEngine: BeadSoundEngine
    private lateinit var questionEngine: HybridQuestionEngine
    private lateinit var abacusView: AbacusView

    private lateinit var btnSelectSoroban: TextView
    private lateinit var btnSelectSuanpan: TextView
    private lateinit var btnModeQuiz: TextView
    private lateinit var btnModeFree: TextView
    private lateinit var tvConnectionStatus: TextView
    private lateinit var tvStreakCount: TextView
    private lateinit var tvStarsCount: TextView
    private lateinit var btnToggleLanguage: TextView
    private lateinit var btnToggleTheme: ImageButton
    private lateinit var btnSettings: ImageButton

    private lateinit var layoutLevelSelector: LinearLayout
    private lateinit var btnLevel1: TextView
    private lateinit var btnLevel2: TextView
    private lateinit var btnLevel3: TextView
    private lateinit var tvBannerPrompt: TextView
    private lateinit var tvQuestionExpr: TextView
    private lateinit var tvAbacusTypeInfo: TextView
    private lateinit var tvHintBanner: TextView

    private lateinit var tvCurrentValue: TextView
    private lateinit var tvPlaceBreakdown: TextView
    private lateinit var btnResetBeads: LinearLayout
    private lateinit var btnHint: LinearLayout
    private lateinit var btnCheckAnswer: LinearLayout
    private lateinit var ivCheckButtonIcon: ImageView
    private lateinit var tvCheckButtonLabel: TextView

    private var isQuizMode: Boolean = true
    private var currentQuestion: AbacusQuestion? = null
    private var currentSolved: Boolean = false
    private var hintUsedOnCurrent: Boolean = false

    override fun attachBaseContext(newBase: Context) {
        val savedLang = SempoaPrefs(newBase).language
        super.attachBaseContext(LocaleHelper.wrapContext(newBase, savedLang))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = SempoaPrefs(this)
        SempoaApp.applySavedTheme(prefs.themeMode)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        dailyStats = DailyStatsManager(this)
        pinSecurity = ParentPinSecurity(this)
        soundEngine = BeadSoundEngine(this)
        questionEngine = HybridQuestionEngine(this, prefs)

        bindViews()
        setupInitialState()
        setupListeners()
    }

    override fun onStart() {
        super.onStart()
        questionEngine.setListener(this)
        questionEngine.startMonitoring()
        refreshCountersUi()
    }

    override fun onStop() {
        super.onStop()
        questionEngine.stopMonitoring()
    }

    override fun onDestroy() {
        super.onDestroy()
        questionEngine.shutdown()
        soundEngine.release()
    }

    private fun bindViews() {
        abacusView = findViewById(R.id.abacusView)
        btnSelectSoroban = findViewById(R.id.btnSelectSoroban)
        btnSelectSuanpan = findViewById(R.id.btnSelectSuanpan)
        btnModeQuiz = findViewById(R.id.btnModeQuiz)
        btnModeFree = findViewById(R.id.btnModeFree)
        tvConnectionStatus = findViewById(R.id.tvConnectionStatus)
        tvStreakCount = findViewById(R.id.tvStreakCount)
        tvStarsCount = findViewById(R.id.tvStarsCount)
        btnToggleLanguage = findViewById(R.id.btnToggleLanguage)
        btnToggleTheme = findViewById(R.id.btnToggleTheme)
        btnSettings = findViewById(R.id.btnSettings)

        layoutLevelSelector = findViewById(R.id.layoutLevelSelector)
        btnLevel1 = findViewById(R.id.btnLevel1)
        btnLevel2 = findViewById(R.id.btnLevel2)
        btnLevel3 = findViewById(R.id.btnLevel3)
        tvBannerPrompt = findViewById(R.id.tvBannerPrompt)
        tvQuestionExpr = findViewById(R.id.tvQuestionExpr)
        tvAbacusTypeInfo = findViewById(R.id.tvAbacusTypeInfo)
        tvHintBanner = findViewById(R.id.tvHintBanner)

        tvCurrentValue = findViewById(R.id.tvCurrentValue)
        tvPlaceBreakdown = findViewById(R.id.tvPlaceBreakdown)
        btnResetBeads = findViewById(R.id.btnResetBeads)
        btnHint = findViewById(R.id.btnHint)
        btnCheckAnswer = findViewById(R.id.btnCheckAnswer)
        ivCheckButtonIcon = findViewById(R.id.ivCheckButtonIcon)
        tvCheckButtonLabel = findViewById(R.id.tvCheckButtonLabel)
    }

    private fun setupInitialState() {
        soundEngine.isEnabled = prefs.soundEnabled
        abacusView.hapticsEnabled = prefs.hapticsEnabled
        abacusView.onBeadMovedSound = { soundEngine.playBeadClick() }
        abacusView.setRodCount(prefs.rodCount)
        abacusView.setAbacusType(prefs.abacusType)
        abacusView.onValueChangeListener = this

        updateAbacusTypeUi(prefs.abacusType)
        updateLevelUi(prefs.difficultyLevel)
        updateThemeButtonIcon()
        updateLanguageButtonLabel()
        refreshCountersUi()

        onConnectionStateChanged(questionEngine.currentState)
        enterQuizMode(loadFreshQuestion = true)
        onValueChanged(abacusView.model.getTotalValue())
    }

    private fun refreshCountersUi() {
        tvStarsCount.text = prefs.starsCount.toString()
        tvStreakCount.text = dailyStats.getSnapshot().currentStreak.toString()
    }

    private fun setupListeners() {
        btnSelectSoroban.setOnClickListener {
            if (prefs.abacusType != AbacusType.SOROBAN) {
                prefs.abacusType = AbacusType.SOROBAN
                abacusView.setAbacusType(AbacusType.SOROBAN)
                updateAbacusTypeUi(AbacusType.SOROBAN)
                refreshVisibleHintForAbacusType()
                soundEngine.playBeadClick()
            }
        }

        btnSelectSuanpan.setOnClickListener {
            if (prefs.abacusType != AbacusType.SUANPAN) {
                prefs.abacusType = AbacusType.SUANPAN
                abacusView.setAbacusType(AbacusType.SUANPAN)
                updateAbacusTypeUi(AbacusType.SUANPAN)
                refreshVisibleHintForAbacusType()
                soundEngine.playBeadClick()
            }
        }

        btnModeQuiz.setOnClickListener {
            if (!isQuizMode) {
                enterQuizMode(loadFreshQuestion = currentQuestion == null)
            }
        }

        btnModeFree.setOnClickListener {
            if (isQuizMode) {
                enterFreePlayMode()
            }
        }

        btnLevel1.setOnClickListener { selectDifficulty(DifficultyLevel.LEVEL_1) }
        btnLevel2.setOnClickListener { selectDifficulty(DifficultyLevel.LEVEL_2) }
        btnLevel3.setOnClickListener { selectDifficulty(DifficultyLevel.LEVEL_3) }

        tvConnectionStatus.setOnClickListener {
            val msgRes = when (questionEngine.currentState) {
                EngineConnectionState.AI_ONLINE -> R.string.toast_status_online
                EngineConnectionState.CHECKING_ONLINE -> R.string.toast_status_checking
                EngineConnectionState.OFFLINE_AUTO_FALLBACK -> {
                    questionEngine.forceRetryOnlineNow()
                    R.string.toast_status_offline_auto
                }
                EngineConnectionState.OFFLINE_NO_KEY -> R.string.toast_status_no_key
                EngineConnectionState.OFFLINE_FORCED -> R.string.toast_status_forced_offline
            }
            Toast.makeText(this, msgRes, Toast.LENGTH_SHORT).show()
        }

        btnToggleLanguage.setOnClickListener {
            val nextLang = if (prefs.language == SempoaPrefs.LANG_BM) {
                SempoaPrefs.LANG_EN
            } else {
                SempoaPrefs.LANG_BM
            }
            prefs.language = nextLang
            recreate()
        }

        btnToggleTheme.setOnClickListener {
            val nextTheme = if (prefs.themeMode == SempoaPrefs.THEME_DARK) {
                SempoaPrefs.THEME_LIGHT
            } else {
                SempoaPrefs.THEME_DARK
            }
            prefs.themeMode = nextTheme
            SempoaApp.applySavedTheme(nextTheme)
        }

        btnSettings.setOnClickListener {
            showQuickSettingsDialog()
        }

        btnResetBeads.setOnClickListener {
            abacusView.resetBeads()
            soundEngine.playReset()
        }

        btnHint.setOnClickListener {
            toggleHintBanner()
        }

        btnCheckAnswer.setOnClickListener {
            if (!isQuizMode) {
                enterQuizMode(loadFreshQuestion = true)
            } else if (currentSolved) {
                loadNextQuestion()
            } else {
                checkCurrentAnswer()
            }
        }
    }

    private fun selectDifficulty(level: DifficultyLevel) {
        if (prefs.difficultyLevel == level && currentQuestion != null) return
        prefs.difficultyLevel = level
        updateLevelUi(level)
        if (isQuizMode) {
            loadNextQuestion()
        }
    }

    private fun enterFreePlayMode() {
        isQuizMode = false
        updateModeToggleUi()
        layoutLevelSelector.visibility = View.GONE
        tvQuestionExpr.visibility = View.GONE
        tvHintBanner.visibility = View.GONE
        btnHint.visibility = View.GONE

        tvBannerPrompt.setText(R.string.banner_free_prompt)
        tvBannerPrompt.setTextColor(ContextCompat.getColor(this, R.color.text_primary))

        ivCheckButtonIcon.setImageResource(R.drawable.ic_next)
        tvCheckButtonLabel.setText(R.string.btn_start_quiz)
    }

    private fun enterQuizMode(loadFreshQuestion: Boolean) {
        isQuizMode = true
        updateModeToggleUi()
        layoutLevelSelector.visibility = View.VISIBLE
        btnHint.visibility = View.VISIBLE

        if (loadFreshQuestion || currentQuestion == null) {
            loadNextQuestion()
        } else {
            renderQuestion(currentQuestion!!)
        }
    }

    private fun loadNextQuestion() {
        currentSolved = false
        hintUsedOnCurrent = false
        tvHintBanner.visibility = View.GONE
        abacusView.resetBeads()

        tvBannerPrompt.setText(R.string.banner_loading_ai)
        tvBannerPrompt.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        tvQuestionExpr.visibility = View.GONE
        ivCheckButtonIcon.setImageResource(R.drawable.ic_check)
        tvCheckButtonLabel.setText(R.string.btn_check)

        questionEngine.requestNextQuestion(
            level = prefs.difficultyLevel,
            abacusType = prefs.abacusType,
            language = prefs.language,
            rodCount = prefs.rodCount
        )
    }

    override fun onQuestionReady(question: AbacusQuestion) {
        currentQuestion = question
        currentSolved = false
        hintUsedOnCurrent = false
        if (isQuizMode) {
            renderQuestion(question)
        }
    }

    private fun renderQuestion(question: AbacusQuestion) {
        tvBannerPrompt.text = question.prompt
        tvBannerPrompt.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        tvHintBanner.visibility = View.GONE

        if (question.expression.isNotBlank() && question.expression != question.targetNumber.toString()) {
            tvQuestionExpr.text = question.expression
            tvQuestionExpr.visibility = View.VISIBLE
        } else {
            tvQuestionExpr.visibility = View.GONE
        }

        ivCheckButtonIcon.setImageResource(R.drawable.ic_check)
        tvCheckButtonLabel.setText(R.string.btn_check)
    }

    private fun toggleHintBanner() {
        val question = currentQuestion ?: return
        if (tvHintBanner.visibility == View.VISIBLE) {
            tvHintBanner.visibility = View.GONE
            return
        }
        hintUsedOnCurrent = true
        val isEn = prefs.language == SempoaPrefs.LANG_EN
        val hintText = if (question.hint.isNotBlank()) {
            question.hint
        } else {
            AbacusHintBuilder.buildHint(question.targetNumber, prefs.abacusType, isEn)
        }
        tvHintBanner.text = hintText
        tvHintBanner.visibility = View.VISIBLE
    }

    private fun refreshVisibleHintForAbacusType() {
        val question = currentQuestion ?: return
        if (tvHintBanner.visibility == View.VISIBLE) {
            val isEn = prefs.language == SempoaPrefs.LANG_EN
            tvHintBanner.text = AbacusHintBuilder.buildHint(question.targetNumber, prefs.abacusType, isEn)
        }
    }

    private fun checkCurrentAnswer() {
        val question = currentQuestion ?: return
        val currentVal = abacusView.model.getTotalValue()
        if (currentVal == question.targetNumber) {
            currentSolved = true
            soundEngine.playCorrect()
            val earnedStars = if (hintUsedOnCurrent) 1 else question.level.coerceIn(1, 3)
            prefs.addStar(earnedStars)
            prefs.incrementSolved()
            dailyStats.recordSolved()
            refreshCountersUi()

            tvBannerPrompt.text = getString(R.string.banner_quiz_correct, question.targetNumber, earnedStars)
            tvBannerPrompt.setTextColor(ContextCompat.getColor(this, R.color.accent_green))
            ivCheckButtonIcon.setImageResource(R.drawable.ic_next)
            tvCheckButtonLabel.setText(R.string.btn_next)
        } else {
            soundEngine.playWrong()
            tvBannerPrompt.text = getString(R.string.banner_quiz_try_again, currentVal)
            tvBannerPrompt.setTextColor(ContextCompat.getColor(this, R.color.accent_gold))
        }
    }

    override fun onConnectionStateChanged(state: EngineConnectionState) {
        when (state) {
            EngineConnectionState.AI_ONLINE -> {
                tvConnectionStatus.setBackgroundResource(R.drawable.bg_status_online)
                tvConnectionStatus.setTextColor(ContextCompat.getColor(this, R.color.accent_green))
                tvConnectionStatus.setText(R.string.status_online_ready)
            }
            EngineConnectionState.CHECKING_ONLINE -> {
                tvConnectionStatus.setBackgroundResource(R.drawable.bg_status_checking)
                tvConnectionStatus.setTextColor(ContextCompat.getColor(this, R.color.accent_cyan))
                tvConnectionStatus.setText(R.string.status_checking_online)
            }
            EngineConnectionState.OFFLINE_AUTO_FALLBACK -> {
                tvConnectionStatus.setBackgroundResource(R.drawable.bg_status_offline)
                tvConnectionStatus.setTextColor(ContextCompat.getColor(this, R.color.accent_gold))
                tvConnectionStatus.setText(R.string.status_offline_auto)
            }
            EngineConnectionState.OFFLINE_NO_KEY,
            EngineConnectionState.OFFLINE_FORCED -> {
                tvConnectionStatus.setBackgroundResource(R.drawable.bg_status_offline)
                tvConnectionStatus.setTextColor(ContextCompat.getColor(this, R.color.accent_gold))
                tvConnectionStatus.setText(R.string.status_offline_ready)
            }
        }
    }

    private fun updateAbacusTypeUi(type: AbacusType) {
        val activeColor = ContextCompat.getColor(this, R.color.text_on_accent)
        val inactiveColor = ContextCompat.getColor(this, R.color.text_secondary)

        if (type == AbacusType.SOROBAN) {
            btnSelectSoroban.setBackgroundResource(R.drawable.bg_segment_active)
            btnSelectSoroban.setTextColor(activeColor)
            btnSelectSuanpan.background = null
            btnSelectSuanpan.setTextColor(inactiveColor)
            tvAbacusTypeInfo.setText(R.string.soroban_desc)
        } else {
            btnSelectSuanpan.setBackgroundResource(R.drawable.bg_segment_active)
            btnSelectSuanpan.setTextColor(activeColor)
            btnSelectSoroban.background = null
            btnSelectSoroban.setTextColor(inactiveColor)
            tvAbacusTypeInfo.setText(R.string.suanpan_desc)
        }
    }

    private fun updateModeToggleUi() {
        val activeColor = ContextCompat.getColor(this, R.color.text_on_accent)
        val inactiveColor = ContextCompat.getColor(this, R.color.text_secondary)

        if (isQuizMode) {
            btnModeQuiz.setBackgroundResource(R.drawable.bg_segment_active)
            btnModeQuiz.setTextColor(activeColor)
            btnModeFree.background = null
            btnModeFree.setTextColor(inactiveColor)
        } else {
            btnModeFree.setBackgroundResource(R.drawable.bg_segment_active)
            btnModeFree.setTextColor(activeColor)
            btnModeQuiz.background = null
            btnModeQuiz.setTextColor(inactiveColor)
        }
    }

    private fun updateLevelUi(level: DifficultyLevel) {
        val activeColor = ContextCompat.getColor(this, R.color.text_on_accent)
        val inactiveColor = ContextCompat.getColor(this, R.color.text_secondary)

        val pairs = listOf(
            btnLevel1 to DifficultyLevel.LEVEL_1,
            btnLevel2 to DifficultyLevel.LEVEL_2,
            btnLevel3 to DifficultyLevel.LEVEL_3
        )
        for ((btn, item) in pairs) {
            if (item == level) {
                btn.setBackgroundResource(R.drawable.bg_segment_active)
                btn.setTextColor(activeColor)
            } else {
                btn.background = null
                btn.setTextColor(inactiveColor)
            }
        }
    }

    private fun updateThemeButtonIcon() {
        val iconRes = if (prefs.themeMode == SempoaPrefs.THEME_DARK) {
            R.drawable.ic_theme_dark
        } else {
            R.drawable.ic_theme_light
        }
        btnToggleTheme.setImageResource(iconRes)
    }

    private fun updateLanguageButtonLabel() {
        btnToggleLanguage.setText(
            if (prefs.language == SempoaPrefs.LANG_BM) R.string.lang_bm else R.string.lang_en
        )
    }

    override fun onValueChanged(totalValue: Long) {
        tvCurrentValue.text = totalValue.toString()
        tvPlaceBreakdown.text = formatPlaceBreakdown(totalValue)
    }

    private fun formatPlaceBreakdown(value: Long): String {
        if (value <= 0L) return getString(R.string.value_zero_desc)

        val parts = mutableListOf<String>()
        val tenThousands = (value / 10000L) % 10L
        val thousands = (value / 1000L) % 10L
        val hundreds = (value / 100L) % 10L
        val tens = (value / 10L) % 10L
        val ones = value % 10L

        if (tenThousands > 0) parts.add("$tenThousands ${getString(R.string.place_word_ten_thousands)}")
        if (thousands > 0) parts.add("$thousands ${getString(R.string.place_word_thousands)}")
        if (hundreds > 0) parts.add("$hundreds ${getString(R.string.place_word_hundreds)}")
        if (tens > 0) parts.add("$tens ${getString(R.string.place_word_tens)}")
        if (ones > 0) parts.add("$ones ${getString(R.string.place_word_ones)}")

        return parts.joinToString(" · ")
    }

    private fun openParentAiZone() {
        val showParentDialog = {
            ParentAiSettingsDialog.show(
                context = this,
                prefs = prefs,
                questionEngine = questionEngine,
                dailyStats = dailyStats,
                pinSecurity = pinSecurity,
                onConfigChanged = {
                    onConnectionStateChanged(questionEngine.currentState)
                },
                onProgressReset = {
                    refreshCountersUi()
                }
            )
        }

        if (pinSecurity.hasPin()) {
            ParentPinDialog.showUnlock(this, pinSecurity) {
                showParentDialog()
            }
        } else {
            showParentDialog()
        }
    }

    private fun showQuickSettingsDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_quick_settings, null)
        val dialog = AlertDialog.Builder(this)
            .setView(view)
            .create()

        val tvStatToday = view.findViewById<TextView>(R.id.tvStatToday)
        val tvStatStreak = view.findViewById<TextView>(R.id.tvStatStreak)
        val tvStatTotalSolved = view.findViewById<TextView>(R.id.tvStatTotalSolved)

        val btnDark = view.findViewById<TextView>(R.id.btnDialogThemeDark)
        val btnLight = view.findViewById<TextView>(R.id.btnDialogThemeLight)
        val btnRods4 = view.findViewById<TextView>(R.id.btnDialogRods4)
        val btnRods5 = view.findViewById<TextView>(R.id.btnDialogRods5)
        val switchSound = view.findViewById<SwitchCompat>(R.id.switchSound)
        val switchHaptics = view.findViewById<SwitchCompat>(R.id.switchHaptics)
        val btnOpenParentZone = view.findViewById<LinearLayout>(R.id.btnOpenParentZone)
        val btnClose = view.findViewById<TextView>(R.id.btnDialogClose)

        val snap = dailyStats.getSnapshot()
        tvStatToday.text = snap.todaySolved.toString()
        tvStatStreak.text = snap.currentStreak.toString()
        tvStatTotalSolved.text = prefs.totalSolvedCount.toString()

        fun refreshHighlights() {
            val onAccent = ContextCompat.getColor(this, R.color.text_on_accent)
            val primaryText = ContextCompat.getColor(this, R.color.text_primary)

            if (prefs.themeMode == SempoaPrefs.THEME_DARK) {
                btnDark.setBackgroundResource(R.drawable.bg_btn_primary)
                btnDark.setTextColor(onAccent)
                btnLight.setBackgroundResource(R.drawable.bg_btn_secondary)
                btnLight.setTextColor(primaryText)
            } else {
                btnLight.setBackgroundResource(R.drawable.bg_btn_primary)
                btnLight.setTextColor(onAccent)
                btnDark.setBackgroundResource(R.drawable.bg_btn_secondary)
                btnDark.setTextColor(primaryText)
            }

            if (prefs.rodCount == 4) {
                btnRods4.setBackgroundResource(R.drawable.bg_btn_primary)
                btnRods4.setTextColor(onAccent)
                btnRods5.setBackgroundResource(R.drawable.bg_btn_secondary)
                btnRods5.setTextColor(primaryText)
            } else {
                btnRods5.setBackgroundResource(R.drawable.bg_btn_primary)
                btnRods5.setTextColor(onAccent)
                btnRods4.setBackgroundResource(R.drawable.bg_btn_secondary)
                btnRods4.setTextColor(primaryText)
            }
        }

        switchSound.isChecked = prefs.soundEnabled
        switchHaptics.isChecked = prefs.hapticsEnabled
        refreshHighlights()

        btnDark.setOnClickListener {
            if (prefs.themeMode != SempoaPrefs.THEME_DARK) {
                prefs.themeMode = SempoaPrefs.THEME_DARK
                dialog.dismiss()
                SempoaApp.applySavedTheme(SempoaPrefs.THEME_DARK)
            }
        }

        btnLight.setOnClickListener {
            if (prefs.themeMode != SempoaPrefs.THEME_LIGHT) {
                prefs.themeMode = SempoaPrefs.THEME_LIGHT
                dialog.dismiss()
                SempoaApp.applySavedTheme(SempoaPrefs.THEME_LIGHT)
            }
        }

        btnRods4.setOnClickListener {
            prefs.rodCount = 4
            abacusView.setRodCount(4)
            refreshHighlights()
        }

        btnRods5.setOnClickListener {
            prefs.rodCount = 5
            abacusView.setRodCount(5)
            refreshHighlights()
        }

        switchSound.setOnCheckedChangeListener { _, isChecked ->
            prefs.soundEnabled = isChecked
            soundEngine.isEnabled = isChecked
            if (isChecked) soundEngine.playBeadClick()
        }

        switchHaptics.setOnCheckedChangeListener { _, isChecked ->
            prefs.hapticsEnabled = isChecked
            abacusView.hapticsEnabled = isChecked
        }

        btnOpenParentZone.setOnClickListener {
            dialog.dismiss()
            openParentAiZone()
        }

        btnClose.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }
}
