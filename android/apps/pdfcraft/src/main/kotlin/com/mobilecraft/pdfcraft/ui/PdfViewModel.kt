package com.mobilecraft.pdfcraft.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mobilecraft.kit.bridge.EngineException
import com.mobilecraft.kit.storage.RecentDocEntry
import com.mobilecraft.kit.storage.SafFileHelper
import com.mobilecraft.pdfcraft.engine.DocSummary
import com.mobilecraft.pdfcraft.engine.InkCommand
import com.mobilecraft.pdfcraft.engine.NoteCommand
import com.mobilecraft.pdfcraft.engine.PdfRepository
import com.mobilecraft.pdfcraft.engine.SearchHit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PdfScreen {
    Home,
    Reader,
    Organizer,
}

enum class AnnotateTool {
    Highlight,
    Ink,
    Note,
}

enum class AnnotateColor(val rgb: List<Double>, val argb: Long) {
    Yellow(listOf(1.0, 0.92, 0.12), 0xFFFFEB3B),
    Crimson(listOf(0.82, 0.08, 0.18), 0xFFD1142E),
    Blue(listOf(0.08, 0.42, 0.88), 0xFF146BE0),
    Green(listOf(0.14, 0.62, 0.34), 0xFF249E57),
    InkBlack(listOf(0.10, 0.10, 0.12), 0xFF1A1A1F),
}

data class PendingPassword(
    val name: String,
    val bytes: ByteArray,
    val uri: Uri?,
    val canWrite: Boolean,
    val wrongAttempt: Boolean,
)

data class PendingNoteTarget(
    val page: Int,
    val nx: Float,
    val ny: Float,
)

data class PdfUiState(
    val screen: PdfScreen = PdfScreen.Home,
    val isLoading: Boolean = false,
    val statusMessage: String? = null,
    val doc: DocSummary? = null,
    val docUri: Uri? = null,
    val canWriteUri: Boolean = false,
    val revision: Long = 0L,
    val recents: List<RecentDocEntry> = emptyList(),
    val currentPage: Int = 0,
    val jumpRequestId: Long = 0L,
    val jumpTargetPage: Int = 0,
    val pendingPassword: PendingPassword? = null,
    val searchOpen: Boolean = false,
    val searchQuery: String = "",
    val searchHits: List<SearchHit> = emptyList(),
    val activeHitIndex: Int = 0,
    val isSearching: Boolean = false,
    val annotateMode: Boolean = false,
    val annotateTool: AnnotateTool = AnnotateTool.Highlight,
    val annotateColor: AnnotateColor = AnnotateColor.Yellow,
    val pendingNote: PendingNoteTarget? = null,
    val outlineSheetOpen: Boolean = false,
    val pendingExtractBytes: ByteArray? = null,
    val shareIntent: Intent? = null,
)

class PdfViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = PdfRepository()
    private val saf = SafFileHelper(application)

    private val _state = MutableStateFlow(
        PdfUiState(recents = saf.loadRecents()),
    )
    val state: StateFlow<PdfUiState> = _state.asStateFlow()

    private var searchJob: Job? = null

    fun clearStatus() {
        _state.update { it.copy(statusMessage = null) }
    }

    fun consumeShareIntent() {
        _state.update { it.copy(shareIntent = null) }
    }

    fun openUri(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, statusMessage = null) }
            runCatching {
                saf.takePersistableReadWrite(uri)
                saf.readUri(uri)
            }.onSuccess { data ->
                openBytesInternal(
                    name = data.name,
                    bytes = data.bytes,
                    uri = data.uri,
                    canWrite = data.canWrite,
                    password = null,
                )
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isLoading = false,
                        statusMessage = err.message ?: "Unable to read file",
                    )
                }
            }
        }
    }

    fun submitPassword(password: String) {
        val pending = _state.value.pendingPassword ?: return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            openBytesInternal(
                name = pending.name,
                bytes = pending.bytes,
                uri = pending.uri,
                canWrite = pending.canWrite,
                password = password,
            )
        }
    }

    fun dismissPassword() {
        _state.update { it.copy(pendingPassword = null, isLoading = false) }
    }

    fun openSamplePdf() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, statusMessage = null) }
            runCatching {
                repository.createSamplePdf()
            }.onSuccess { bytes ->
                openBytesInternal(
                    name = "PdfCraft Sample.pdf",
                    bytes = bytes,
                    uri = null,
                    canWrite = false,
                    password = null,
                )
            }.onFailure { err ->
                _state.update { it.copy(isLoading = false, statusMessage = err.message) }
            }
        }
    }

    fun createBlankPdf() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, statusMessage = null) }
            runCatching {
                repository.createBlankPdf(1)
            }.onSuccess { bytes ->
                openBytesInternal(
                    name = "Untitled.pdf",
                    bytes = bytes,
                    uri = null,
                    canWrite = false,
                    password = null,
                )
            }.onFailure { err ->
                _state.update { it.copy(isLoading = false, statusMessage = err.message) }
            }
        }
    }

    fun createFromImageUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, statusMessage = null) }
            runCatching {
                val images = uris.map { uri ->
                    val data = saf.readUri(uri)
                    data.name to data.bytes
                }
                repository.createFromImages(images)
            }.onSuccess { bytes ->
                openBytesInternal(
                    name = "Images.pdf",
                    bytes = bytes,
                    uri = null,
                    canWrite = false,
                    password = null,
                )
            }.onFailure { err ->
                _state.update { it.copy(isLoading = false, statusMessage = err.message ?: "Image conversion failed") }
            }
        }
    }

    fun combinePdfUris(uris: List<Uri>) {
        if (uris.size < 2) {
            if (uris.size == 1) openUri(uris.first())
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, statusMessage = null) }
            runCatching {
                val sources = uris.map { uri ->
                    val data = saf.readUri(uri)
                    data.name to data.bytes
                }
                repository.combinePdfs(sources)
            }.onSuccess { bytes ->
                openBytesInternal(
                    name = "Combined.pdf",
                    bytes = bytes,
                    uri = null,
                    canWrite = false,
                    password = null,
                )
            }.onFailure { err ->
                _state.update { it.copy(isLoading = false, statusMessage = err.message ?: "Combine failed") }
            }
        }
    }

    private suspend fun openBytesInternal(
        name: String,
        bytes: ByteArray,
        uri: Uri?,
        canWrite: Boolean,
        password: String?,
    ) {
        val oldDocId = _state.value.doc?.docId
        runCatching {
            repository.openBytes(name, bytes, password)
        }.onSuccess { summary ->
            if (oldDocId != null) {
                repository.close(oldDocId)
            }
            if (uri != null) {
                saf.recordRecent(uri, summary.name)
            }
            _state.update {
                it.copy(
                    screen = PdfScreen.Reader,
                    isLoading = false,
                    doc = summary,
                    docUri = uri,
                    canWriteUri = canWrite,
                    revision = it.revision + 1L,
                    recents = saf.loadRecents(),
                    currentPage = 0,
                    jumpRequestId = it.jumpRequestId + 1L,
                    jumpTargetPage = 0,
                    pendingPassword = null,
                    searchOpen = false,
                    searchQuery = "",
                    searchHits = emptyList(),
                    activeHitIndex = 0,
                    annotateMode = false,
                    outlineSheetOpen = false,
                )
            }
        }.onFailure { err ->
            if (err is EngineException && (err.code == "NEEDS_PASSWORD" || err.code == "WRONG_PASSWORD")) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        pendingPassword = PendingPassword(
                            name = name,
                            bytes = bytes,
                            uri = uri,
                            canWrite = canWrite,
                            wrongAttempt = err.code == "WRONG_PASSWORD",
                        ),
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        isLoading = false,
                        pendingPassword = null,
                        statusMessage = err.message ?: "Unable to open PDF",
                    )
                }
            }
        }
    }

    fun closeDocument() {
        val docId = _state.value.doc?.docId
        viewModelScope.launch {
            if (docId != null) {
                repository.close(docId)
            }
            repository.clearCache()
            _state.update {
                it.copy(
                    screen = PdfScreen.Home,
                    doc = null,
                    docUri = null,
                    canWriteUri = false,
                    searchOpen = false,
                    searchQuery = "",
                    searchHits = emptyList(),
                    annotateMode = false,
                    outlineSheetOpen = false,
                )
            }
        }
    }

    fun openOrganizer() {
        _state.update { it.copy(screen = PdfScreen.Organizer, annotateMode = false, searchOpen = false) }
    }

    fun closeOrganizer() {
        _state.update { it.copy(screen = PdfScreen.Reader) }
    }

    fun removeRecent(uriString: String) {
        saf.removeRecent(uriString)
        _state.update { it.copy(recents = saf.loadRecents()) }
    }

    suspend fun loadPageBitmap(
        page: Int,
        maxWidthPx: Int,
        maxHeightPx: Int,
        preview: Boolean,
    ): Bitmap? {
        val current = _state.value
        val doc = current.doc ?: return null
        return runCatching {
            repository.renderPage(
                docId = doc.docId,
                revision = current.revision,
                page = page,
                maxWidthPx = maxWidthPx,
                maxHeightPx = maxHeightPx,
                preview = preview,
            )
        }.getOrNull()
    }

    fun onCurrentPageChanged(page: Int) {
        if (_state.value.currentPage != page) {
            _state.update { it.copy(currentPage = page) }
        }
    }

    fun jumpToPage(page: Int) {
        val count = _state.value.doc?.pageCount ?: return
        val clamped = page.coerceIn(0, (count - 1).coerceAtLeast(0))
        _state.update {
            it.copy(
                currentPage = clamped,
                jumpTargetPage = clamped,
                jumpRequestId = it.jumpRequestId + 1L,
            )
        }
    }

    fun toggleSearch(open: Boolean) {
        _state.update {
            if (open) {
                it.copy(searchOpen = true, annotateMode = false)
            } else {
                searchJob?.cancel()
                it.copy(searchOpen = false, searchQuery = "", searchHits = emptyList(), activeHitIndex = 0, isSearching = false)
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
        val docId = _state.value.doc?.docId ?: return
        searchJob?.cancel()
        if (query.isBlank()) {
            _state.update { it.copy(searchHits = emptyList(), activeHitIndex = 0, isSearching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            _state.update { it.copy(isSearching = true) }
            delay(150)
            try {
                val hits = repository.searchText(docId, query)
                _state.update { st ->
                    val targetPage = hits.firstOrNull()?.page
                    if (targetPage != null) {
                        st.copy(
                            isSearching = false,
                            searchHits = hits,
                            activeHitIndex = 0,
                            currentPage = targetPage,
                            jumpTargetPage = targetPage,
                            jumpRequestId = st.jumpRequestId + 1L,
                        )
                    } else {
                        st.copy(isSearching = false, searchHits = emptyList(), activeHitIndex = 0)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                _state.update { it.copy(isSearching = false, statusMessage = err.message) }
            }
        }
    }

    fun stepSearchHit(delta: Int) {
        val hits = _state.value.searchHits
        if (hits.isEmpty()) return
        val next = (_state.value.activeHitIndex + delta).mod(hits.size)
        val page = hits[next].page
        _state.update {
            it.copy(
                activeHitIndex = next,
                currentPage = page,
                jumpTargetPage = page,
                jumpRequestId = it.jumpRequestId + 1L,
            )
        }
    }

    fun toggleOutlineSheet(open: Boolean) {
        _state.update { it.copy(outlineSheetOpen = open) }
    }

    fun setAnnotateMode(enabled: Boolean) {
        _state.update {
            it.copy(
                annotateMode = enabled,
                searchOpen = if (enabled) false else it.searchOpen,
            )
        }
    }

    fun selectAnnotateTool(tool: AnnotateTool) {
        _state.update { it.copy(annotateTool = tool) }
    }

    fun selectAnnotateColor(color: AnnotateColor) {
        _state.update { it.copy(annotateColor = color) }
    }

    fun commitStroke(page: Int, pointsNormalized: List<Pair<Float, Float>>) {
        val docId = _state.value.doc?.docId ?: return
        if (pointsNormalized.size < 2) return
        val tool = _state.value.annotateTool
        val color = _state.value.annotateColor
        val stroke = pointsNormalized.map { (x, y) -> listOf(x.toDouble(), y.toDouble()) }
        val command = InkCommand(
            page = page,
            strokes = listOf(stroke),
            color = color.rgb,
            widthPt = if (tool == AnnotateTool.Highlight) 14.0 else 2.5,
            highlight = tool == AnnotateTool.Highlight,
        )
        runDocumentEdit { repository.addInk(docId, command) }
    }

    fun requestNoteAt(page: Int, nx: Float, ny: Float) {
        _state.update { it.copy(pendingNote = PendingNoteTarget(page, nx, ny)) }
    }

    fun dismissNoteDialog() {
        _state.update { it.copy(pendingNote = null) }
    }

    fun submitNote(text: String) {
        val target = _state.value.pendingNote ?: return
        val docId = _state.value.doc?.docId ?: return
        val trimmed = text.trim()
        _state.update { it.copy(pendingNote = null) }
        if (trimmed.isEmpty()) return
        val cmd = NoteCommand(
            page = target.page,
            x = target.nx.toDouble(),
            y = target.ny.toDouble(),
            text = trimmed,
            color = _state.value.annotateColor.rgb,
        )
        runDocumentEdit { repository.addNote(docId, cmd) }
    }

    fun rotatePages(pages: List<Int>, degrees: Int = 90) {
        val docId = _state.value.doc?.docId ?: return
        if (pages.isEmpty()) return
        runDocumentEdit { repository.rotatePages(docId, pages.toIntArray(), degrees) }
    }

    fun deletePages(pages: List<Int>) {
        val docId = _state.value.doc?.docId ?: return
        if (pages.isEmpty()) return
        runDocumentEdit { repository.deletePages(docId, pages.toIntArray()) }
    }

    fun movePage(from: Int, to: Int) {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit { repository.movePage(docId, from, to) }
    }

    fun insertBlankPage(at: Int) {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit { repository.insertBlankPage(docId, at) }
    }

    fun toggleDarkReading() {
        val doc = _state.value.doc ?: return
        runDocumentEdit { repository.setDarkReading(doc.docId, !doc.darkReading) }
    }

    fun undo() {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit { repository.undo(docId) }
    }

    fun redo() {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit { repository.redo(docId) }
    }

    private fun runDocumentEdit(block: suspend () -> DocSummary) {
        viewModelScope.launch {
            runCatching {
                block()
            }.onSuccess { updated ->
                _state.update { st ->
                    val clampedPage = st.currentPage.coerceIn(0, (updated.pageCount - 1).coerceAtLeast(0))
                    st.copy(
                        doc = updated,
                        revision = st.revision + 1L,
                        currentPage = clampedPage,
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(statusMessage = err.message ?: "Edit failed") }
            }
        }
    }

    fun saveInPlace() {
        val st = _state.value
        val doc = st.doc ?: return
        val uri = st.docUri ?: return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            try {
                val bytes = repository.saveBytes(doc.docId)
                saf.writeUri(uri, bytes)
                val refreshed = repository.getDocSummary(doc.docId)
                _state.update { cur ->
                    cur.copy(
                        isLoading = false,
                        doc = refreshed,
                        revision = cur.revision + 1L,
                        statusMessage = "Saved",
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                _state.update { it.copy(isLoading = false, statusMessage = err.message ?: "Save failed") }
            }
        }
    }

    fun saveAsToUri(destUri: Uri) {
        val doc = _state.value.doc ?: return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            runCatching {
                val bytes = repository.saveBytes(doc.docId)
                saf.takePersistableReadWrite(destUri)
                saf.writeUri(destUri, bytes)
                val savedData = saf.readUri(destUri)
                saf.recordRecent(destUri, savedData.name)
                savedData
            }.onSuccess { saved ->
                _state.update { cur ->
                    cur.copy(
                        isLoading = false,
                        docUri = destUri,
                        canWriteUri = true,
                        doc = cur.doc?.copy(name = saved.name, dirty = false),
                        recents = saf.loadRecents(),
                        statusMessage = "Saved ${saved.name}",
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(isLoading = false, statusMessage = err.message ?: "Save failed") }
            }
        }
    }

    fun prepareExtractPages(pages: List<Int>, onReady: () -> Unit) {
        val docId = _state.value.doc?.docId ?: return
        if (pages.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                repository.extractPages(docId, pages.sorted().toIntArray())
            }.onSuccess { bytes ->
                _state.update { it.copy(pendingExtractBytes = bytes) }
                onReady()
            }.onFailure { err ->
                _state.update { it.copy(statusMessage = err.message ?: "Extract failed") }
            }
        }
    }

    fun writePendingExtract(destUri: Uri) {
        val bytes = _state.value.pendingExtractBytes ?: return
        _state.update { it.copy(pendingExtractBytes = null) }
        viewModelScope.launch {
            runCatching {
                saf.writeUri(destUri, bytes)
            }.onSuccess {
                _state.update { it.copy(statusMessage = "Extracted pages saved") }
            }.onFailure { err ->
                _state.update { it.copy(statusMessage = err.message ?: "Unable to write extracted PDF") }
            }
        }
    }

    fun shareCurrentDocument(authority: String) {
        val doc = _state.value.doc ?: return
        viewModelScope.launch {
            runCatching {
                val bytes = repository.saveBytes(doc.docId)
                saf.sharePdfIntent(authority, doc.name, bytes)
            }.onSuccess { intent ->
                _state.update { it.copy(shareIntent = intent) }
            }.onFailure { err ->
                _state.update { it.copy(statusMessage = err.message ?: "Share failed") }
            }
        }
    }

    fun copyCurrentPageText() {
        val doc = _state.value.doc ?: return
        val page = _state.value.currentPage
        viewModelScope.launch {
            runCatching {
                repository.extractPageText(doc.docId, page)
            }.onSuccess { text ->
                if (text.isBlank()) {
                    _state.update { it.copy(statusMessage = "No selectable text on page ${page + 1}") }
                } else {
                    val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("PDF Page Text", text))
                    _state.update { it.copy(statusMessage = "Copied page ${page + 1} text") }
                }
            }.onFailure { err ->
                _state.update { it.copy(statusMessage = err.message) }
            }
        }
    }

    override fun onCleared() {
        val docId = _state.value.doc?.docId
        if (docId != null) {
            viewModelScope.launch { repository.close(docId) }
        }
        repository.clearCache()
    }
}
