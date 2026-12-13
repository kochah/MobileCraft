package com.mobilecraft.pdfcraft.engine

import android.content.Context
import kotlinx.serialization.encodeToString
import java.io.File
import java.util.UUID

class SavedSignatureStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val sigDir = File(context.filesDir, "signatures").apply { mkdirs() }
    private val idDir = File(context.filesDir, "digital_ids").apply { mkdirs() }

    fun loadSignatures(): List<SavedSignatureEntry> {
        val raw = prefs.getString(KEY_SIGNATURES, null) ?: return emptyList()
        return runCatching {
            PdfJson.codec.decodeFromString<List<SavedSignatureEntry>>(raw)
        }.getOrDefault(emptyList())
    }

    fun saveDrawnSignature(
        label: String,
        strokes: List<List<List<Double>>>,
        colorArgb: Long,
    ): SavedSignatureEntry {
        val entry = SavedSignatureEntry(
            id = UUID.randomUUID().toString(),
            label = label.ifBlank { "Handwritten" },
            kind = "drawn",
            strokes = strokes,
            colorArgb = colorArgb,
        )
        persistSignatures(listOf(entry) + loadSignatures())
        return entry
    }

    fun saveTypedSignature(text: String, colorArgb: Long): SavedSignatureEntry {
        val clean = text.trim()
        val entry = SavedSignatureEntry(
            id = UUID.randomUUID().toString(),
            label = clean,
            kind = "typed",
            typedText = clean,
            colorArgb = colorArgb,
        )
        persistSignatures(listOf(entry) + loadSignatures())
        return entry
    }

    fun saveImageSignature(label: String, bytes: ByteArray): SavedSignatureEntry {
        val id = UUID.randomUUID().toString()
        val fileName = "$id.bin"
        File(sigDir, fileName).writeBytes(bytes)
        val entry = SavedSignatureEntry(
            id = id,
            label = label.ifBlank { "Signature Image" },
            kind = "image",
            imageFileName = fileName,
        )
        persistSignatures(listOf(entry) + loadSignatures())
        return entry
    }

    fun readSignatureImageBytes(entry: SavedSignatureEntry): ByteArray? {
        val name = entry.imageFileName ?: return null
        val file = File(sigDir, name)
        return if (file.isFile) file.readBytes() else null
    }

    fun deleteSignature(id: String) {
        val current = loadSignatures()
        current.firstOrNull { it.id == id }?.imageFileName?.let { fileName ->
            File(sigDir, fileName).delete()
        }
        persistSignatures(current.filterNot { it.id == id })
    }

    fun loadDigitalIds(): List<SavedDigitalIdEntry> {
        val raw = prefs.getString(KEY_DIGITAL_IDS, null) ?: return emptyList()
        return runCatching {
            PdfJson.codec.decodeFromString<List<SavedDigitalIdEntry>>(raw)
                .sortedByDescending { it.createdAtMs }
        }.getOrDefault(emptyList())
    }

    fun saveDigitalId(label: String, p12Bytes: ByteArray): SavedDigitalIdEntry {
        val id = UUID.randomUUID().toString()
        val fileName = "$id.p12"
        File(idDir, fileName).writeBytes(p12Bytes)
        val entry = SavedDigitalIdEntry(
            id = id,
            label = label.ifBlank { "Digital ID" },
            fileName = fileName,
            createdAtMs = System.currentTimeMillis(),
        )
        persistDigitalIds(listOf(entry) + loadDigitalIds())
        return entry
    }

    fun readDigitalIdBytes(entry: SavedDigitalIdEntry): ByteArray? {
        val file = File(idDir, entry.fileName)
        return if (file.isFile) file.readBytes() else null
    }

    fun deleteDigitalId(id: String) {
        val current = loadDigitalIds()
        current.firstOrNull { it.id == id }?.let { File(idDir, it.fileName).delete() }
        persistDigitalIds(current.filterNot { it.id == id })
    }

    private fun persistSignatures(list: List<SavedSignatureEntry>) {
        prefs.edit().putString(KEY_SIGNATURES, PdfJson.codec.encodeToString(list.take(24))).apply()
    }

    private fun persistDigitalIds(list: List<SavedDigitalIdEntry>) {
        prefs.edit().putString(KEY_DIGITAL_IDS, PdfJson.codec.encodeToString(list.take(16))).apply()
    }

    private companion object {
        const val PREFS_NAME = "mobilecraft_signatures_store"
        const val KEY_SIGNATURES = "saved_signatures_v1"
        const val KEY_DIGITAL_IDS = "saved_digital_ids_v1"
    }
}
