package com.hisaabkitaab.ledger.security

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.hisaabkitaab.ledger.data.CallRecordingEntity
import com.hisaabkitaab.ledger.data.CustomerEntity
import com.hisaabkitaab.ledger.data.HisaabKitaabDatabase
import com.hisaabkitaab.ledger.data.TransactionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Compact, self-contained single-folder vault sync & restore engine.
 *
 * Writes inside ONE user-owned folder (Documents/HisaabKitaabVault/):
 *   - manifest.json                  (magic app marker, vault_id, schema_version, updated_at_ms, sha256)
 *   - hisaab_kitaab_vault.json.gz    (gzip-shrunk snapshot of all customers, transactions, recordings)
 *
 * Safety & edge-case guarantees:
 * - Ignores any unrelated extra files inside the folder (never deletes or reads them).
 * - Verifies manifest.json magic marker ("com.hisaabkitaab.ledger") + SHA-256 before restoring.
 * - If manifest is missing/foreign/corrupt, never overwrites unrelated files; treats as empty/new vault.
 * - Survives app uninstall cleanly because it lives in user-owned shared storage (Documents/).
 */
object VaultSyncEngine {
    const val APP_MAGIC = "com.hisaabkitaab.ledger"
    const val VAULT_FOLDER_NAME = "HisaabKitaabVault"
    const val MANIFEST_FILE = "manifest.json"
    const val SNAPSHOT_FILE = "hisaab_kitaab_vault.json.gz"
    const val SCHEMA_VERSION = 1

    sealed class RestoreResult {
        data class Restored(val customers: Int, val transactions: Int, val recordings: Int) : RestoreResult()
        data class EmptyOrNew(val reason: String) : RestoreResult()
        data class Failed(val reason: String) : RestoreResult()
    }

    suspend fun exportSnapshot(
        context: Context,
        treeUri: Uri,
        db: HisaabKitaabDatabase
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext false
            val customers = db.customerDao().getAllOnce()
            val transactions = mutableListOf<TransactionEntity>()
            val recordings = mutableListOf<CallRecordingEntity>()
            for (c in customers) {
                transactions.addAll(db.transactionDao().getForCustomerOnce(c.id))
                recordings.addAll(db.callRecordingDao().getForCustomerOnce(c.id))
            }

            val payloadJson = JSONObject().apply {
                put("app", APP_MAGIC)
                put("schema_version", SCHEMA_VERSION)
                put("exported_at_ms", System.currentTimeMillis())
                put("customers", JSONArray().apply {
                    customers.forEach { c ->
                        put(JSONObject().apply {
                            put("id", c.id)
                            put("name", c.name)
                            put("phone", c.phone)
                            put("address", c.address)
                            put("extraInfo", c.extraInfo)
                            put("createdAtMillis", c.createdAtMillis)
                            put("reminderDateIso", c.reminderDateIso ?: JSONObject.NULL)
                        })
                    }
                })
                put("transactions", JSONArray().apply {
                    transactions.forEach { t ->
                        put(JSONObject().apply {
                            put("id", t.id)
                            put("customerId", t.customerId)
                            put("type", t.type)
                            put("amountPaise", t.amountPaise)
                            put("note", t.note)
                            put("timestampMillis", t.timestampMillis)
                            put("attachmentUrisJoined", t.attachmentUrisJoined)
                            put("smsSentLog", t.smsSentLog)
                        })
                    }
                })
                put("recordings", JSONArray().apply {
                    recordings.forEach { r ->
                        put(JSONObject().apply {
                            put("id", r.id)
                            put("customerId", r.customerId)
                            put("phone", r.phone)
                            put("fileName", r.fileName)
                            put("contentUri", r.contentUri)
                            put("recordedAtMillis", r.recordedAtMillis)
                            put("durationSec", r.durationSec)
                            put("contextNote", r.contextNote)
                        })
                    }
                })
            }

            val gzBytes = gzip(payloadJson.toString().toByteArray(Charsets.UTF_8))
            val sha = sha256Hex(gzBytes)

            val snapDoc = root.findFile(SNAPSHOT_FILE)
                ?: root.createFile("application/gzip", SNAPSHOT_FILE)
                ?: return@withContext false
            context.contentResolver.openOutputStream(snapDoc.uri, "wt")?.use { out ->
                out.write(gzBytes)
                out.flush()
            } ?: return@withContext false

            val existingId = readValidManifestId(context, root)
            val manifest = JSONObject().apply {
                put("app", APP_MAGIC)
                put("vault_id", existingId ?: UUID.randomUUID().toString())
                put("schema_version", SCHEMA_VERSION)
                put("updated_at_ms", System.currentTimeMillis())
                put("snapshot_file", SNAPSHOT_FILE)
                put("sha256", sha)
                put("size_bytes", gzBytes.size)
            }
            val mfDoc = root.findFile(MANIFEST_FILE)
                ?: root.createFile("application/json", MANIFEST_FILE)
                ?: return@withContext false
            context.contentResolver.openOutputStream(mfDoc.uri, "wt")?.use { out ->
                out.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return@withContext false
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun restoreIfValid(
        context: Context,
        treeUri: Uri,
        db: HisaabKitaabDatabase
    ): RestoreResult = withContext(Dispatchers.IO) {
        try {
            val root = DocumentFile.fromTreeUri(context, treeUri)
                ?: return@withContext RestoreResult.Failed("Folder not accessible")

            val mfDoc = root.findFile(MANIFEST_FILE)
                ?: return@withContext RestoreResult.EmptyOrNew("No Hisaab Kitaab vault manifest found — ready to initialize")

            val mfRaw = context.contentResolver.openInputStream(mfDoc.uri)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: return@withContext RestoreResult.EmptyOrNew("Manifest unreadable — ignoring extra files")

            val mf = runCatching { JSONObject(mfRaw) }.getOrNull()
                ?: return@withContext RestoreResult.EmptyOrNew("Manifest invalid — ignoring extra files")

            if (mf.optString("app") != APP_MAGIC) {
                return@withContext RestoreResult.EmptyOrNew("Folder belongs to another app — ignoring extra files")
            }

            val snapName = mf.optString("snapshot_file", SNAPSHOT_FILE)
            val expectedSha = mf.optString("sha256", "")
            val snapDoc = root.findFile(snapName)
                ?: return@withContext RestoreResult.EmptyOrNew("Snapshot file missing — starting fresh")

            val gzBytes = context.contentResolver.openInputStream(snapDoc.uri)
                ?.use { it.readBytes() }
                ?: return@withContext RestoreResult.Failed("Could not read snapshot")

            if (expectedSha.isNotBlank() && !sha256Hex(gzBytes).equals(expectedSha, ignoreCase = true)) {
                return@withContext RestoreResult.Failed("Vault checksum mismatch — refusing corrupted restore")
            }

            val jsonStr = gunzip(gzBytes).toString(Charsets.UTF_8)
            val rootJson = JSONObject(jsonStr)
            if (rootJson.optString("app") != APP_MAGIC) {
                return@withContext RestoreResult.Failed("Snapshot marker mismatch")
            }

            val cArr = rootJson.optJSONArray("customers") ?: JSONArray()
            val tArr = rootJson.optJSONArray("transactions") ?: JSONArray()
            val rArr = rootJson.optJSONArray("recordings") ?: JSONArray()

            for (i in 0 until cArr.length()) {
                val o = cArr.getJSONObject(i)
                val rem = if (o.isNull("reminderDateIso")) null else o.optString("reminderDateIso")
                db.customerDao().upsert(
                    CustomerEntity(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        phone = o.getString("phone"),
                        address = o.optString("address", ""),
                        extraInfo = o.optString("extraInfo", ""),
                        createdAtMillis = o.optLong("createdAtMillis", System.currentTimeMillis()),
                        reminderDateIso = rem
                    )
                )
            }
            for (i in 0 until tArr.length()) {
                val o = tArr.getJSONObject(i)
                db.transactionDao().upsert(
                    TransactionEntity(
                        id = o.getString("id"),
                        customerId = o.getString("customerId"),
                        type = o.getString("type"),
                        amountPaise = o.getLong("amountPaise"),
                        note = o.optString("note", ""),
                        timestampMillis = o.optLong("timestampMillis", System.currentTimeMillis()),
                        attachmentUrisJoined = o.optString("attachmentUrisJoined", ""),
                        smsSentLog = o.optString("smsSentLog", "")
                    )
                )
            }
            for (i in 0 until rArr.length()) {
                val o = rArr.getJSONObject(i)
                db.callRecordingDao().upsert(
                    CallRecordingEntity(
                        id = o.getString("id"),
                        customerId = o.getString("customerId"),
                        phone = o.getString("phone"),
                        fileName = o.getString("fileName"),
                        contentUri = o.getString("contentUri"),
                        recordedAtMillis = o.getLong("recordedAtMillis", System.currentTimeMillis()),
                        durationSec = o.optLong("durationSec", 0L),
                        contextNote = o.optString("contextNote", "")
                    )
                )
            }
            RestoreResult.Restored(cArr.length(), tArr.length(), rArr.length())
        } catch (e: Exception) {
            RestoreResult.Failed(e.message ?: "Restore error")
        }
    }

    private fun readValidManifestId(context: Context, root: DocumentFile): String? {
        val mfDoc = root.findFile(MANIFEST_FILE) ?: return null
        val raw = runCatching {
            context.contentResolver.openInputStream(mfDoc.uri)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }.getOrNull() ?: return null
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        return if (json.optString("app") == APP_MAGIC) json.optString("vault_id").ifBlank { null } else null
    }

    private fun gzip(input: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(input) }
        return bos.toByteArray()
    }

    private fun gunzip(input: ByteArray): ByteArray {
        return GZIPInputStream(ByteArrayInputStream(input)).use { it.readBytes() }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
