package com.hisaabkitaab.ledger.util

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.hisaabkitaab.ledger.data.CallRecordingEntity
import com.hisaabkitaab.ledger.data.CustomerEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID

/**
 * Storage Access Framework (SAF) scanner for Samsung One UI's local call recording folder:
 * Internal storage/Recordings/Call/
 *
 * Typical Samsung filename pattern:
 *   "Call recording <ContactName or Number>_YYMMDD_HHMMSS.m4a"
 *   "Call <ContactName or Number>_YYMMDD_HHMMSS.m4a"
 */
object CallRecordingScanner {
    private val samsungRegex = Regex("(?:Call recording|Call)\\s+(.+?)_(\\d{6})_(\\d{6})", RegexOption.IGNORE_CASE)
    private val dateParser = SimpleDateFormat("yyMMddHHmmss", Locale.US)

    suspend fun scanFolderAndMatch(
        context: Context,
        treeUri: Uri,
        customers: List<CustomerEntity>,
        existingUris: Set<String>
    ): List<CallRecordingEntity> = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        val matched = mutableListOf<CallRecordingEntity>()

        for (file in root.listFiles()) {
            if (!file.isFile) continue
            val name = file.name ?: continue
            val mime = file.type ?: ""
            val isAudio = mime.startsWith("audio/") ||
                name.endsWith(".m4a", true) ||
                name.endsWith(".mp3", true) ||
                name.endsWith(".wav", true) ||
                name.endsWith(".amr", true) ||
                name.endsWith(".ogg", true)
            if (!isAudio) continue

            val uriStr = file.uri.toString()
            if (uriStr in existingUris) continue

            val (parsedCaller, parsedTimestamp) = parseSamsungMeta(name, file.lastModified())
            val customer = matchCustomer(parsedCaller, name, customers) ?: continue
            val durationSec = extractDurationSec(context, file.uri)

            matched.add(
                CallRecordingEntity(
                    id = "rec_" + UUID.randomUUID().toString().take(8),
                    customerId = customer.id,
                    phone = customer.phone,
                    fileName = name,
                    contentUri = uriStr,
                    recordedAtMillis = parsedTimestamp,
                    durationSec = durationSec,
                    contextNote = ""
                )
            )
        }
        return matched
    }

    /**
     * Automatically finds call recordings on the phone via MediaStore (zero folder picking!).
     * Matches filenames/titles by last 10 phone digits or customer name.
     */
    suspend fun autoScanMediaStore(
        context: Context,
        customers: List<CustomerEntity>,
        existingUris: Set<String>
    ): List<CallRecordingEntity> = withContext(Dispatchers.IO) {
        val matched = mutableListOf<CallRecordingEntity>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.RELATIVE_PATH
        } else {
            MediaStore.Audio.Media.DATA
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_MODIFIED,
            relCol
        )
        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val modIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
                val relIdx = cursor.getColumnIndex(relCol)

                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameIdx) ?: continue
                    val relPath = if (relIdx >= 0) cursor.getString(relIdx) ?: "" else ""
                    val looksLikeCall = relPath.contains("Call", ignoreCase = true) ||
                        relPath.contains("Record", ignoreCase = true) ||
                        name.contains("Call", ignoreCase = true)
                    if (!looksLikeCall) continue

                    val id = cursor.getLong(idIdx)
                    val uri = ContentUris.withAppendedId(collection, id)
                    val uriStr = uri.toString()
                    if (uriStr in existingUris) continue

                    val modMillis = cursor.getLong(modIdx) * 1000L
                    val (parsedCaller, parsedTimestamp) = parseSamsungMeta(name, modMillis)
                    val customer = matchCustomer(parsedCaller, name, customers) ?: continue
                    val durSec = (cursor.getLong(durIdx) / 1000L).coerceAtLeast(0L)

                    matched.add(
                        CallRecordingEntity(
                            id = "rec_" + UUID.randomUUID().toString().take(8),
                            customerId = customer.id,
                            phone = customer.phone,
                            fileName = name,
                            contentUri = uriStr,
                            recordedAtMillis = parsedTimestamp,
                            durationSec = durSec,
                            contextNote = ""
                        )
                    )
                }
            }
        }
        matched
    }

    private fun parseSamsungMeta(fileName: String, fallbackMillis: Long): Pair<String, Long> {
        val m = samsungRegex.find(fileName)
        if (m != null) {
            val caller = m.groupValues[1].trim()
            val dtStr = m.groupValues[2] + m.groupValues[3]
            val parsed = runCatching { dateParser.parse(dtStr)?.time }.getOrNull() ?: fallbackMillis
            return caller to parsed
        }
        return fileName to fallbackMillis
    }

    private fun matchCustomer(
        parsedCaller: String,
        fullFileName: String,
        customers: List<CustomerEntity>
    ): CustomerEntity? {
        val digitsInCaller = parsedCaller.filter { it.isDigit() }
        val digitsInFile = fullFileName.filter { it.isDigit() }

        // 1. Prefer exact last-10-digit phone match
        for (c in customers) {
            val c10 = c.phone.filter { it.isDigit() }.takeLast(10)
            if (c10.length == 10 && (digitsInCaller.contains(c10) || digitsInFile.contains(c10))) {
                return c
            }
        }
        // 2. Fall back to case-insensitive name match
        return customers.firstOrNull { c ->
            c.name.isNotBlank() && parsedCaller.contains(c.name, ignoreCase = true)
        }
    }

    fun extractDurationSec(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            ms / 1000L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }
}
