package com.mobilecraft.pdfcraft.engine

import android.graphics.Bitmap
import android.util.LruCache
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext

private data class PageCacheKey(
    val docId: Long,
    val revision: Long,
    val page: Int,
    val widthBucket: Int,
    val preview: Boolean,
)

class PdfRepository {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val engineDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)

    private val maxCacheKb = (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt().coerceIn(16_384, 65_536)
    private val bitmapCache = object : LruCache<PageCacheKey, Bitmap>(maxCacheKb) {
        override fun sizeOf(key: PageCacheKey, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    suspend fun openBytes(name: String, bytes: ByteArray, password: String?): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.openBytes(name, bytes, password) }

    suspend fun getDocSummary(docId: Long): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.getDocSummary(docId) }

    suspend fun close(docId: Long) = withContext(engineDispatcher) {
        NativePdfEngine.close(docId)
    }

    suspend fun renderPage(
        docId: Long,
        revision: Long,
        page: Int,
        maxWidthPx: Int,
        maxHeightPx: Int,
        preview: Boolean,
    ): Bitmap {
        val bucket = if (preview) 360 else ((maxWidthPx + 255) / 256) * 256
        val key = PageCacheKey(docId, revision, page, bucket, preview)
        bitmapCache.get(key)?.let { if (!it.isRecycled) return it }

        val bmp = withContext(engineDispatcher) {
            NativePdfEngine.renderPageBitmap(docId, page, bucket, maxHeightPx.coerceIn(360, 3072), preview)
        }
        bitmapCache.put(key, bmp)
        return bmp
    }

    suspend fun extractPageText(docId: Long, page: Int): String =
        withContext(engineDispatcher) { NativePdfEngine.extractPageText(docId, page) }

    suspend fun searchText(docId: Long, query: String): List<SearchHit> =
        withContext(engineDispatcher) { NativePdfEngine.searchText(docId, query) }

    suspend fun addInk(docId: Long, command: InkCommand): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.addInk(docId, command) }

    suspend fun addNote(docId: Long, command: NoteCommand): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.addNote(docId, command) }

    suspend fun deleteAnnotation(docId: Long, page: Int, index: Int): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.deleteAnnotation(docId, page, index) }

    suspend fun rotatePages(docId: Long, pages: IntArray, degrees: Int): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.rotatePages(docId, pages, degrees) }

    suspend fun deletePages(docId: Long, pages: IntArray): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.deletePages(docId, pages) }

    suspend fun movePage(docId: Long, from: Int, to: Int): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.movePage(docId, from, to) }

    suspend fun insertBlankPage(docId: Long, at: Int): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.insertBlankPage(docId, at) }

    suspend fun setDarkReading(docId: Long, enabled: Boolean): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.setDarkReading(docId, enabled) }

    suspend fun undo(docId: Long): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.undo(docId) }

    suspend fun redo(docId: Long): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.redo(docId) }

    suspend fun saveBytes(docId: Long): ByteArray =
        withContext(engineDispatcher) { NativePdfEngine.saveBytes(docId) }

    suspend fun extractPages(docId: Long, pages: IntArray): ByteArray =
        withContext(engineDispatcher) { NativePdfEngine.extractPages(docId, pages) }

    suspend fun createSamplePdf(): ByteArray =
        withContext(engineDispatcher) { NativePdfEngine.createSamplePdf() }

    suspend fun createBlankPdf(pages: Int = 1): ByteArray =
        withContext(engineDispatcher) { NativePdfEngine.createBlankPdf(pages) }

    suspend fun createFromImages(images: List<Pair<String, ByteArray>>): ByteArray =
        withContext(engineDispatcher) { NativePdfEngine.createFromImages(images) }

    suspend fun combinePdfs(sources: List<Pair<String, ByteArray>>): ByteArray =
        withContext(engineDispatcher) { NativePdfEngine.combinePdfs(sources) }

    // Fill & Sign + Digital Signatures
    suspend fun addDrawnSignature(docId: Long, cmd: DrawnSignatureCmd): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "add_drawn_signature", cmd) }

    suspend fun addTypedSignature(docId: Long, cmd: TypedSignatureCmd): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "add_typed_signature", cmd) }

    suspend fun addImageSignature(
        docId: Long,
        page: Int,
        nx: Double,
        ny: Double,
        imageBytes: ByteArray,
    ): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.addImageSignature(docId, page, nx, ny, imageBytes) }

    suspend fun addFillMark(docId: Long, cmd: FillMarkCmd): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "add_fill_mark", cmd) }

    suspend fun addTypewriter(docId: Long, cmd: TypewriterCmd): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "add_typewriter", cmd) }

    suspend fun addStamp(docId: Long, cmd: StampCmd): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "add_stamp", cmd) }

    suspend fun flattenFillSign(docId: Long): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatchEmpty(docId, "flatten_fill_sign") }

    suspend fun createSelfSignedId(commonName: String, org: String, email: String, password: String): ByteArray =
        withContext(engineDispatcher) { NativePdfEngine.createSelfSignedId(commonName, org, email, password) }

    suspend fun signWithPkcs12(
        docId: Long,
        p12Bytes: ByteArray,
        password: String,
        cmd: DigitalSignCmd,
        graphicImageBytes: ByteArray? = null,
    ): DocSummary =
        withContext(engineDispatcher) {
            NativePdfEngine.signWithPkcs12(docId, p12Bytes, password, cmd, graphicImageBytes)
        }

    suspend fun listSignatures(docId: Long): List<SignatureItem> =
        withContext(engineDispatcher) { NativePdfEngine.dispatchEmpty(docId, "list_signatures") }

    // Annotations, Shapes, Comments & Redaction
    suspend fun addShape(docId: Long, cmd: ShapeCmd): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "add_shape", cmd) }

    suspend fun listAllAnnotations(docId: Long): List<CommentItem> =
        withContext(engineDispatcher) { NativePdfEngine.dispatchEmpty(docId, "list_all_annotations") }

    suspend fun updateAnnotationText(docId: Long, page: Int, index: Int, text: String): DocSummary =
        withContext(engineDispatcher) {
            NativePdfEngine.dispatch(docId, "update_annotation_text", AnnotationUpdateCmd(page, index, text))
        }

    suspend fun replyAnnotation(docId: Long, page: Int, index: Int, text: String): DocSummary =
        withContext(engineDispatcher) {
            NativePdfEngine.dispatch(docId, "reply_annotation", AnnotationUpdateCmd(page, index, text))
        }

    suspend fun setHideComments(docId: Long, hide: Boolean): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "set_hide_comments", HideCommentsCmd(hide)) }

    suspend fun applyRedactions(docId: Long): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatchEmpty(docId, "apply_redactions") }

    suspend fun clearRedactions(docId: Long): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatchEmpty(docId, "clear_redactions") }

    suspend fun flattenDocument(docId: Long, comments: Boolean, fields: Boolean): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "flatten_document", FlattenCmd(comments, fields)) }

    suspend fun sanitizeDocument(docId: Long): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatchEmpty(docId, "sanitize_document") }

    // Forms
    suspend fun listFormFields(docId: Long): List<FormFieldItem> =
        withContext(engineDispatcher) { NativePdfEngine.dispatchEmpty(docId, "list_form_fields") }

    suspend fun setFieldValue(docId: Long, cmd: SetFieldValueCmd): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "set_field_value", cmd) }

    suspend fun resetForm(docId: Long): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatchEmpty(docId, "reset_form") }

    // Security
    suspend fun getSecurity(docId: Long): SecurityInfo =
        withContext(engineDispatcher) { NativePdfEngine.dispatchEmpty(docId, "get_security") }

    suspend fun protectDocument(docId: Long, cmd: ProtectCmd): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "protect_document", cmd) }

    suspend fun removeProtection(docId: Long): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatchEmpty(docId, "remove_protection") }

    suspend fun unlockOwner(docId: Long, password: String): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "unlock_owner", UnlockCmd(password)) }

    // Watermark, Header/Footer & Organizer extras
    suspend fun addWatermark(docId: Long, cmd: WatermarkCmd): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "add_watermark", cmd) }

    suspend fun addHeaderFooter(docId: Long, cmd: HeaderFooterCmd): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "add_header_footer", cmd) }

    suspend fun removeMarks(docId: Long, kind: String): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "remove_marks", RemoveMarksCmd(kind)) }

    suspend fun duplicatePages(docId: Long, pages: List<Int>): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "duplicate_pages", PagesCmd(pages)) }

    suspend fun reversePages(docId: Long, pages: List<Int>): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "reverse_pages", PagesCmd(pages)) }

    suspend fun insertPagesFromPdf(docId: Long, name: String, pdfBytes: ByteArray, at: Int): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.insertPagesFromPdf(docId, name, pdfBytes, at) }

    suspend fun splitPdf(docId: Long, pagesPerPart: Int): List<ByteArray> =
        withContext(engineDispatcher) { NativePdfEngine.splitPdf(docId, pagesPerPart) }

    // Bookmarks, Links, Layers, Optimize & Export
    suspend fun addBookmark(docId: Long, title: String, page: Int): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "add_bookmark", BookmarkAddCmd(title, page)) }

    suspend fun renameBookmark(docId: Long, path: List<Int>, title: String): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "rename_bookmark", BookmarkRenameCmd(path, title)) }

    suspend fun deleteBookmark(docId: Long, path: List<Int>): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "delete_bookmark", BookmarkDeleteCmd(path)) }

    suspend fun listPageLinks(docId: Long, page: Int): List<PageLinkItem> =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "list_page_links", PageQueryCmd(page)) }

    suspend fun listLayers(docId: Long): List<LayerItem> =
        withContext(engineDispatcher) { NativePdfEngine.dispatchEmpty(docId, "list_layers") }

    suspend fun setLayerVisible(docId: Long, index: Int, visible: Boolean): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatch(docId, "set_layer_visible", LayerVisibleCmd(index, visible)) }

    suspend fun resetLayers(docId: Long): DocSummary =
        withContext(engineDispatcher) { NativePdfEngine.dispatchEmpty(docId, "reset_layers") }

    suspend fun optimizePdf(docId: Long): ByteArray =
        withContext(engineDispatcher) { NativePdfEngine.optimizePdf(docId) }

    suspend fun exportDocument(docId: Long, format: String, page: Int, dpi: Int = 150): ByteArray =
        withContext(engineDispatcher) { NativePdfEngine.exportDocument(docId, format, page, dpi) }

    fun clearCache() {
        bitmapCache.evictAll()
    }
}
