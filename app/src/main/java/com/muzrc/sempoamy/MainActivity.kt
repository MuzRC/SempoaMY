package com.muzrc.sempoamy

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import com.muzrc.sempoamy.data.SempoaPrefs
import com.muzrc.sempoamy.model.AbacusType
import com.muzrc.sempoamy.ui.AbacusView
import com.muzrc.sempoamy.util.LocaleHelper
import kotlin.random.Random

class MainActivity : AppCompatActivity(), AbacusView.OnValueChangeListener {

    private lateinit var prefs: SempoaPrefs
    private lateinit var abacusView: AbacusView

    private lateinit var btnSelectSoroban: TextView
    private lateinit var btnSelectSuanpan: TextView
    private lateinit var tvConnectionStatus: TextView
    private lateinit var tvStarsCount: TextView
    private lateinit var btnToggleLanguage: TextView
    private lateinit var btnToggleTheme: ImageButton
    private lateinit var btnSettings: ImageButton

    private lateinit var tvModeBadge: TextView
    private lateinit var tvBannerPrompt: TextView
    private lateinit var tvAbacusTypeInfo: TextView

    private lateinit var tvCurrentValue: TextView
    private lateinit var tvPlaceBreakdown: TextView
    private lateinit var btnResetBeads: LinearLayout
    private lateinit var btnRandomTarget: LinearLayout
    private lateinit var btnCheckAnswer: LinearLayout
    private lateinit var tvCheckButtonLabel: TextView

    private var targetNumber: Long? = null
    private var targetSolved: Boolean = false

    override fun attachBaseContext(newBase: Context) {
        val savedLang = SempoaPrefs(newBase).language
        super.attachBaseContext(LocaleHelper.wrapContext(newBase, savedLang))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = SempoaPrefs(this)
        SempoaApp.applySavedTheme(prefs.themeMode)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        setupInitialState()
        setupListeners()
    }

    private fun bindViews() {
        abacusView = findViewById(R.id.abacusView)
        btnSelectSoroban = findViewById(R.id.btnSelectSoroban)
        btnSelectSuanpan = findViewById(R.id.btnSelectSuanpan)
        tvConnectionStatus = findViewById(R.id.tvConnectionStatus)
        tvStarsCount = findViewById(R.id.tvStarsCount)
        btnToggleLanguage = findViewById(R.id.btnToggleLanguage)
        btnToggleTheme = findViewById(R.id.btnToggleTheme)
        btnSettings = findViewById(R.id.btnSettings)

        tvModeBadge = findViewById(R.id.tvModeBadge)
        tvBannerPrompt = findViewById(R.id.tvBannerPrompt)
        tvAbacusTypeInfo = findViewById(R.id.tvAbacusTypeInfo)

        tvCurrentValue = findViewById(R.id.tvCurrentValue)
        tvPlaceBreakdown = findViewById(R.id.tvPlaceBreakdown)
        btnResetBeads = findViewById(R.id.btnResetBeads)
        btnRandomTarget = findViewById(R.id.btnRandomTarget)
        btnCheckAnswer = findViewById(R.id.btnCheckAnswer)
        tvCheckButtonLabel = findViewById(R.id.tvCheckButtonLabel)
    }

    private fun setupInitialState() {
        abacusView.hapticsEnabled = prefs.hapticsEnabled
        abacusView.setRodCount(prefs.rodCount)
        abacusView.setAbacusType(prefs.abacusType)
        abacusView.onValueChangeListener = this

        updateAbacusTypeUi(prefs.abacusType)
        updateThemeButtonIcon()
        updateLanguageButtonLabel()
        updateConnectionBadge()
        tvStarsCount.text = prefs.starsCount.toString()
        enterFreePlayMode()
        onValueChanged(abacusView.model.getTotalValue())
    }

    private fun setupListeners() {
        btnSelectSoroban.setOnClickListener {
            if (prefs.abacusType != AbacusType.SOROBAN) {
                prefs.abacusType = AbacusType.SOROBAN
                abacusView.setAbacusType(AbacusType.SOROBAN)
                updateAbacusTypeUi(AbacusType.SOROBAN)
            }
        }

        btnSelectSuanpan.setOnClickListener {
            if (prefs.abacusType != AbacusType.SUANPAN) {
                prefs.abacusType = AbacusType.SUANPAN
                abacusView.setAbacusType(AbacusType.SUANPAN)
                updateAbacusTypeUi(AbacusType.SUANPAN)
            }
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

        tvModeBadge.setOnClickListener {
            if (targetNumber != null) {
                enterFreePlayMode()
            } else {
                startRandomTargetChallenge()
            }
        }

        btnResetBeads.setOnClickListener {
            abacusView.resetBeads()
        }

        btnRandomTarget.setOnClickListener {
            startRandomTargetChallenge()
        }

        btnCheckAnswer.setOnClickListener {
            if (targetSolved) {
                startRandomTargetChallenge()
            } else {
                checkCurrentTargetAnswer()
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

    private fun updateConnectionBadge() {
        if (prefs.onlinePreferred) {
            tvConnectionStatus.setBackgroundResource(R.drawable.bg_status_online)
            tvConnectionStatus.setTextColor(ContextCompat.getColor(this, R.color.accent_green))
            tvConnectionStatus.setText(R.string.status_online_ready)
        } else {
            tvConnectionStatus.setBackgroundResource(R.drawable.bg_status_offline)
            tvConnectionStatus.setTextColor(ContextCompat.getColor(this, R.color.accent_gold))
            tvConnectionStatus.setText(R.string.status_offline_ready)
        }
    }

    private fun enterFreePlayMode() {
        targetNumber = null
        targetSolved = false
        tvModeBadge.setText(R.string.mode_free_play)
        tvBannerPrompt.setText(R.string.banner_free_prompt)
        tvBannerPrompt.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        btnCheckAnswer.visibility = View.GONE
    }

    private fun startRandomTargetChallenge() {
        val maxVal = if (prefs.rodCount >= 5) 999 else 499
        val generated = Random.nextInt(1, maxVal + 1).toLong()
        targetNumber = generated
        targetSolved = false
        abacusView.resetBeads()

        tvModeBadge.setText(R.string.mode_quick_target)
        tvBannerPrompt.text = getString(R.string.banner_target_prompt, generated)
        tvBannerPrompt.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        tvCheckButtonLabel.setText(R.string.btn_check)
        btnCheckAnswer.visibility = View.VISIBLE
    }

    private fun checkCurrentTargetAnswer() {
        val target = targetNumber ?: return
        val current = abacusView.model.getTotalValue()
        if (current == target) {
            targetSolved = true
            val stars = prefs.addStar(1)
            tvStarsCount.text = stars.toString()
            tvBannerPrompt.text = getString(R.string.banner_target_correct, target)
            tvBannerPrompt.setTextColor(ContextCompat.getColor(this, R.color.accent_green))
            tvCheckButtonLabel.setText(R.string.btn_next)
        } else {
            tvBannerPrompt.text = getString(R.string.banner_target_try_again, current, target)
            tvBannerPrompt.setTextColor(ContextCompat.getColor(this, R.color.accent_gold))
        }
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

    private fun showQuickSettingsDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_quick_settings, null)
        val dialog = AlertDialog.Builder(this)
            .setView(view)
            .create()

        val btnDark = view.findViewById<TextView>(R.id.btnDialogThemeDark)
        val btnLight = view.findViewById<TextView>(R.id.btnDialogThemeLight)
        val btnRods4 = view.findViewById<TextView>(R.id.btnDialogRods4)
        val btnRods5 = view.findViewById<TextView>(R.id.btnDialogRods5)
        val switchHaptics = view.findViewById<SwitchCompat>(R.id.switchHaptics)
        val btnClose = view.findViewById<TextView>(R.id.btnDialogClose)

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

        switchHaptics.setOnCheckedChangeListener { _, isChecked ->
            prefs.hapticsEnabled = isChecked
            abacusView.hapticsEnabled = isChecked
        }

        btnClose.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }
}
