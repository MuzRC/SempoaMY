package com.muzrc.sempoamy.updater

import android.content.Context
import com.muzrc.sempoamy.BuildConfig
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object UpdateManager {

    const val VERSION_JSON_URL =
        "https://raw.githubusercontent.com/MuzRC/SempoaMY/main/version.json"

    private const val UPDATES_DIR_NAME = "updates"
    private const val MIN_VALID_APK_BYTES = 50_000L
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 10_000

    fun getUpdatesDir(context: Context): File {
        val dir = File(context.applicationContext.cacheDir, UPDATES_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getTargetApkFile(context: Context, versionName: String): File {
        val safeVer = versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(getUpdatesDir(context), "SempoaMY-v${safeVer}.apk")
    }

    fun getSavedValidApk(context: Context): File? {
        val dir = getUpdatesDir(context)
        val candidates = dir.listFiles { file ->
            file.isFile && file.name.endsWith(".apk", ignoreCase = true)
        } ?: return null

        val sorted = candidates.sortedByDescending { it.lastModified() }
        for (file in sorted) {
            if (isValidApkFile(file)) {
                return file
            } else {
                file.delete()
            }
        }
        return null
    }

    fun cleanupOldApks(context: Context, keepFile: File? = null) {
        val dir = getUpdatesDir(context)
        val keepPath = keepFile?.absolutePath
        dir.listFiles()?.forEach { file ->
            if (keepPath == null || file.absolutePath != keepPath) {
                if (file.name.endsWith(".apk", ignoreCase = true) ||
                    file.name.endsWith(".part", ignoreCase = true)
                ) {
                    file.delete()
                }
            }
        }
    }

    fun isValidApkFile(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < MIN_VALID_APK_BYTES) {
            return false
        }
        return try {
            val header = ByteArray(4)
            FileInputStream(file).use { fis ->
                if (fis.read(header) != 4) return false
            }
            // ZIP/APK magic bytes: PK
            header[0] == 0x50.toByte() &&
                header[1] == 0x4B.toByte() &&
                header[2] == 0x03.toByte() &&
                header[3] == 0x04.toByte()
        } catch (_: Exception) {
            false
        }
    }

    fun checkForUpdate(): UpdateCheckResult {
        var conn: HttpURLConnection? = null
        return try {
            val cacheBuster = System.currentTimeMillis()
            val url = URL("$VERSION_JSON_URL?t=$cacheBuster")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Accept", "application/json")
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                return UpdateCheckResult.Error("HTTP $code")
            }

            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use {
                it.readText()
            }
            val json = JSONObject(body)
            val latestVersion = json.optString("latestVersion", "").trim()
            val remoteCode = json.optInt("versionCode", 0)
            val releaseNotes = json.optString("releaseNotes", "").trim()
            val downloadUrl = json.optString("downloadUrl", "").trim()

            if (latestVersion.isEmpty() || downloadUrl.isEmpty()) {
                return UpdateCheckResult.Error("Invalid version metadata")
            }

            val isNewer = if (remoteCode > 0) {
                remoteCode > BuildConfig.VERSION_CODE
            } else {
                compareVersions(latestVersion, BuildConfig.VERSION_NAME) > 0
            }

            if (isNewer) {
                UpdateCheckResult.Available(
                    UpdateInfo(
                        latestVersion = latestVersion,
                        versionCode = remoteCode,
                        releaseNotes = releaseNotes,
                        downloadUrl = downloadUrl
                    )
                )
            } else {
                UpdateCheckResult.UpToDate(
                    currentVersion = BuildConfig.VERSION_NAME,
                    currentCode = BuildConfig.VERSION_CODE
                )
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(e.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }

    private fun compareVersions(remote: String, local: String): Int {
        val rParts = remote.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val lParts = local.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val rv = rParts.getOrElse(i) { 0 }
            val lv = lParts.getOrElse(i) { 0 }
            if (rv != lv) return rv.compareTo(lv)
        }
        return 0
    }
}
