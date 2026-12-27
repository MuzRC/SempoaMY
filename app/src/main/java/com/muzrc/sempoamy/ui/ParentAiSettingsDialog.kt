package com.muzrc.sempoamy.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import com.muzrc.sempoamy.R
import com.muzrc.sempoamy.data.DailyStatsManager
import com.muzrc.sempoamy.data.SempoaPrefs
import com.muzrc.sempoamy.engine.GeminiQuestionClient
import com.muzrc.sempoamy.engine.HybridQuestionEngine
import com.muzrc.sempoamy.security.ParentPinSecurity
import java.util.concurrent.Executors

object ParentAiSettingsDialog {

    fun show(
        context: Context,
        prefs: SempoaPrefs,
        questionEngine: HybridQuestionEngine,
        dailyStats: DailyStatsManager,
        pinSecurity: ParentPinSecurity,
        onConfigChanged: () -> Unit,
        onProgressReset: () -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_parent_ai_settings, null)
        val dialog = AlertDialog.Builder(context)
            .setView(view)
            .create()

        val switchOnlineDefault = view.findViewById<SwitchCompat>(R.id.switchOnlineDefault)
        val tvOnlineModeHint = view.findViewById<TextView>(R.id.tvOnlineModeHint)
        val etGeminiKey = view.findViewById<EditText>(R.id.etGeminiApiKey)
        val btnToggleKeyVis = view.findViewById<TextView>(R.id.btnToggleKeyVisibility)
        val btnSaveKey = view.findViewById<TextView>(R.id.btnSaveApiKey)
        val btnTestKey = view.findViewById<TextView>(R.id.btnTestApiKey)
        val btnDeleteKey = view.findViewById<TextView>(R.id.btnDeleteApiKey)
        val tvApiTestResult = view.findViewById<TextView>(R.id.tvApiTestResult)

        val tvCacheSummary = view.findViewById<TextView>(R.id.tvCacheSummary)
        val btnClearCache = view.findViewById<TextView>(R.id.btnClearCache)

        val tvPinStatus = view.findViewById<TextView>(R.id.tvPinStatus)
        val btnManagePin = view.findViewById<TextView>(R.id.btnManagePin)
        val btnRemovePin = view.findViewById<TextView>(R.id.btnRemovePin)

        val btnResetProgress = view.findViewById<TextView>(R.id.btnResetProgress)
        val btnClose = view.findViewById<TextView>(R.id.btnParentClose)

        val testExecutor = Executors.newSingleThreadExecutor()
        val mainHandler = Handler(Looper.getMainLooper())
        val geminiClient = GeminiQuestionClient()

        var isKeyVisible = false
        var isTesting = false

        fun refreshUi() {
            switchOnlineDefault.isChecked = prefs.onlinePreferred
            tvOnlineModeHint.setText(
                if (prefs.onlinePreferred) R.string.parent_online_hint_on else R.string.parent_online_hint_off
            )

            val cachedCount = questionEngine.getTotalCachedCount()
            tvCacheSummary.text = context.getString(R.string.parent_cache_count, cachedCount)

            if (pinSecurity.hasPin()) {
                tvPinStatus.setText(R.string.parent_pin_status_on)
                tvPinStatus.setTextColor(ContextCompat.getColor(context, R.color.accent_green))
                btnManagePin.setText(R.string.btn_change_pin)
                btnRemovePin.visibility = View.VISIBLE
            } else {
                tvPinStatus.setText(R.string.parent_pin_status_off)
                tvPinStatus.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                btnManagePin.setText(R.string.btn_set_pin)
                btnRemovePin.visibility = View.GONE
            }
        }

        etGeminiKey.setText(prefs.geminiApiKey)
        refreshUi()

        switchOnlineDefault.setOnCheckedChangeListener { _, isChecked ->
            prefs.onlinePreferred = isChecked
            questionEngine.onSettingsChanged()
            refreshUi()
            onConfigChanged()
        }

        btnToggleKeyVis.setOnClickListener {
            isKeyVisible = !isKeyVisible
            val cursor = etGeminiKey.selectionEnd.coerceAtLeast(0)
            etGeminiKey.inputType = if (isKeyVisible) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            etGeminiKey.setSelection(cursor.coerceAtMost(etGeminiKey.text.length))
            btnToggleKeyVis.setText(if (isKeyVisible) R.string.btn_hide else R.string.btn_show)
        }

        btnSaveKey.setOnClickListener {
            val enteredKey = etGeminiKey.text.toString().trim()
            prefs.geminiApiKey = enteredKey
            questionEngine.onSettingsChanged()
            onConfigChanged()

            tvApiTestResult.visibility = View.VISIBLE
            if (enteredKey.isEmpty()) {
                tvApiTestResult.setText(R.string.parent_key_cleared_msg)
                tvApiTestResult.setTextColor(ContextCompat.getColor(context, R.color.accent_gold))
            } else {
                tvApiTestResult.setText(R.string.parent_key_saved_msg)
                tvApiTestResult.setTextColor(ContextCompat.getColor(context, R.color.accent_green))
            }
        }

        btnTestKey.setOnClickListener {
            if (isTesting) return@setOnClickListener
            val candidateKey = etGeminiKey.text.toString().trim()
            if (candidateKey.isEmpty()) {
                tvApiTestResult.visibility = View.VISIBLE
                tvApiTestResult.setText(R.string.parent_test_empty_key)
                tvApiTestResult.setTextColor(ContextCompat.getColor(context, R.color.accent_gold))
                return@setOnClickListener
            }

            isTesting = true
            btnTestKey.isEnabled = false
            tvApiTestResult.visibility = View.VISIBLE
            tvApiTestResult.setText(R.string.parent_test_running)
            tvApiTestResult.setTextColor(ContextCompat.getColor(context, R.color.accent_cyan))

            testExecutor.execute {
                val res = geminiClient.testConnection(candidateKey)
                mainHandler.post {
                    isTesting = false
                    if (!dialog.isShowing) return@post
                    btnTestKey.isEnabled = true

                    if (res.isSuccess) {
                        prefs.geminiApiKey = candidateKey
                        questionEngine.onSettingsChanged()
                        onConfigChanged()
                        tvApiTestResult.setText(R.string.parent_test_success)
                        tvApiTestResult.setTextColor(ContextCompat.getColor(context, R.color.accent_green))
                    } else {
                        val msgRes = when (res.errorType) {
                            GeminiQuestionClient.ErrorType.AUTH_ERROR -> R.string.parent_test_auth_error
                            GeminiQuestionClient.ErrorType.RATE_LIMIT -> R.string.parent_test_rate_limit
                            else -> R.string.parent_test_network_error
                        }
                        tvApiTestResult.setText(msgRes)
                        tvApiTestResult.setTextColor(ContextCompat.getColor(context, R.color.accent_red))
                    }
                }
            }
        }

        btnDeleteKey.setOnClickListener {
            etGeminiKey.text.clear()
            prefs.geminiApiKey = ""
            questionEngine.clearCache()
            questionEngine.onSettingsChanged()
            refreshUi()
            onConfigChanged()
            tvApiTestResult.visibility = View.VISIBLE
            tvApiTestResult.setText(R.string.parent_key_cleared_msg)
            tvApiTestResult.setTextColor(ContextCompat.getColor(context, R.color.accent_gold))
        }

        btnClearCache.setOnClickListener {
            questionEngine.clearCache()
            refreshUi()
            Toast.makeText(context, R.string.parent_cache_cleared_toast, Toast.LENGTH_SHORT).show()
        }

        btnManagePin.setOnClickListener {
            ParentPinDialog.showSetPin(context, pinSecurity) {
                refreshUi()
                Toast.makeText(context, R.string.pin_saved_toast, Toast.LENGTH_SHORT).show()
            }
        }

        btnRemovePin.setOnClickListener {
            pinSecurity.clearPin()
            refreshUi()
            Toast.makeText(context, R.string.pin_removed_toast, Toast.LENGTH_SHORT).show()
        }

        btnResetProgress.setOnClickListener {
            AlertDialog.Builder(context)
                .setTitle(R.string.reset_progress_confirm_title)
                .setMessage(R.string.reset_progress_confirm_msg)
                .setPositiveButton(R.string.btn_reset) { _, _ ->
                    prefs.starsCount = 0
                    prefs.totalSolvedCount = 0
                    dailyStats.resetAll()
                    onProgressReset()
                    Toast.makeText(context, R.string.reset_progress_done_toast, Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(R.string.btn_cancel, null)
                .show()
        }

        btnClose.setOnClickListener { dialog.dismiss() }
        dialog.setOnDismissListener { testExecutor.shutdownNow() }
        dialog.show()
    }
}
