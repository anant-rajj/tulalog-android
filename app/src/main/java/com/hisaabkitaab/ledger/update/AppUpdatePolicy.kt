package com.hisaabkitaab.ledger.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Zero-server in-app update checker for Hisaab Kitaab.
 *
 * - Queries ONLY the public GitHub Releases API (unauthenticated GET, zero cookies,
 *   zero device IDs, zero customer/ledger data ever transmitted).
 * - When a newer release exists, opens the official release APK download link in the
 *   system browser so Android installs cleanly over the existing app while keeping all
 *   local ledger data untouched (and avoiding REQUEST_INSTALL_PACKAGES on Play Store).
 */
object AppUpdatePolicy {

    const val REPO_OWNER = "anant-rajj"
    const val REPO_NAME = "hisaab-kitaab"
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val RELEASES_PAGE_URL =
        "https://github.com/$REPO_OWNER/$REPO_NAME/releases/latest"

    enum class UpdateTrack {
        PLAY_STORE,
        DIRECT_GITHUB_RELEASE
    }

    enum class UpdateUrgency {
        FLEXIBLE,
        IMMEDIATE
    }

    data class UpdateStatus(
        val track: UpdateTrack,
        val currentVersion: String,
        val latestVersion: String?,
        val updateAvailable: Boolean,
        val downloadUrl: String = RELEASES_PAGE_URL,
        val releaseNotes: String = "",
        val urgency: UpdateUrgency = UpdateUrgency.FLEXIBLE,
        val error: String? = null
    )

    fun getInstalledVersion(context: Context): String {
        return runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName ?: "1.0.0"
        }.getOrDefault("1.0.0")
    }

    fun compareSemver(current: String, latest: String): Boolean {
        val c = current.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val l = latest.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val len = maxOf(c.size, l.size)
        for (i in 0 until len) {
            val cv = c.getOrElse(i) { 0 }
            val lv = l.getOrElse(i) { 0 }
            if (lv > cv) return true
            if (lv < cv) return false
        }
        return false
    }

    suspend fun checkGitHubRelease(context: Context): UpdateStatus = withContext(Dispatchers.IO) {
        val current = getInstalledVersion(context)
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "HisaabKitaab/$current")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                return@withContext UpdateStatus(
                    track = UpdateTrack.DIRECT_GITHUB_RELEASE,
                    currentVersion = current,
                    latestVersion = null,
                    updateAvailable = false,
                    error = "HTTP ${conn.responseCode}"
                )
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name", "").trim()
            val notes = json.optString("body", "").trim().take(400)
            val htmlUrl = json.optString("html_url", RELEASES_PAGE_URL)

            var apkUrl = htmlUrl
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url", htmlUrl)
                        break
                    }
                }
            }

            UpdateStatus(
                track = UpdateTrack.DIRECT_GITHUB_RELEASE,
                currentVersion = current,
                latestVersion = tag.ifBlank { null },
                updateAvailable = tag.isNotBlank() && compareSemver(current, tag),
                downloadUrl = apkUrl,
                releaseNotes = notes
            )
        } catch (e: Exception) {
            UpdateStatus(
                track = UpdateTrack.DIRECT_GITHUB_RELEASE,
                currentVersion = current,
                latestVersion = null,
                updateAvailable = false,
                error = e.message ?: "Network error"
            )
        } finally {
            conn?.disconnect()
        }
    }

    fun openDownload(context: Context, url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
