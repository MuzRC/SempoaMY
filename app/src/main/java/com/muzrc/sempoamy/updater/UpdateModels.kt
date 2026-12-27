package com.muzrc.sempoamy.updater

import java.io.File

data class UpdateInfo(
    val latestVersion: String,
    val versionCode: Int,
    val releaseNotes: String,
    val downloadUrl: String
)

sealed class UpdateCheckResult {
    data class UpToDate(val currentVersion: String, val currentCode: Int) : UpdateCheckResult()
    data class Available(val info: UpdateInfo) : UpdateCheckResult()
    data class Error(val detail: String) : UpdateCheckResult()
}

sealed class DownloadState {
    data object Idle : DownloadState()
    data class Downloading(
        val versionName: String,
        val progressPercent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : DownloadState()

    data class ReadyToInstall(
        val versionName: String,
        val apkFile: File
    ) : DownloadState()

    data class Error(val detail: String) : DownloadState()
}
