package com.mobilecraft.pdfcraft.engine

import android.graphics.Bitmap
import com.mobilecraft.kit.bridge.EngineException
import com.mobilecraft.kit.bridge.NativeLibraryLoader
import kotlinx.serialization.encodeToString
import java.nio.ByteBuffer
import java.nio.ByteOrder

object NativePdfEngine {
    init {
        NativeLibraryLoader.ensureLoaded("pdfcraft_jni")
    }

    private external fun nativeOpenBytes(name: String, bytes: ByteArray, password: String?): String
    private external fun nativeClose(docId: Long)
    private external fun nativeRenderPage(docId: Long, page: Int, maxW: Int, maxH: Int, preview: Boolean): ByteArray?
    private external fun nativeExtractPageText(docId: Long, page: Int): String
    private external fun nativeSearchText(docId: Long, query: String, caseSensitive: Boolean, maxHits: Int): String
    private external fun nativeAddInk(docId: Long, payloadJson: String): String
    private external fun nativeAddNote(docId: Long, payloadJson: String): String
    private external fun nativeListAnnotations(docId: Long, page: Int): String
    private external fun nativeDeleteAnnotation(docId: Long, page: Int, index: Int): String
    private external fun nativeRotatePages(docId: Long, pages: IntArray, degrees: Int): String
    private external fun nativeDeletePages(docId: Long, pages: IntArray): String
    private external fun nativeMovePage(docId: Long, from: Int, to: Int): String
    private external fun nativeInsertBlankPage(docId: Long, at: Int): String
    private external fun nativeSetDarkReading(docId: Long, enabled: Boolean): String
    private external fun nativeUndo(docId: Long): String
    private external fun nativeRedo(docId: Long): String
    private external fun nativeSaveBytes(docId: Long): ByteArray?
    private external fun nativeExtractPages(docId: Long, pages: IntArray): ByteArray?
    private external fun nativeGetDocSummary(docId: Long): String
    private external fun nativeCreateSamplePdf(): ByteArray?
    private external fun nativeCreateBlankPdf(pages: Int): ByteArray?
    private external fun nativeCreateFromImages(names: Array<String>, blobs: Array<ByteArray>): ByteArray?
    private external fun nativeCombinePdfs(names: Array<String>, blobs: Array<ByteArray>): ByteArray?

    fun openBytes(name: String, bytes: ByteArray, password: String?): DocSummary =
        PdfJson.parseEnvelope(nativeOpenBytes(name, bytes, password))

    fun close(docId: Long) = nativeClose(docId)

    fun getDocSummary(docId: Long): DocSummary =
        PdfJson.parseEnvelope(nativeGetDocSummary(docId))

    fun renderPageBitmap(docId: Long, page: Int, maxWidthPx: Int, maxHeightPx: Int, preview: Boolean): Bitmap {
        val packed = nativeRenderPage(docId, page, maxWidthPx, maxHeightPx, preview)
            ?: throw EngineException("RENDER_ERROR", "Unable to render page ${page + 1}")
        if (packed.size < 8) {
            throw EngineException("RENDER_ERROR", "Corrupted raster buffer")
        }
        val header = ByteBuffer.wrap(packed, 0, 8).order(ByteOrder.LITTLE_ENDIAN)
        val width = header.getInt(0)
        val height = header.getInt(4)
        val expectedBytes = width.toLong() * height.toLong() * 4L
        if (width <= 0 || height <= 0 || packed.size - 8L != expectedBytes) {
            throw EngineException("RENDER_ERROR", "Invalid raster dimensions ${width}x$height")
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(packed, 8, packed.size - 8))
        return bitmap
    }

    fun extractPageText(docId: Long, page: Int): String =
        PdfJson.parseEnvelope(nativeExtractPageText(docId, page))

    fun searchText(docId: Long, query: String, caseSensitive: Boolean = false, maxHits: Int = 200): List<SearchHit> =
        PdfJson.parseEnvelope(nativeSearchText(docId, query, caseSensitive, maxHits))

    fun addInk(docId: Long, command: InkCommand): DocSummary =
        PdfJson.parseEnvelope(nativeAddInk(docId, PdfJson.codec.encodeToString(command)))

    fun addNote(docId: Long, command: NoteCommand): DocSummary =
        PdfJson.parseEnvelope(nativeAddNote(docId, PdfJson.codec.encodeToString(command)))

    fun listAnnotations(docId: Long, page: Int): List<AnnotationMeta> =
        PdfJson.parseEnvelope(nativeListAnnotations(docId, page))

    fun deleteAnnotation(docId: Long, page: Int, index: Int): DocSummary =
        PdfJson.parseEnvelope(nativeDeleteAnnotation(docId, page, index))

    fun rotatePages(docId: Long, pages: IntArray, degrees: Int): DocSummary =
        PdfJson.parseEnvelope(nativeRotatePages(docId, pages, degrees))

    fun deletePages(docId: Long, pages: IntArray): DocSummary =
        PdfJson.parseEnvelope(nativeDeletePages(docId, pages))

    fun movePage(docId: Long, from: Int, to: Int): DocSummary =
        PdfJson.parseEnvelope(nativeMovePage(docId, from, to))

    fun insertBlankPage(docId: Long, at: Int): DocSummary =
        PdfJson.parseEnvelope(nativeInsertBlankPage(docId, at))

    fun setDarkReading(docId: Long, enabled: Boolean): DocSummary =
        PdfJson.parseEnvelope(nativeSetDarkReading(docId, enabled))

    fun undo(docId: Long): DocSummary =
        PdfJson.parseEnvelope(nativeUndo(docId))

    fun redo(docId: Long): DocSummary =
        PdfJson.parseEnvelope(nativeRedo(docId))

    fun saveBytes(docId: Long): ByteArray =
        nativeSaveBytes(docId) ?: throw EngineException("SAVE_ERROR", "Unable to serialize PDF")

    fun extractPages(docId: Long, pages: IntArray): ByteArray =
        nativeExtractPages(docId, pages) ?: throw EngineException("EXTRACT_ERROR", "Unable to extract pages")

    fun createSamplePdf(): ByteArray =
        nativeCreateSamplePdf() ?: throw EngineException("CREATE_ERROR", "Unable to create sample PDF")

    fun createBlankPdf(pages: Int = 1): ByteArray =
        nativeCreateBlankPdf(pages) ?: throw EngineException("CREATE_ERROR", "Unable to create blank PDF")

    fun createFromImages(images: List<Pair<String, ByteArray>>): ByteArray {
        val names = images.map { it.first }.toTypedArray()
        val blobs = images.map { it.second }.toTypedArray()
        return nativeCreateFromImages(names, blobs)
            ?: throw EngineException("CREATE_ERROR", "Unable to create PDF from images")
    }

    fun combinePdfs(sources: List<Pair<String, ByteArray>>): ByteArray {
        val names = sources.map { it.first }.toTypedArray()
        val blobs = sources.map { it.second }.toTypedArray()
        return nativeCombinePdfs(names, blobs)
            ?: throw EngineException("COMBINE_ERROR", "Unable to combine selected PDFs")
    }
}
