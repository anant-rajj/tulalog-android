package com.tulalog.ledger.update

/**
 * Zero-server in-app update architecture contract for Hisaab Kitaab.
 *
 * - Play Store flavor (primary): Uses Google Play In-App Updates API (AppUpdateManager)
 *   with Flexible updates for normal releases and Immediate only for critical fixes.
 *   Never requests REQUEST_INSTALL_PACKAGES and sends zero user ledger data.
 *
 * - Direct APK flavor (optional, separate distribution): Queries unauthenticated
 *   GitHub Releases latest tag on user tap, verifies SHA256SUMS.txt and matching
 *   signing certificate (PackageManager.GET_SIGNING_CERTIFICATES) before invoking
 *   the system package installer.
 */
object AppUpdatePolicy {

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
        val urgency: UpdateUrgency = UpdateUrgency.FLEXIBLE
    )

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
}
