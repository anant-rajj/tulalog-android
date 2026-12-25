package com.hisaabkitaab.ledger.security

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

/**
 * Manages the single user-owned persistent vault folder (e.g. Documents/HisaabKitaabVault/)
 * via Android Storage Access Framework (SAF).
 *
 * Design:
 * - Active Room SQLite DB stays app-private for WAL safety and performance.
 * - All durable backups, encrypted media copies, and manifest metadata live inside ONE folder.
 * - Folder survives normal app uninstall; on reinstall, the user re-grants access to the same
 *   folder through ACTION_OPEN_DOCUMENT_TREE and Hisaab Kitaab validates manifest.json to reconnect.
 */
object VaultManager {
    const val RECOMMENDED_FOLDER_NAME = "HisaabKitaabVault"
    const val MANIFEST_FILE = "manifest.json"
    const val DB_DIR = "db"
    const val MEDIA_DIR = "media"
    const val BACKUP_FILE = "hisaabkitaab-backup.enc"
    const val SCHEMA_VERSION = 1

    data class VaultManifest(
        val vaultId: String,
        val schemaVersion: Int,
        val updatedAtMillis: Long,
        val backupSha256: String
    )

    fun persistTreePermission(context: Context, treeUri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        context.contentResolver.takePersistableUriPermission(treeUri, flags)
    }

    suspend fun ensureLayout(context: Context, treeUri: Uri): Boolean = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext false
        if (root.findFile(DB_DIR) == null) root.createDirectory(DB_DIR)
        if (root.findFile(MEDIA_DIR) == null) root.createDirectory(MEDIA_DIR)
        true
    }

    suspend fun readManifest(context: Context, treeUri: Uri): VaultManifest? = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext null
        val mf = root.findFile(MANIFEST_FILE) ?: return@withContext null
        val raw = runCatching {
            context.contentResolver.openInputStream(mf.uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }.getOrNull() ?: return@withContext null

        runCatching {
            val json = JSONObject(raw)
            VaultManifest(
                vaultId = json.getString("vault_id"),
                schemaVersion = json.optInt("schema_version", SCHEMA_VERSION),
                updatedAtMillis = json.optLong("updated_at_ms", 0L),
                backupSha256 = json.optString("backup_sha256", "")
            )
        }.getOrNull()
    }

    suspend fun writeManifest(
        context: Context,
        treeUri: Uri,
        existingVaultId: String? = null,
        backupSha256: String
    ): VaultManifest? = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext null
        val vaultId = existingVaultId ?: UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val json = JSONObject().apply {
            put("vault_id", vaultId)
            put("schema_version", SCHEMA_VERSION)
            put("updated_at_ms", now)
            put("backup_sha256", backupSha256)
        }
        val mf = root.findFile(MANIFEST_FILE) ?: root.createFile("application/json", MANIFEST_FILE)
            ?: return@withContext null
        context.contentResolver.openOutputStream(mf.uri, "wt")?.use { out ->
            out.write(json.toString(2).toByteArray(Charsets.UTF_8))
        } ?: return@withContext null

        VaultManifest(vaultId, SCHEMA_VERSION, now, backupSha256)
    }
}
