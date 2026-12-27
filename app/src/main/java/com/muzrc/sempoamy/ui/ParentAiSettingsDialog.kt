package com.muzrc.sempoamy.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.muzrc.sempoamy.BuildConfig
import com.muzrc.sempoamy.R
import com.muzrc.sempoamy.data.DailyStatsManager
import com.muzrc.sempoamy.data.SempoaPrefs
import com.muzrc.sempoamy.engine.GeminiQuestionClient
import com.muzrc.sempoamy.engine.HybridQuestionEngine
import com.muzrc.sempoamy.security.ParentPinSecurity
import com.muzrc.sempoamy.updater.ApkDownloadService
import com.muzrc.sempoamy.updater.ApkInstaller
import com.muzrc.sempoamy.updater.DownloadState
import com.muzrc.sempoamy.updater.UpdateCheckResult
import com.muzrc.sempoamy.updater.UpdateInfo
import com.muzrc.sempoamy.updater.UpdateManager
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

object ParentAiSettingsDialog {

    private const val REQ_POST_NOTIFICATIONS = 4410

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

        // Updater UI Views
        val tvCurrentAppVersion = view.findViewById<TextView>(R.id.tvCurrentAppVersion)
        val tvUpdateStatus = view.findViewById<TextView>(R.id.tvUpdateStatus)
        val tvUpdateReleaseNotes = view.findViewById<TextView>(R.id.tvUpdateReleaseNotes)
        val progressUpdateDownload = view.findViewById<ProgressBar>(R.id.progressUpdateDownload)
        val btnCheckUpdate = view.findViewById<TextView>(R.id.btnCheckUpdate)
        val btnDownloadOrCancel = view.findViewById<TextView>(R.id.btnDownloadOrCancel)
        val btnInstallSavedApk = view.findViewById<TextView>(R.id.btnInstallSavedApk)

        val btnResetProgress = view.findViewById<TextView>(R.id.btnResetProgress)
        val btnClose = view.findViewById<TextView>(R.id.btnParentClose)

        val ioExecutor = Executors.newSingleThreadExecutor()
        val mainHandler = Handler(Looper.getMainLooper())
        val geminiClient = GeminiQuestionClient()

        var isKeyVisible = false
        var isTestingKey = false
        var isCheckingUpdate = false
        var availableUpdate: UpdateInfo? = null
        var savedApkFile: File? = UpdateManager.getSavedValidApk(context)

        tvCurrentAppVersion.text = context.getString(
            R.string.updater_version_label,
            BuildConfig.VERSION_NAME,
            BuildConfig.VERSION_CODE
        )

        fun refreshGeneralUi() {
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

        fun renderUpdaterState(state: DownloadState) {
            if (!dialog.isShowing) return
            when (state) {
                is DownloadState.Downloading -> {
                    progressUpdateDownload.visibility = View.VISIBLE
                    progressUpdateDownload.isIndeterminate = state.totalBytes <= 0L
                    progressUpdateDownload.progress = state.progressPercent

                    val mbDone = state.downloadedBytes / (1024.0 * 1024.0)
                    tvUpdateStatus.text = if (state.totalBytes > 0L) {
                        val mbTotal = state.totalBytes / (1024.0 * 1024.0)
                        context.getString(
                            R.string.updater_downloading_progress,
                            state.versionName,
                            state.progressPercent,
                            String.format(Locale.US, "%.1f/%.1f MB", mbDone, mbTotal)
                        )
                    } else {
                        context.getString(
                            R.string.updater_downloading_bytes,
                            state.versionName,
                            String.format(Locale.US, "%.1f MB", mbDone)
                        )
                    }
                    tvUpdateStatus.setTextColor(ContextCompat.getColor(context, R.color.accent_cyan))

                    btnCheckUpdate.isEnabled = false
                    btnDownloadOrCancel.visibility = View.VISIBLE
                    btnDownloadOrCancel.setBackgroundResource(R.drawable.bg_btn_danger)
                    btnDownloadOrCancel.setTextColor(ContextCompat.getColor(context, R.color.accent_red))
                    btnDownloadOrCancel.setText(R.string.updater_btn_cancel_download)
                    btnInstallSavedApk.visibility = View.GONE
                }

                is DownloadState.ReadyToInstall -> {
                    savedApkFile = state.apkFile
                    progressUpdateDownload.visibility = View.GONE
                    tvUpdateStatus.text = context.getString(R.string.updater_ready_to_install, state.versionName)
                    tvUpdateStatus.setTextColor(ContextCompat.getColor(context, R.color.accent_green))

                    btnCheckUpdate.isEnabled = !isCheckingUpdate
                    btnDownloadOrCancel.visibility = View.GONE
                    btnInstallSavedApk.visibility = View.VISIBLE
                }

                is DownloadState.Error -> {
                    progressUpdateDownload.visibility = View.GONE
                    tvUpdateStatus.text = context.getString(R.string.updater_download_error_detail, state.detail)
                    tvUpdateStatus.setTextColor(ContextCompat.getColor(context, R.color.accent_red))

                    btnCheckUpdate.isEnabled = !isCheckingUpdate
                    if (availableUpdate != null) {
                        btnDownloadOrCancel.visibility = View.VISIBLE
                        btnDownloadOrCancel.setBackgroundResource(R.drawable.bg_btn_primary)
                        btnDownloadOrCancel.setTextColor(ContextCompat.getColor(context, R.color.text_on_accent))
                        btnDownloadOrCancel.setText(R.string.updater_btn_download)
                    } else {
                        btnDownloadOrCancel.visibility = View.GONE
                    }
                    btnInstallSavedApk.visibility = if (savedApkFile != null) View.VISIBLE else View.GONE
                }

                DownloadState.Idle -> {
                    progressUpdateDownload.visibility = View.GONE
                    btnCheckUpdate.isEnabled = !isCheckingUpdate

                    val update = availableUpdate
                    if (update != null) {
                        btnDownloadOrCancel.visibility = View.VISIBLE
                        btnDownloadOrCancel.setBackgroundResource(R.drawable.bg_btn_primary)
                        btnDownloadOrCancel.setTextColor(ContextCompat.getColor(context, R.color.text_on_accent))
                        btnDownloadOrCancel.setText(R.string.updater_btn_download)
                    } else {
                        btnDownloadOrCancel.visibility = View.GONE
                    }
                    savedApkFile = UpdateManager.getSavedValidApk(context)
                    btnInstallSavedApk.visibility = if (savedApkFile != null) View.VISIBLE else View.GONE
                }
            }
        }

        val downloadListener = object : ApkDownloadService.StateListener {
            override fun onDownloadStateChanged(state: DownloadState) {
                renderUpdaterState(state)
            }
        }

        etGeminiKey.setText(prefs.geminiApiKey)
        refreshGeneralUi()

        switchOnlineDefault.setOnCheckedChangeListener { _, isChecked ->
            prefs.onlinePreferred = isChecked
            questionEngine.onSettingsChanged()
            refreshGeneralUi()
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
            if (isTestingKey) return@setOnClickListener
            val candidateKey = etGeminiKey.text.toString().trim()
            if (candidateKey.isEmpty()) {
                tvApiTestResult.visibility = View.VISIBLE
                tvApiTestResult.setText(R.string.parent_test_empty_key)
                tvApiTestResult.setTextColor(ContextCompat.getColor(context, R.color.accent_gold))
                return@setOnClickListener
            }

            isTestingKey = true
            btnTestKey.isEnabled = false
            tvApiTestResult.visibility = View.VISIBLE
            tvApiTestResult.setText(R.string.parent_test_running)
            tvApiTestResult.setTextColor(ContextCompat.getColor(context, R.color.accent_cyan))

            ioExecutor.execute {
                val res = geminiClient.testConnection(candidateKey)
                mainHandler.post {
                    isTestingKey = false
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
            refreshGeneralUi()
            onConfigChanged()
            tvApiTestResult.visibility = View.VISIBLE
            tvApiTestResult.setText(R.string.parent_key_cleared_msg)
            tvApiTestResult.setTextColor(ContextCompat.getColor(context, R.color.accent_gold))
        }

        btnClearCache.setOnClickListener {
            questionEngine.clearCache()
            refreshGeneralUi()
            Toast.makeText(context, R.string.parent_cache_cleared_toast, Toast.LENGTH_SHORT).show()
        }

        btnManagePin.setOnClickListener {
            ParentPinDialog.showSetPin(context, pinSecurity) {
                refreshGeneralUi()
                Toast.makeText(context, R.string.pin_saved_toast, Toast.LENGTH_SHORT).show()
            }
        }

        btnRemovePin.setOnClickListener {
            pinSecurity.clearPin()
            refreshGeneralUi()
            Toast.makeText(context, R.string.pin_removed_toast, Toast.LENGTH_SHORT).show()
        }

        // Manual Update Check
        btnCheckUpdate.setOnClickListener {
            if (isCheckingUpdate) return@setOnClickListener
            isCheckingUpdate = true
            btnCheckUpdate.isEnabled = false
            tvUpdateReleaseNotes.visibility = View.GONE
            tvUpdateStatus.setText(R.string.updater_checking)
            tvUpdateStatus.setTextColor(ContextCompat.getColor(context, R.color.accent_cyan))

            ioExecutor.execute {
                val check = UpdateManager.checkForUpdate()
                mainHandler.post {
                    isCheckingUpdate = false
                    if (!dialog.isShowing) return@post
                    btnCheckUpdate.isEnabled = true

                    when (check) {
                        is UpdateCheckResult.UpToDate -> {
                            availableUpdate = null
                            tvUpdateStatus.text = context.getString(
                                R.string.updater_up_to_date,
                                check.currentVersion
                            )
                            tvUpdateStatus.setTextColor(ContextCompat.getColor(context, R.color.accent_green))
                            renderUpdaterState(ApkDownloadService.currentState)
                        }

                        is UpdateCheckResult.Available -> {
                            availableUpdate = check.info
                            tvUpdateStatus.text = context.getString(
                                R.string.updater_available_msg,
                                check.info.latestVersion
                            )
                            tvUpdateStatus.setTextColor(ContextCompat.getColor(context, R.color.accent_gold))
                            if (check.info.releaseNotes.isNotBlank()) {
                                tvUpdateReleaseNotes.text = check.info.releaseNotes
                                tvUpdateReleaseNotes.visibility = View.VISIBLE
                            }
                            renderUpdaterState(ApkDownloadService.currentState)
                        }

                        is UpdateCheckResult.Error -> {
                            tvUpdateStatus.text = context.getString(
                                R.string.updater_check_failed,
                                check.detail
                            )
                            tvUpdateStatus.setTextColor(ContextCompat.getColor(context, R.color.accent_red))
                        }
                    }
                }
            }
        }

        // Start / Cancel Foreground Download
        btnDownloadOrCancel.setOnClickListener {
            if (ApkDownloadService.currentState is DownloadState.Downloading) {
                ApkDownloadService.cancelDownload(context)
                tvUpdateStatus.setText(R.string.updater_cancelled)
                tvUpdateStatus.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                return@setOnClickListener
            }

            val info = availableUpdate ?: return@setOnClickListener
            requestNotificationPermissionIfNeeded(context)
            ApkDownloadService.startDownload(context, info)
        }

        // Install Saved APK
        btnInstallSavedApk.setOnClickListener {
            val file = savedApkFile ?: UpdateManager.getSavedValidApk(context)
            if (file != null) {
                ApkInstaller.installApk(context, file, isAutoTrigger = false)
            } else {
                btnInstallSavedApk.visibility = View.GONE
                Toast.makeText(context, R.string.updater_invalid_apk, Toast.LENGTH_SHORT).show()
            }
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
        dialog.setOnDismissListener {
            ApkDownloadService.removeListener(downloadListener)
            ioExecutor.shutdownNow()
        }

        dialog.show()
        ApkDownloadService.addListener(downloadListener)
    }

    private fun requestNotificationPermissionIfNeeded(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val activity = context as? Activity ?: return
        val granted = ContextCompat.checkSelfPermission(
            activity,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQ_POST_NOTIFICATIONS
            )
        }
    }
}
