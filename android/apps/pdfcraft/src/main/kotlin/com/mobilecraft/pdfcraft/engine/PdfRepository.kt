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
        withContext(engineDispatcher) {
            NativePdfEngine.openBytes(name, bytes, password)
        }

    suspend fun getDocSummary(docId: Long): DocSummary =
        withContext(engineDispatcher) {
            NativePdfEngine.getDocSummary(docId)
        }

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

    suspend fun listAnnotations(docId: Long, page: Int): List<AnnotationMeta> =
        withContext(engineDispatcher) { NativePdfEngine.listAnnotations(docId, page) }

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

    fun clearCache() {
        bitmapCache.evictAll()
    }
}
