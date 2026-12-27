package com.muzrc.sempoamy.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import com.muzrc.sempoamy.R
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

object ApkInstaller {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val launchInProgress = AtomicBoolean(false)

    @Volatile
    private var lastLaunchElapsedMs: Long = 0L

    @Volatile
    private var lastAutoInstalledPath: String? = null

    @Volatile
    private var lastAutoInstalledModifiedMs: Long = 0L

    fun tryAutoInstallOnce(context: Context, apkFile: File): Boolean {
        val appContext = context.applicationContext
        if (!UpdateManager.isValidApkFile(apkFile)) return false

        val path = apkFile.absolutePath
        val modified = apkFile.lastModified()
        if (path == lastAutoInstalledPath && modified == lastAutoInstalledModifiedMs) {
            return false
        }

        lastAutoInstalledPath = path
        lastAutoInstalledModifiedMs = modified
        return installApk(appContext, apkFile, isAutoTrigger = true)
    }

    fun installApk(context: Context, apkFile: File, isAutoTrigger: Boolean = false): Boolean {
        val appContext = context.applicationContext
        if (!UpdateManager.isValidApkFile(apkFile)) {
            mainHandler.post {
                Toast.makeText(appContext, R.string.updater_invalid_apk, Toast.LENGTH_SHORT).show()
            }
            return false
        }

        val now = SystemClock.elapsedRealtime()
        if (now - lastLaunchElapsedMs < LAUNCH_COOLDOWN_MS) {
            return false
        }
        if (!launchInProgress.compareAndSet(false, true)) {
            return false
        }

        lastLaunchElapsedMs = now

        // Non-blocking main looper dispatch avoids UI/install freeze
        mainHandler.post {
            try {
                if (!appContext.packageManager.canRequestPackageInstalls()) {
                    Toast.makeText(appContext, R.string.updater_grant_install_perm, Toast.LENGTH_LONG).show()
                    val permIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${appContext.packageName}")
                    ).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    appContext.startActivity(permIntent)
                    if (isAutoTrigger) {
                        // Allow user to retry auto/manual install after granting permission
                        lastAutoInstalledPath = null
                    }
                    return@post
                }

                val authority = "${appContext.packageName}.fileprovider"
                val contentUri = FileProvider.getUriForFile(appContext, authority, apkFile)

                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(contentUri, APK_MIME_TYPE)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                appContext.startActivity(installIntent)
            } catch (_: Exception) {
                Toast.makeText(appContext, R.string.updater_install_launch_error, Toast.LENGTH_SHORT).show()
            } finally {
                mainHandler.postDelayed({ launchInProgress.set(false) }, 450L)
            }
        }
        return true
    }

    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    private const val LAUNCH_COOLDOWN_MS = 2_000L
}
