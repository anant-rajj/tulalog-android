package com.hisaabkitaab.ledger.util

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/**
 * Computes and verifies SHA-256 content hashes for user-linked call recordings.
 *
 * Security note: A matching SHA-256 hash verifies the audio file has not been modified
 * since it was linked inside Hisaab Kitaab. It does not prove call origin or replace any
 * legal certificate (e.g., BSA 2023 Section 63(4)).
 */
object RecordingIntegrity {

    enum class Status {
        UNCHANGED,
        CHANGED,
        UNAVAILABLE
    }

    suspend fun computeSha256(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buffer = ByteArray(8192)
                var read = stream.read(buffer)
                while (read != -1) {
                    digest.update(buffer, 0, read)
                    read = stream.read(buffer)
                }
            } ?: return@withContext null
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun verify(context: Context, uri: Uri, expectedSha256: String): Status {
        if (expectedSha256.isBlank()) return Status.UNAVAILABLE
        val actual = computeSha256(context, uri) ?: return Status.UNAVAILABLE
        return if (actual.equals(expectedSha256, ignoreCase = true)) {
            Status.UNCHANGED
        } else {
            Status.CHANGED
        }
    }
}
