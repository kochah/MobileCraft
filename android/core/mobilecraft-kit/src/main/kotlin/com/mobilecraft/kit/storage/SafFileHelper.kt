package com.mobilecraft.kit.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

data class SafDocumentData(
    val name: String,
    val bytes: ByteArray,
    val uri: Uri,
    val canWrite: Boolean,
)

@Serializable
data class RecentDocEntry(
    val uriString: String,
    val name: String,
    val lastOpenedMs: Long,
)

class SafFileHelper(
    private val context: Context,
    prefsName: String = "mobilecraft_recents",
) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun takePersistableReadWrite(uri: Uri) {
        val resolver = context.contentResolver
        val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            resolver.takePersistableUriPermission(uri, rwFlags)
        } catch (_: SecurityException) {
            try {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Transient ACTION_VIEW / ACTION_SEND URIs do not grant persistable access.
            }
        }
    }

    fun readUri(uri: Uri, maxBytes: Int = DEFAULT_MAX_BYTES): SafDocumentData {
        val name = queryDisplayName(uri) ?: uri.lastPathSegment ?: "document.pdf"
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    throw IOException("File exceeds ${maxBytes / (1024 * 1024)} MB limit")
                }
                out.write(buf, 0, read)
            }
            out.toByteArray()
        } ?: throw IOException("Unable to open selected file")

        return SafDocumentData(
            name = name,
            bytes = bytes,
            uri = uri,
            canWrite = canWriteUri(uri),
        )
    }

    fun writeUri(uri: Uri, bytes: ByteArray) {
        val resolver = context.contentResolver
        val stream = try {
            resolver.openOutputStream(uri, "wt")
        } catch (_: Exception) {
            null
        } ?: resolver.openOutputStream(uri, "w")
        ?: throw IOException("Unable to write to destination")

        stream.use { out ->
            out.write(bytes)
            out.flush()
        }
    }

    fun sharePdfIntent(authority: String, fileName: String, bytes: ByteArray): Intent {
        val shareDir = File(context.cacheDir, "shared").apply { mkdirs() }
        // Keep only the latest shared file so cache stays bounded.
        shareDir.listFiles()?.forEach { it.delete() }
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .let { if (it.endsWith(".pdf", ignoreCase = true)) it else "$it.pdf" }
        val file = File(shareDir, safeName)
        file.writeBytes(bytes)

        val contentUri = FileProvider.getUriForFile(context, authority, file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, fileName)
    }

    fun loadRecents(): List<RecentDocEntry> {
        val raw = prefs.getString(KEY_RECENTS, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<RecentDocEntry>>(raw)
                .sortedByDescending { it.lastOpenedMs }
        }.getOrDefault(emptyList())
    }

    fun recordRecent(uri: Uri, name: String) {
        val uriString = uri.toString()
        val updated = buildList {
            add(RecentDocEntry(uriString = uriString, name = name, lastOpenedMs = System.currentTimeMillis()))
            loadRecents()
                .filterNot { it.uriString == uriString }
                .take(MAX_RECENTS - 1)
                .forEach { add(it) }
        }
        prefs.edit().putString(KEY_RECENTS, json.encodeToString(updated)).apply()
    }

    fun removeRecent(uriString: String) {
        val filtered = loadRecents().filterNot { it.uriString == uriString }
        prefs.edit().putString(KEY_RECENTS, json.encodeToString(filtered)).apply()
    }

    private fun queryDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") {
            return uri.lastPathSegment
        }
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun canWriteUri(uri: Uri): Boolean {
        if (uri.scheme == "file") {
            return uri.path?.let { File(it).canWrite() } ?: false
        }
        if (!DocumentsContract.isDocumentUri(context, uri)) {
            return false
        }
        return runCatching {
            context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_FLAGS), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
                    if (idx >= 0) {
                        val flags = cursor.getInt(idx)
                        (flags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0
                    } else {
                        false
                    }
                } else {
                    false
                }
            } ?: false
        }.getOrDefault(false)
    }

    companion object {
        const val DEFAULT_MAX_BYTES = 128 * 1024 * 1024
        private const val MAX_RECENTS = 12
        private const val KEY_RECENTS = "recent_docs_v1"
    }
}
