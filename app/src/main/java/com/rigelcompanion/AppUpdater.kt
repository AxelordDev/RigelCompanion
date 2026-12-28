package com.rigelcompanion

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal class AppUpdater(private val activity: Activity) {
    private val preferences = activity.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val downloadManager = activity.getSystemService(DownloadManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val pollDownload = object : Runnable {
        override fun run() {
            checkDownloadStatus()
        }
    }

    fun checkForUpdates() {
        Thread({
            try {
                val release = fetchLatestRelease() ?: return@Thread
                val currentVersion = activity.packageManager
                    .getPackageInfo(activity.packageName, 0)
                    .versionName ?: return@Thread
                if (!isNewerVersion(release.tagName, currentVersion)) return@Thread

                activity.runOnUiThread {
                    if (!activity.isFinishing && !activity.isDestroyed) {
                        showUpdatePrompt(release)
                    }
                }
            } catch (error: IOException) {
                Log.w(TAG, "Could not check GitHub for app updates.", error)
            } catch (error: JSONException) {
                Log.e(TAG, "Could not read the latest GitHub release.", error)
            }
        }, "rigel-update-check").apply {
            isDaemon = true
            start()
        }
    }

    fun onResume() {
        val pendingUrl = preferences.getString(KEY_PENDING_URL, null)
        if (pendingUrl != null) {
            preferences.edit().remove(KEY_PENDING_URL).apply()
            if (activity.packageManager.canRequestPackageInstalls()) {
                enqueueDownload(pendingUrl)
            } else {
                Toast.makeText(
                    activity,
                    "No se concedió permiso para instalar la actualización.",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
        checkDownloadStatus()
    }

    fun onPause() {
        handler.removeCallbacks(pollDownload)
    }

    fun onDestroy() {
        handler.removeCallbacks(pollDownload)
    }

    private fun fetchLatestRelease(): AppRelease? {
        val connection = URL(RELEASE_API_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = NETWORK_TIMEOUT_MS
        connection.readTimeout = NETWORK_TIMEOUT_MS
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        connection.setRequestProperty("User-Agent", "RigelCompanion-Android")

        try {
            when (connection.responseCode) {
                HttpURLConnection.HTTP_NOT_FOUND -> return null
                HttpURLConnection.HTTP_OK -> Unit
                else -> throw IOException("GitHub returned HTTP ${connection.responseCode}.")
            }

            val releaseJson = connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
            val tagName = releaseJson.getString("tag_name")
            val assets = releaseJson.getJSONArray("assets")
            val apkAsset = (0 until assets.length())
                .map { assets.getJSONObject(it) }
                .firstOrNull { it.optString("name") == APK_ASSET_NAME }

            if (apkAsset == null) {
                Log.w(TAG, "Latest GitHub release has no $APK_ASSET_NAME asset.")
                return null
            }

            val downloadUrl = apkAsset.getString("browser_download_url")
            val uri = Uri.parse(downloadUrl)
            if (uri.scheme != "https" || uri.host != "github.com") {
                throw IOException("The release APK URL is not a trusted GitHub HTTPS URL.")
            }

            return AppRelease(
                tagName = tagName,
                notes = releaseJson.optString("body").trim(),
                downloadUrl = downloadUrl,
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun showUpdatePrompt(release: AppRelease) {
        val message = buildString {
            append("La versión ${release.tagName} está disponible.")
            if (release.notes.isNotBlank()) {
                append("\n\n")
                append(release.notes.take(MAX_RELEASE_NOTES_LENGTH))
            }
        }
        AlertDialog.Builder(activity)
            .setTitle("Actualización disponible")
            .setMessage(message)
            .setNegativeButton("Más tarde", null)
            .setPositiveButton("Descargar e instalar") { _, _ ->
                startUpdateDownload(release.downloadUrl, release.tagName)
            }
            .show()
    }

    private fun startUpdateDownload(downloadUrl: String, tagName: String) {
        if (activity.packageManager.canRequestPackageInstalls()) {
            enqueueDownload(downloadUrl, tagName)
            return
        }

        preferences.edit().putString(KEY_PENDING_URL, downloadUrl).apply()
        Toast.makeText(
            activity,
            "Permite a Rigel instalar aplicaciones para continuar.",
            Toast.LENGTH_LONG,
        ).show()
        if (!openInstallPermissionSettings()) {
            preferences.edit().remove(KEY_PENDING_URL).apply()
        }
    }

    private fun enqueueDownload(downloadUrl: String, tagName: String = "update") {
        try {
            val filenameTag = tagName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val request = DownloadManager.Request(Uri.parse(downloadUrl))
                .setTitle("Rigel Companion $tagName")
                .setDescription("Descargando actualización")
                .setMimeType(APK_MIME_TYPE)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(
                    activity,
                    Environment.DIRECTORY_DOWNLOADS,
                    "rigel-companion-$filenameTag.apk",
                )
            val downloadId = downloadManager.enqueue(request)
            preferences.edit().putLong(KEY_DOWNLOAD_ID, downloadId).apply()
            handler.removeCallbacks(pollDownload)
            handler.post(pollDownload)
        } catch (error: SecurityException) {
            Log.e(TAG, "Permission denied while starting the update download.", error)
            Toast.makeText(activity, "No se pudo iniciar la descarga.", Toast.LENGTH_LONG).show()
        } catch (error: IllegalArgumentException) {
            Log.e(TAG, "Could not start downloading the app update.", error)
            Toast.makeText(activity, "No se pudo iniciar la descarga.", Toast.LENGTH_LONG).show()
        }
    }

    private fun checkDownloadStatus() {
        val downloadId = preferences.getLong(KEY_DOWNLOAD_ID, NO_DOWNLOAD)
        if (downloadId == NO_DOWNLOAD) return

        val cursor = downloadManager.query(DownloadManager.Query().setFilterById(downloadId))
        if (!cursor.moveToFirst()) {
            cursor.close()
            clearDownload()
            Log.e(TAG, "The update download disappeared from Android's download manager.")
            Toast.makeText(activity, "No se encontró la descarga de la actualización.", Toast.LENGTH_LONG)
                .show()
            return
        }

        val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
        val reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
        cursor.close()

        when (status) {
            DownloadManager.STATUS_SUCCESSFUL -> {
                if (!activity.packageManager.canRequestPackageInstalls()) {
                    handler.removeCallbacks(pollDownload)
                    showInstallPermissionPrompt()
                    return
                }
                installDownloadedApk(downloadId)
            }
            DownloadManager.STATUS_FAILED -> {
                clearDownload()
                Log.e(TAG, "Update download failed with DownloadManager reason $reason.")
                Toast.makeText(activity, "Falló la descarga de la actualización.", Toast.LENGTH_LONG)
                    .show()
            }
            else -> handler.postDelayed(pollDownload, DOWNLOAD_POLL_INTERVAL_MS)
        }
    }

    private fun showInstallPermissionPrompt() {
        AlertDialog.Builder(activity)
            .setTitle("Permiso de instalación")
            .setMessage("Permite a Rigel instalar aplicaciones en los ajustes para continuar.")
            .setNegativeButton("Ahora no", null)
            .setPositiveButton("Abrir ajustes") { _, _ ->
                openInstallPermissionSettings()
            }
            .show()
    }

    private fun openInstallPermissionSettings(): Boolean =
        try {
            activity.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${activity.packageName}"),
                ),
            )
            true
        } catch (error: ActivityNotFoundException) {
            reportSettingsError(error)
            false
        } catch (error: SecurityException) {
            reportSettingsError(error)
            false
        }

    private fun reportSettingsError(error: Exception) {
        Log.e(TAG, "Could not open Android's install-permission settings.", error)
        Toast.makeText(activity, "No se pudieron abrir los ajustes de instalación.", Toast.LENGTH_LONG)
            .show()
    }

    private fun installDownloadedApk(downloadId: Long) {
        val apkUri = downloadManager.getUriForDownloadedFile(downloadId)
        if (apkUri == null) {
            clearDownload()
            Log.e(TAG, "Android did not provide a URI for the downloaded update.")
            Toast.makeText(activity, "No se pudo abrir el instalador.", Toast.LENGTH_LONG).show()
            return
        }

        try {
            activity.startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(apkUri, APK_MIME_TYPE)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
            )
            clearDownload()
        } catch (error: ActivityNotFoundException) {
            clearDownload()
            Log.e(TAG, "Could not open Android's package installer.", error)
            Toast.makeText(activity, "No se pudo abrir el instalador de Android.", Toast.LENGTH_LONG)
                .show()
        } catch (error: SecurityException) {
            clearDownload()
            Log.e(TAG, "Could not open Android's package installer.", error)
            Toast.makeText(activity, "No se pudo abrir el instalador de Android.", Toast.LENGTH_LONG)
                .show()
        } catch (error: IllegalArgumentException) {
            clearDownload()
            Log.e(TAG, "Could not open Android's package installer.", error)
            Toast.makeText(activity, "No se pudo abrir el instalador de Android.", Toast.LENGTH_LONG)
                .show()
        }
    }

    private fun clearDownload() {
        handler.removeCallbacks(pollDownload)
        preferences.edit().remove(KEY_DOWNLOAD_ID).apply()
    }

    private fun isNewerVersion(candidate: String, current: String): Boolean {
        val candidateParts = parseVersion(candidate) ?: return false
        val currentParts = parseVersion(current) ?: return false
        for (index in candidateParts.indices) {
            if (candidateParts[index] != currentParts[index]) {
                return candidateParts[index] > currentParts[index]
            }
        }
        return false
    }

    private fun parseVersion(version: String): List<Int>? {
        val match = VERSION_PATTERN.matchEntire(version) ?: return null
        return (1..3).map { match.groupValues[it].toIntOrNull() ?: return null }
    }

    private data class AppRelease(
        val tagName: String,
        val notes: String,
        val downloadUrl: String,
    )

    private companion object {
        const val TAG = "RigelAppUpdater"
        const val PREFERENCES_NAME = "rigel_updates"
        const val KEY_PENDING_URL = "pending_update_url"
        const val KEY_DOWNLOAD_ID = "update_download_id"
        const val NO_DOWNLOAD = -1L
        const val APK_ASSET_NAME = "rigelcompanion.apk"
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        const val RELEASE_API_URL =
            "https://api.github.com/repos/AxelordDev/RigelCompanion/releases/latest"
        const val NETWORK_TIMEOUT_MS = 10_000
        const val DOWNLOAD_POLL_INTERVAL_MS = 1_000L
        const val MAX_RELEASE_NOTES_LENGTH = 2_000
        val VERSION_PATTERN = Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)$")
    }
}
