package com.hisaabkitaab.ledger.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads a release APK directly inside Hisaab Kitaab (no browser / no GitHub page)
 * and launches Android's native Package Installer sheet via FileProvider.
 */
object InAppUpdater {

    suspend fun downloadAndInstall(
        context: Context,
        apkUrl: String,
        versionTag: String,
        onProgress: (percent: Int) -> Unit,
        onStatus: (String) -> Unit,
        onError: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val safeName = "hisaab-kitaab-${versionTag.replace(Regex("[^A-Za-z0-9._-]"), "")}.apk"
            val apkFile = File(updatesDir, safeName)
            val tmpFile = File(updatesDir, "$safeName.part")
            if (tmpFile.exists()) tmpFile.delete()
            if (apkFile.exists()) apkFile.delete()

            withContext(Dispatchers.Main) { onStatus("Connecting...") }

            conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15000
                readTimeout = 30000
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("User-Agent", "HisaabKitaab-Updater")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                withContext(Dispatchers.Main) { onError("Download failed: HTTP ${conn.responseCode}") }
                return@withContext
            }

            val total = conn.contentLengthLong
            var downloaded = 0L
            var lastPct = -1

            conn.inputStream.buffered(32 * 1024).use { input ->
                FileOutputStream(tmpFile).buffered(32 * 1024).use { output ->
                    val buf = ByteArray(32 * 1024)
                    var read = input.read(buf)
                    while (read != -1) {
                        output.write(buf, 0, read)
                        downloaded += read
                        if (total > 0) {
                            val pct = ((downloaded * 100) / total).toInt().coerceIn(0, 99)
                            if (pct != lastPct) {
                                lastPct = pct
                                withContext(Dispatchers.Main) { onProgress(pct) }
                            }
                        }
                        read = input.read(buf)
                    }
                    output.flush()
                }
            }

            if (downloaded < 100_000L || !tmpFile.exists()) {
                withContext(Dispatchers.Main) { onError("Downloaded file is incomplete ($downloaded bytes).") }
                return@withContext
            }
            if (!tmpFile.renameTo(apkFile)) {
                tmpFile.copyTo(apkFile, overwrite = true)
                tmpFile.delete()
            }

            withContext(Dispatchers.Main) {
                onProgress(100)
                onStatus("Opening Android installer...")
                launchInstaller(context, apkFile, onError)
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) { onError("Update failed: ${e.message ?: "unknown error"}") }
        } finally {
            conn?.disconnect()
        }
    }

    private fun launchInstaller(context: Context, apkFile: File, onError: (String) -> Unit) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            ) {
                val settingsIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(settingsIntent)
                Toast.makeText(
                    context,
                    "Allow 'Install unknown apps' for Hisaab Kitaab, then tap Update Now again.",
                    Toast.LENGTH_LONG
                ).show()
                return
            }

            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            context.startActivity(installIntent)
        } catch (e: Exception) {
            onError("Could not open installer: ${e.message ?: "unknown error"}")
        }
    }
}
