package com.mobilecraft.pdfcraft.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mobilecraft.kit.bridge.EngineException
import com.mobilecraft.kit.storage.RecentDocEntry
import com.mobilecraft.kit.storage.SafFileHelper
import com.mobilecraft.pdfcraft.engine.BookmarkAddCmd
import com.mobilecraft.pdfcraft.engine.BookmarkDeleteCmd
import com.mobilecraft.pdfcraft.engine.BookmarkRenameCmd
import com.mobilecraft.pdfcraft.engine.CommentItem
import com.mobilecraft.pdfcraft.engine.DigitalSignCmd
import com.mobilecraft.pdfcraft.engine.DocSummary
import com.mobilecraft.pdfcraft.engine.DrawnSignatureCmd
import com.mobilecraft.pdfcraft.engine.FillMarkCmd
import com.mobilecraft.pdfcraft.engine.FormFieldItem
import com.mobilecraft.pdfcraft.engine.HeaderFooterCmd
import com.mobilecraft.pdfcraft.engine.InkCommand
import com.mobilecraft.pdfcraft.engine.LayerItem
import com.mobilecraft.pdfcraft.engine.NoteCommand
import com.mobilecraft.pdfcraft.engine.PageLinkItem
import com.mobilecraft.pdfcraft.engine.PdfPrintAdapter
import com.mobilecraft.pdfcraft.engine.PdfRepository
import com.mobilecraft.pdfcraft.engine.ProtectCmd
import com.mobilecraft.pdfcraft.engine.SavedDigitalIdEntry
import com.mobilecraft.pdfcraft.engine.SavedSignatureEntry
import com.mobilecraft.pdfcraft.engine.SavedSignatureStore
import com.mobilecraft.pdfcraft.engine.SearchHit
import com.mobilecraft.pdfcraft.engine.SecurityInfo
import com.mobilecraft.pdfcraft.engine.SetFieldValueCmd
import com.mobilecraft.pdfcraft.engine.ShapeCmd
import com.mobilecraft.pdfcraft.engine.SignatureItem
import com.mobilecraft.pdfcraft.engine.StampCmd
import com.mobilecraft.pdfcraft.engine.TypedSignatureCmd
import com.mobilecraft.pdfcraft.engine.TypewriterCmd
import com.mobilecraft.pdfcraft.engine.WatermarkCmd
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class PdfScreen {
    Home,
    Reader,
    Organizer,
}

enum class AnnotateTool(val label: String) {
    Highlight("Highlight"),
    Ink("Pen"),
    Note("Note"),
    TextBox("Text Box"),
    Rect("Rect"),
    Oval("Oval"),
    Arrow("Arrow"),
    Line("Line"),
    StrikeOut("Strike"),
    Underline("Underline"),
    Redact("Redact");

    val isFreehand: Boolean get() = this == Highlight || this == Ink
    val isTap: Boolean get() = this == Note
    val isBoxOrLine: Boolean get() = !isFreehand && !isTap
}

enum class FillSignTool(val label: String) {
    Signature("Signature"),
    DigitalSign("Digital ID"),
    Typewriter("Text"),
    Check("✓"),
    Cross("✕"),
    Dot("●"),
    Line("─"),
    Stamp("Stamp");
}

enum class AnnotateColor(val rgb: List<Double>, val argb: Long) {
    Yellow(listOf(1.0, 0.92, 0.12), 0xFFFFEB3B),
    Crimson(listOf(0.82, 0.08, 0.18), 0xFFD1142E),
    Blue(listOf(0.08, 0.42, 0.88), 0xFF146BE0),
    Green(listOf(0.14, 0.62, 0.34), 0xFF249E57),
    InkBlack(listOf(0.10, 0.10, 0.12), 0xFF1A1A1F),
}

enum class StampPreset(val engineName: String, val display: String, val group: String) {
    Approved("Approved", "APPROVED", "Business"),
    Confidential("Confidential", "CONFIDENTIAL", "Business"),
    Draft("Draft", "DRAFT", "Business"),
    Final("Final", "FINAL", "Business"),
    Void("PCVoid", "VOID", "Business"),
    SignHere("PCSignHere", "SIGN HERE", "Sign Here"),
    InitialHere("PCInitialHere", "INITIAL HERE", "Sign Here"),
    Accepted("PCAccepted", "ACCEPTED", "Sign Here"),
    Rejected("PCRejected", "REJECTED", "Sign Here"),
    DynApproved("PCDynApproved", "APPROVED (Date)", "Dynamic"),
    DynReviewed("PCDynReviewed", "REVIEWED (Date)", "Dynamic"),
    DynReceived("PCDynReceived", "RECEIVED (Date)", "Dynamic"),
}

data class PendingPassword(
    val name: String,
    val bytes: ByteArray,
    val uri: Uri?,
    val canWrite: Boolean,
    val wrongAttempt: Boolean,
)

sealed interface TextPromptMode {
    data object Note : TextPromptMode
    data object Typewriter : TextPromptMode
    data class TextBox(val rectNormalized: List<Double>) : TextPromptMode
    data class RedactOverlay(val rectNormalized: List<Double>) : TextPromptMode
}

data class PendingTextPrompt(
    val page: Int,
    val nx: Float,
    val ny: Float,
    val mode: TextPromptMode,
)

data class PendingDigitalSign(
    val preselectedField: String? = null,
    val page: Int = 0,
    val rectNormalized: List<Double>? = null,
)

data class PendingExportFile(
    val suggestedName: String,
    val mimeType: String,
    val bytes: ByteArray,
)

data class OptimizePreview(
    val originalBytes: Long,
    val optimizedBytes: ByteArray,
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
    val fillSignMode: Boolean = false,
    val fillSignTool: FillSignTool = FillSignTool.Signature,
    val selectedStamp: StampPreset = StampPreset.Approved,
    val savedSignatures: List<SavedSignatureEntry> = emptyList(),
    val activeSignatureId: String? = null,
    val savedDigitalIds: List<SavedDigitalIdEntry> = emptyList(),
    val pendingTextPrompt: PendingTextPrompt? = null,
    val inspectorOpen: Boolean = false,
    val toolsSheetOpen: Boolean = false,
    val signatureManagerOpen: Boolean = false,
    val stampPickerOpen: Boolean = false,
    val formsSheetOpen: Boolean = false,
    val securityDialogOpen: Boolean = false,
    val watermarkDialogOpen: Boolean = false,
    val headerFooterDialogOpen: Boolean = false,
    val exportSheetOpen: Boolean = false,
    val pendingDigitalSign: PendingDigitalSign? = null,
    val pendingExportFile: PendingExportFile? = null,
    val optimizePreview: OptimizePreview? = null,
    val comments: List<CommentItem> = emptyList(),
    val formFields: List<FormFieldItem> = emptyList(),
    val signatures: List<SignatureItem> = emptyList(),
    val layers: List<LayerItem> = emptyList(),
    val securityInfo: SecurityInfo? = null,
    val pageLinks: Map<Int, List<PageLinkItem>> = emptyMap(),
    val shareIntent: Intent? = null,
)

class PdfViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = PdfRepository()
    private val saf = SafFileHelper(application)
    private val signatureStore = SavedSignatureStore(application)

    private val _state = MutableStateFlow(
        PdfUiState(
            recents = saf.loadRecents(),
            savedSignatures = signatureStore.loadSignatures(),
            activeSignatureId = signatureStore.loadSignatures().firstOrNull()?.id,
            savedDigitalIds = signatureStore.loadDigitalIds(),
        ),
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
                    name = "MobileCraft Sample.pdf",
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
                val images = withContext(Dispatchers.IO) {
                    uris.map { uri ->
                        val data = saf.readUri(uri)
                        data.name to data.bytes
                    }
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
                val sources = withContext(Dispatchers.IO) {
                    uris.map { uri ->
                        val data = saf.readUri(uri)
                        data.name to data.bytes
                    }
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
                    fillSignMode = false,
                    inspectorOpen = false,
                    toolsSheetOpen = false,
                    signatureManagerOpen = false,
                    formsSheetOpen = false,
                    securityDialogOpen = false,
                    watermarkDialogOpen = false,
                    headerFooterDialogOpen = false,
                    exportSheetOpen = false,
                    pendingDigitalSign = null,
                    pageLinks = emptyMap(),
                )
            }
            loadPageLinksFor(summary.docId, 0)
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
                    fillSignMode = false,
                    inspectorOpen = false,
                    toolsSheetOpen = false,
                    formsSheetOpen = false,
                    pendingDigitalSign = null,
                    comments = emptyList(),
                    formFields = emptyList(),
                    signatures = emptyList(),
                    layers = emptyList(),
                    securityInfo = null,
                    pageLinks = emptyMap(),
                )
            }
        }
    }

    fun openOrganizer() {
        _state.update {
            it.copy(
                screen = PdfScreen.Organizer,
                annotateMode = false,
                fillSignMode = false,
                searchOpen = false,
            )
        }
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
        val docId = _state.value.doc?.docId ?: return
        loadPageLinksFor(docId, page)
    }

    private fun loadPageLinksFor(docId: Long, page: Int) {
        if (_state.value.pageLinks.containsKey(page)) return
        viewModelScope.launch {
            runCatching {
                repository.listPageLinks(docId, page)
            }.onSuccess { links ->
                _state.update { st ->
                    if (st.doc?.docId == docId) {
                        st.copy(pageLinks = st.pageLinks + (page to links))
                    } else {
                        st
                    }
                }
            }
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
                it.copy(searchOpen = true, annotateMode = false, fillSignMode = false)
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

    // ── Inspector / Tools Toggles ──

    fun toggleInspector(open: Boolean) {
        _state.update { it.copy(inspectorOpen = open) }
        if (open) refreshInspectorData()
    }

    fun toggleToolsSheet(open: Boolean) {
        _state.update { it.copy(toolsSheetOpen = open) }
    }

    fun refreshInspectorData() {
        val docId = _state.value.doc?.docId ?: return
        viewModelScope.launch {
            runCatching {
                val comments = repository.listAllAnnotations(docId)
                val sigs = repository.listSignatures(docId)
                val layers = repository.listLayers(docId)
                val sec = repository.getSecurity(docId)
                Triple(comments, sigs, Pair(layers, sec))
            }.onSuccess { (comments, sigs, pair) ->
                _state.update {
                    it.copy(
                        comments = comments,
                        signatures = sigs,
                        layers = pair.first,
                        securityInfo = pair.second,
                    )
                }
            }
        }
    }

    // ── Annotate & Redact ──

    fun setAnnotateMode(enabled: Boolean) {
        _state.update {
            it.copy(
                annotateMode = enabled,
                fillSignMode = if (enabled) false else it.fillSignMode,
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

    fun commitShapeBox(page: Int, rectNormalized: List<Double>) {
        val docId = _state.value.doc?.docId ?: return
        val tool = _state.value.annotateTool
        when (tool) {
            AnnotateTool.TextBox -> {
                _state.update {
                    it.copy(
                        pendingTextPrompt = PendingTextPrompt(
                            page = page,
                            nx = rectNormalized[0].toFloat(),
                            ny = rectNormalized[1].toFloat(),
                            mode = TextPromptMode.TextBox(rectNormalized),
                        ),
                    )
                }
            }
            AnnotateTool.Redact -> {
                val cmd = ShapeCmd(
                    page = page,
                    kind = "redact",
                    rect = rectNormalized,
                    color = listOf(0.0, 0.0, 0.0),
                    overlay = "REDACTED",
                )
                runDocumentEdit { repository.addShape(docId, cmd) }
            }
            else -> {
                val kind = when (tool) {
                    AnnotateTool.Rect -> "rect"
                    AnnotateTool.Oval -> "oval"
                    AnnotateTool.Arrow -> "arrow"
                    AnnotateTool.Line -> "line"
                    AnnotateTool.StrikeOut -> "strikeout"
                    AnnotateTool.Underline -> "underline"
                    else -> return
                }
                val cmd = ShapeCmd(
                    page = page,
                    kind = kind,
                    rect = rectNormalized,
                    color = _state.value.annotateColor.rgb,
                    widthPt = 2.0,
                )
                runDocumentEdit { repository.addShape(docId, cmd) }
            }
        }
    }

    fun requestNoteAt(page: Int, nx: Float, ny: Float) {
        _state.update {
            it.copy(pendingTextPrompt = PendingTextPrompt(page, nx, ny, TextPromptMode.Note))
        }
    }

    fun dismissTextPrompt() {
        _state.update { it.copy(pendingTextPrompt = null) }
    }

    fun submitTextPrompt(text: String) {
        val prompt = _state.value.pendingTextPrompt ?: return
        val docId = _state.value.doc?.docId ?: return
        val trimmed = text.trim()
        _state.update { it.copy(pendingTextPrompt = null) }
        if (trimmed.isEmpty()) return

        when (val mode = prompt.mode) {
            is TextPromptMode.Note -> {
                val cmd = NoteCommand(
                    page = prompt.page,
                    x = prompt.nx.toDouble(),
                    y = prompt.ny.toDouble(),
                    text = trimmed,
                    color = _state.value.annotateColor.rgb,
                )
                runDocumentEdit { repository.addNote(docId, cmd) }
            }
            is TextPromptMode.Typewriter -> {
                val cmd = TypewriterCmd(
                    page = prompt.page,
                    nx = prompt.nx.toDouble(),
                    ny = prompt.ny.toDouble(),
                    text = trimmed,
                    fontSize = 12.0,
                    color = _state.value.annotateColor.rgb,
                )
                runDocumentEdit { repository.addTypewriter(docId, cmd) }
            }
            is TextPromptMode.TextBox -> {
                val cmd = ShapeCmd(
                    page = prompt.page,
                    kind = "textbox",
                    rect = mode.rectNormalized,
                    color = _state.value.annotateColor.rgb,
                    widthPt = 1.5,
                    text = trimmed,
                )
                runDocumentEdit { repository.addShape(docId, cmd) }
            }
            is TextPromptMode.RedactOverlay -> {
                val cmd = ShapeCmd(
                    page = prompt.page,
                    kind = "redact",
                    rect = mode.rectNormalized,
                    color = listOf(0.0, 0.0, 0.0),
                    overlay = trimmed,
                )
                runDocumentEdit { repository.addShape(docId, cmd) }
            }
        }
    }

    fun deleteComment(page: Int, index: Int) {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit(onDone = { refreshInspectorData() }) {
            repository.deleteAnnotation(docId, page, index)
        }
    }

    fun updateCommentText(page: Int, index: Int, text: String) {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit(onDone = { refreshInspectorData() }) {
            repository.updateAnnotationText(docId, page, index, text)
        }
    }

    fun replyComment(page: Int, index: Int, text: String) {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit(onDone = { refreshInspectorData() }) {
            repository.replyAnnotation(docId, page, index, text)
        }
    }

    fun setHideComments(hide: Boolean) {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit { repository.setHideComments(docId, hide) }
    }

    fun applyRedactions() {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit(statusMsg = "Redactions permanently applied") { repository.applyRedactions(docId) }
    }

    fun clearRedactions() {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit { repository.clearRedactions(docId) }
    }

    fun flattenDocument(comments: Boolean, fields: Boolean) {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit(statusMsg = "Flattened") { repository.flattenDocument(docId, comments, fields) }
    }

    fun sanitizeDocument() {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit(statusMsg = "Hidden data sanitized") { repository.sanitizeDocument(docId) }
    }

    // ── Fill & Sign + Digital Signatures ──

    fun setFillSignMode(enabled: Boolean) {
        _state.update { st ->
            val needPicker = enabled && st.fillSignTool == FillSignTool.Signature && st.savedSignatures.isEmpty()
            st.copy(
                fillSignMode = enabled,
                annotateMode = if (enabled) false else st.annotateMode,
                searchOpen = if (enabled) false else st.searchOpen,
                signatureManagerOpen = needPicker || st.signatureManagerOpen,
            )
        }
    }

    fun selectFillSignTool(tool: FillSignTool) {
        _state.update { it.copy(fillSignTool = tool) }
        when (tool) {
            FillSignTool.Signature -> {
                if (_state.value.savedSignatures.isEmpty()) {
                    _state.update { it.copy(signatureManagerOpen = true) }
                }
            }
            FillSignTool.Stamp -> _state.update { it.copy(stampPickerOpen = true) }
            FillSignTool.DigitalSign -> Unit
            else -> Unit
        }
    }

    fun toggleSignatureManager(open: Boolean) {
        _state.update { it.copy(signatureManagerOpen = open) }
    }

    fun toggleStampPicker(open: Boolean) {
        _state.update { it.copy(stampPickerOpen = open) }
    }

    fun selectStampPreset(stamp: StampPreset) {
        _state.update { it.copy(selectedStamp = stamp, fillSignTool = FillSignTool.Stamp, stampPickerOpen = false) }
    }

    fun selectActiveSignature(id: String) {
        _state.update { it.copy(activeSignatureId = id, fillSignTool = FillSignTool.Signature, signatureManagerOpen = false) }
    }

    fun saveDrawnSignature(label: String, strokes: List<List<List<Double>>>, colorArgb: Long) {
        if (strokes.isEmpty()) return
        val entry = signatureStore.saveDrawnSignature(label, strokes, colorArgb)
        val all = signatureStore.loadSignatures()
        _state.update {
            it.copy(
                savedSignatures = all,
                activeSignatureId = entry.id,
                fillSignTool = FillSignTool.Signature,
                signatureManagerOpen = false,
            )
        }
    }

    fun saveTypedSignature(text: String, colorArgb: Long) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val entry = signatureStore.saveTypedSignature(clean, colorArgb)
        val all = signatureStore.loadSignatures()
        _state.update {
            it.copy(
                savedSignatures = all,
                activeSignatureId = entry.id,
                fillSignTool = FillSignTool.Signature,
                signatureManagerOpen = false,
            )
        }
    }

    fun importSignatureImageUri(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { saf.readUri(uri) }
            }.onSuccess { data ->
                val entry = signatureStore.saveImageSignature(data.name.substringBeforeLast('.'), data.bytes)
                val all = signatureStore.loadSignatures()
                _state.update {
                    it.copy(
                        savedSignatures = all,
                        activeSignatureId = entry.id,
                        fillSignTool = FillSignTool.Signature,
                        signatureManagerOpen = false,
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(statusMessage = err.message ?: "Unable to read image") }
            }
        }
    }

    fun deleteSavedSignature(id: String) {
        signatureStore.deleteSignature(id)
        val all = signatureStore.loadSignatures()
        _state.update { st ->
            st.copy(
                savedSignatures = all,
                activeSignatureId = if (st.activeSignatureId == id) all.firstOrNull()?.id else st.activeSignatureId,
            )
        }
    }

    fun onFillSignPageTap(page: Int, nx: Float, ny: Float) {
        val st = _state.value
        val doc = st.doc ?: return
        val pageMeta = doc.pages.getOrNull(page) ?: return
        when (st.fillSignTool) {
            FillSignTool.Signature -> {
                val active = st.savedSignatures.firstOrNull { it.id == st.activeSignatureId }
                if (active == null) {
                    _state.update { it.copy(signatureManagerOpen = true) }
                    return
                }
                when (active.kind) {
                    "drawn" -> {
                        val halfW = (75f / pageMeta.width.coerceAtLeast(100f)).toDouble().coerceIn(0.06, 0.25)
                        val halfH = (26f / pageMeta.height.coerceAtLeast(100f)).toDouble().coerceIn(0.03, 0.14)
                        val rect = listOf(
                            (nx - halfW).coerceIn(0.0, 0.92),
                            (ny - halfH).coerceIn(0.0, 0.92),
                            (nx + halfW).coerceIn(0.08, 1.0),
                            (ny + halfH).coerceIn(0.08, 1.0),
                        )
                        val rgb = argbToRgb(active.colorArgb)
                        runDocumentEdit {
                            repository.addDrawnSignature(
                                doc.docId,
                                DrawnSignatureCmd(page, rect, active.strokes, rgb),
                            )
                        }
                    }
                    "typed" -> {
                        val rgb = argbToRgb(active.colorArgb)
                        runDocumentEdit {
                            repository.addTypedSignature(
                                doc.docId,
                                TypedSignatureCmd(page, nx.toDouble(), ny.toDouble(), active.typedText, 28.0, rgb),
                            )
                        }
                    }
                    "image" -> {
                        val bytes = signatureStore.readSignatureImageBytes(active) ?: run {
                            _state.update { it.copy(statusMessage = "Signature image missing") }
                            return
                        }
                        runDocumentEdit { repository.addImageSignature(doc.docId, page, nx.toDouble(), ny.toDouble(), bytes) }
                    }
                }
            }
            FillSignTool.DigitalSign -> {
                val halfW = (85f / pageMeta.width.coerceAtLeast(100f)).toDouble().coerceIn(0.08, 0.28)
                val halfH = (32f / pageMeta.height.coerceAtLeast(100f)).toDouble().coerceIn(0.04, 0.16)
                val rect = listOf(
                    (nx - halfW).coerceIn(0.0, 0.90),
                    (ny - halfH).coerceIn(0.0, 0.90),
                    (nx + halfW).coerceIn(0.10, 1.0),
                    (ny + halfH).coerceIn(0.10, 1.0),
                )
                openDigitalSignDialog(page = page, rectNormalized = rect)
            }
            FillSignTool.Typewriter -> {
                _state.update {
                    it.copy(pendingTextPrompt = PendingTextPrompt(page, nx, ny, TextPromptMode.Typewriter))
                }
            }
            FillSignTool.Check, FillSignTool.Cross, FillSignTool.Dot, FillSignTool.Line -> {
                val mark = when (st.fillSignTool) {
                    FillSignTool.Check -> "check"
                    FillSignTool.Cross -> "cross"
                    FillSignTool.Dot -> "dot"
                    FillSignTool.Line -> "line"
                    else -> "check"
                }
                val color = if (st.annotateColor == AnnotateColor.Yellow) AnnotateColor.InkBlack else st.annotateColor
                runDocumentEdit {
                    repository.addFillMark(doc.docId, FillMarkCmd(page, nx.toDouble(), ny.toDouble(), mark, color.rgb))
                }
            }
            FillSignTool.Stamp -> {
                runDocumentEdit {
                    repository.addStamp(doc.docId, StampCmd(page, nx.toDouble(), ny.toDouble(), st.selectedStamp.engineName))
                }
            }
        }
    }

    fun onFillSignBoxDrag(page: Int, rectNormalized: List<Double>) {
        val st = _state.value
        val docId = st.doc?.docId ?: return
        if (st.fillSignTool == FillSignTool.DigitalSign) {
            openDigitalSignDialog(page = page, rectNormalized = rectNormalized)
            return
        }
        val active = st.savedSignatures.firstOrNull { it.id == st.activeSignatureId } ?: return
        if (active.kind == "drawn") {
            runDocumentEdit {
                repository.addDrawnSignature(
                    docId,
                    DrawnSignatureCmd(page, rectNormalized, active.strokes, argbToRgb(active.colorArgb)),
                )
            }
        }
    }

    fun flattenFillSign() {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit(statusMsg = "Signatures & marks flattened into page") { repository.flattenFillSign(docId) }
    }

    fun openDigitalSignDialog(preselectedField: String? = null, page: Int = _state.value.currentPage, rectNormalized: List<Double>? = null) {
        val docId = _state.value.doc?.docId
        if (docId != null) {
            refreshInspectorData()
        }
        val defaultRect = rectNormalized ?: if (preselectedField == null) {
            listOf(0.12, 0.72, 0.48, 0.84)
        } else {
            null
        }
        _state.update {
            it.copy(
                toolsSheetOpen = false,
                inspectorOpen = false,
                pendingDigitalSign = PendingDigitalSign(preselectedField, page, defaultRect),
            )
        }
    }

    fun dismissDigitalSignDialog() {
        _state.update { it.copy(pendingDigitalSign = null) }
    }

    fun importPkcs12Uri(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { saf.readUri(uri) }
            }.onSuccess { data ->
                val label = data.name.substringBeforeLast('.').ifBlank { "Imported ID" }
                signatureStore.saveDigitalId(label, data.bytes)
                _state.update {
                    it.copy(
                        savedDigitalIds = signatureStore.loadDigitalIds(),
                        statusMessage = "Imported Digital ID: $label",
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(statusMessage = err.message ?: "Unable to read PKCS#12 file") }
            }
        }
    }

    fun createSelfSignedDigitalId(commonName: String, org: String, email: String, password: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            runCatching {
                val p12 = repository.createSelfSignedId(commonName, org, email, password)
                signatureStore.saveDigitalId(commonName.trim(), p12)
            }.onSuccess { entry ->
                _state.update {
                    it.copy(
                        isLoading = false,
                        savedDigitalIds = signatureStore.loadDigitalIds(),
                        statusMessage = "Created Digital ID: ${entry.label}",
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(isLoading = false, statusMessage = err.message ?: "Failed to create Digital ID") }
            }
        }
    }

    fun deleteDigitalId(id: String) {
        signatureStore.deleteDigitalId(id)
        _state.update { it.copy(savedDigitalIds = signatureStore.loadDigitalIds()) }
    }

    fun signPdfWithDigitalId(
        digitalIdEntry: SavedDigitalIdEntry,
        password: String,
        field: String?,
        page: Int,
        rectNormalized: List<Double>?,
        reason: String,
        location: String,
        useSavedGraphic: Boolean,
    ) {
        val st = _state.value
        val doc = st.doc ?: return
        val p12Bytes = signatureStore.readDigitalIdBytes(digitalIdEntry) ?: run {
            _state.update { it.copy(statusMessage = "Certificate file not found") }
            return
        }
        val activeGraphic = if (useSavedGraphic) st.savedSignatures.firstOrNull { it.id == st.activeSignatureId } else null
        val graphicImage = activeGraphic?.takeIf { it.kind == "image" }?.let { signatureStore.readSignatureImageBytes(it) }
        val cmd = DigitalSignCmd(
            field = field?.takeIf { it.isNotBlank() },
            page = page,
            rect = if (field.isNullOrBlank()) rectNormalized else null,
            reason = reason.trim().takeIf { it.isNotEmpty() },
            location = location.trim().takeIf { it.isNotEmpty() },
            drawnStrokes = activeGraphic?.takeIf { it.kind == "drawn" }?.strokes ?: emptyList(),
            typedText = activeGraphic?.takeIf { it.kind == "typed" }?.typedText,
        )

        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            runCatching {
                val updated = repository.signWithPkcs12(doc.docId, p12Bytes, password, cmd, graphicImage)
                val signedBytes = repository.saveBytes(doc.docId)
                if (st.canWriteUri && st.docUri != null) {
                    saf.writeUri(st.docUri, signedBytes)
                    Triple(updated, signedBytes, true)
                } else {
                    Triple(updated, signedBytes, false)
                }
            }.onSuccess { (updated, signedBytes, savedInPlace) ->
                val base = doc.name.removeSuffix(".pdf").removeSuffix(".PDF")
                _state.update { cur ->
                    cur.copy(
                        isLoading = false,
                        doc = updated,
                        revision = cur.revision + 1L,
                        pendingDigitalSign = null,
                        fillSignMode = false,
                        pendingExportFile = if (savedInPlace) null else PendingExportFile("${base}_signed.pdf", "application/pdf", signedBytes),
                        statusMessage = if (savedInPlace) "Digitally signed & saved" else "Digitally signed — choose destination to save",
                    )
                }
                refreshInspectorData()
            }.onFailure { err ->
                _state.update { it.copy(isLoading = false, statusMessage = err.message ?: "Digital signing failed") }
            }
        }
    }

    // ── Forms ──

    fun toggleFormsSheet(open: Boolean) {
        _state.update { it.copy(formsSheetOpen = open) }
        if (open) loadFormFields()
    }

    private fun loadFormFields() {
        val docId = _state.value.doc?.docId ?: return
        viewModelScope.launch {
            runCatching {
                repository.listFormFields(docId)
            }.onSuccess { fields ->
                _state.update { it.copy(formFields = fields) }
            }
        }
    }

    fun setFieldValue(name: String, kind: String, textValue: String? = null, boolValue: Boolean? = null, choices: List<String> = emptyList()) {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit(onDone = { loadFormFields() }) {
            repository.setFieldValue(docId, SetFieldValueCmd(name, kind, textValue, boolValue, choices))
        }
    }

    fun resetForm() {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit(statusMsg = "Form reset", onDone = { loadFormFields() }) {
            repository.resetForm(docId)
        }
    }

    // ── Security, Watermark, Header/Footer, Optimize, Export & Organizer ──

    fun toggleSecurityDialog(open: Boolean) {
        _state.update { it.copy(securityDialogOpen = open) }
        if (open) refreshInspectorData()
    }

    fun protectDocument(openPassword: String, permissionsPassword: String, printing: String, changes: String, copy: Boolean) {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit(
            statusMsg = "Protection prepared — Save to apply encryption",
            onDone = {
                _state.update { it.copy(securityDialogOpen = false) }
                refreshInspectorData()
            },
        ) {
            repository.protectDocument(
                docId,
                ProtectCmd(
                    openPassword = openPassword.takeIf { it.isNotEmpty() },
                    permissionsPassword = permissionsPassword.takeIf { it.isNotEmpty() },
                    printing = printing,
                    changes = changes,
                    copy = copy,
                    accessibility = true,
                ),
            )
        }
    }

    fun unlockOwner(password: String) {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit(statusMsg = "Restrictions unlocked", onDone = { refreshInspectorData() }) {
            repository.unlockOwner(docId, password)
        }
    }

    fun removeProtection() {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit(
            statusMsg = "Protection removed — Save to rewrite unlocked file",
            onDone = {
                _state.update { it.copy(securityDialogOpen = false) }
                refreshInspectorData()
            },
        ) {
            repository.removeProtection(docId)
        }
    }

    fun toggleWatermarkDialog(open: Boolean) {
        _state.update { it.copy(watermarkDialogOpen = open) }
    }

    fun addWatermark(text: String, opacity: Double, rotation: Double, behind: Boolean) {
        val docId = _state.value.doc?.docId ?: return
        _state.update { it.copy(watermarkDialogOpen = false) }
        runDocumentEdit {
            repository.addWatermark(
                docId,
                WatermarkCmd(text = text, opacity = opacity, rotation = rotation, behind = behind, replace = true),
            )
        }
    }

    fun toggleHeaderFooterDialog(open: Boolean) {
        _state.update { it.copy(headerFooterDialogOpen = open) }
    }

    fun addHeaderFooter(headerCenter: String, footerLeft: String, footerCenter: String, footerRight: String) {
        val docId = _state.value.doc?.docId ?: return
        _state.update { it.copy(headerFooterDialogOpen = false) }
        runDocumentEdit {
            repository.addHeaderFooter(
                docId,
                HeaderFooterCmd(
                    text = listOf("", headerCenter, "", footerLeft, footerCenter, footerRight),
                    fontSize = 9.0,
                    startNumber = 1,
                    replace = true,
                ),
            )
        }
    }

    fun removeMarks(kind: String) {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit { repository.removeMarks(docId, kind) }
    }

    fun addBookmark(title: String, page: Int = _state.value.currentPage) {
        val docId = _state.value.doc?.docId ?: return
        if (title.isBlank()) return
        runDocumentEdit { repository.addBookmark(docId, title.trim(), page) }
    }

    fun renameBookmark(path: List<Int>, title: String) {
        val docId = _state.value.doc?.docId ?: return
        if (title.isBlank()) return
        runDocumentEdit { repository.renameBookmark(docId, path, title.trim()) }
    }

    fun deleteBookmark(path: List<Int>) {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit { repository.deleteBookmark(docId, path) }
    }

    fun setLayerVisible(index: Int, visible: Boolean) {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit(onDone = { refreshInspectorData() }) { repository.setLayerVisible(docId, index, visible) }
    }

    fun resetLayers() {
        val docId = _state.value.doc?.docId ?: return
        runDocumentEdit(onDone = { refreshInspectorData() }) { repository.resetLayers(docId) }
    }

    fun toggleExportSheet(open: Boolean) {
        _state.update { it.copy(exportSheetOpen = open) }
    }

    fun exportAs(format: String) {
        val st = _state.value
        val doc = st.doc ?: return
        val base = doc.name.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { "document" }
        val (ext, mime, suffix) = when (format) {
            "docx" -> Triple("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "")
            "pptx" -> Triple("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation", "")
            "html" -> Triple("html", "text/html", "")
            "rtf" -> Triple("rtf", "application/rtf", "")
            "md" -> Triple("md", "text/markdown", "")
            "txt" -> Triple("txt", "text/plain", "")
            "png" -> Triple("png", "image/png", "_p${st.currentPage + 1}")
            "jpeg" -> Triple("jpg", "image/jpeg", "_p${st.currentPage + 1}")
            else -> return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, exportSheetOpen = false) }
            runCatching {
                repository.exportDocument(doc.docId, format, st.currentPage, 150)
            }.onSuccess { bytes ->
                _state.update {
                    it.copy(
                        isLoading = false,
                        pendingExportFile = PendingExportFile("$base$suffix.$ext", mime, bytes),
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(isLoading = false, statusMessage = err.message ?: "Export failed") }
            }
        }
    }

    fun runOptimizePdf() {
        val doc = _state.value.doc ?: return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, toolsSheetOpen = false) }
            runCatching {
                repository.optimizePdf(doc.docId)
            }.onSuccess { optimized ->
                _state.update {
                    it.copy(
                        isLoading = false,
                        optimizePreview = OptimizePreview(doc.fileSize, optimized),
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(isLoading = false, statusMessage = err.message ?: "Optimization failed") }
            }
        }
    }

    fun dismissOptimizePreview() {
        _state.update { it.copy(optimizePreview = null) }
    }

    fun saveOptimizedCopy() {
        val doc = _state.value.doc ?: return
        val preview = _state.value.optimizePreview ?: return
        val base = doc.name.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { "document" }
        _state.update {
            it.copy(
                optimizePreview = null,
                pendingExportFile = PendingExportFile("${base}_optimized.pdf", "application/pdf", preview.optimizedBytes),
            )
        }
    }

    fun writePendingExport(destUri: Uri) {
        val pending = _state.value.pendingExportFile ?: return
        _state.update { it.copy(pendingExportFile = null) }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { saf.writeUri(destUri, pending.bytes) }
            }.onSuccess {
                _state.update { it.copy(statusMessage = "Saved ${pending.suggestedName}") }
            }.onFailure { err ->
                _state.update { it.copy(statusMessage = err.message ?: "Unable to write exported file") }
            }
        }
    }

    fun dismissPendingExport() {
        _state.update { it.copy(pendingExportFile = null) }
    }

    fun printCurrentDocument(activityContext: Context) {
        val doc = _state.value.doc ?: return
        if (!doc.allowsPrinting) {
            _state.update { it.copy(statusMessage = "Printing is restricted by document permissions") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, toolsSheetOpen = false) }
            runCatching {
                repository.saveBytes(doc.docId)
            }.onSuccess { bytes ->
                _state.update { it.copy(isLoading = false) }
                val pm = activityContext.getSystemService(Context.PRINT_SERVICE) as PrintManager
                pm.print(
                    doc.name,
                    PdfPrintAdapter(doc.name, doc.pageCount, bytes),
                    PrintAttributes.Builder().build(),
                )
            }.onFailure { err ->
                _state.update { it.copy(isLoading = false, statusMessage = err.message ?: "Print failed") }
            }
        }
    }

    // ── Organizer & Page Actions ──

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

    fun duplicatePages(pages: List<Int>) {
        val docId = _state.value.doc?.docId ?: return
        if (pages.isEmpty()) return
        runDocumentEdit { repository.duplicatePages(docId, pages) }
    }

    fun reversePages(pages: List<Int>) {
        val docId = _state.value.doc?.docId ?: return
        val targets = if (pages.size >= 2) pages else (0 until (_state.value.doc?.pageCount ?: 0)).toList()
        if (targets.size < 2) return
        runDocumentEdit { repository.reversePages(docId, targets) }
    }

    fun insertPagesFromUri(uri: Uri, at: Int) {
        val docId = _state.value.doc?.docId ?: return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            runCatching {
                val data = withContext(Dispatchers.IO) { saf.readUri(uri) }
                repository.insertPagesFromPdf(docId, data.name, data.bytes, at)
            }.onSuccess { updated ->
                _state.update { st ->
                    st.copy(
                        isLoading = false,
                        doc = updated,
                        revision = st.revision + 1L,
                        statusMessage = "Inserted pages",
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(isLoading = false, statusMessage = err.message ?: "Insert PDF failed") }
            }
        }
    }

    fun splitPdfParts(pagesPerPart: Int) {
        val doc = _state.value.doc ?: return
        val base = doc.name.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { "split" }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            runCatching {
                val parts = repository.splitPdf(doc.docId, pagesPerPart.coerceAtLeast(1))
                val out = ByteArrayOutputStream()
                ZipOutputStream(out).use { zip ->
                    parts.forEachIndexed { idx, partBytes ->
                        zip.putNextEntry(ZipEntry("${base}_part${idx + 1}.pdf"))
                        zip.write(partBytes)
                        zip.closeEntry()
                    }
                }
                Triple(parts.size, "${base}_split.zip", out.toByteArray())
            }.onSuccess { (count, fileName, zipBytes) ->
                _state.update {
                    it.copy(
                        isLoading = false,
                        pendingExportFile = PendingExportFile(fileName, "application/zip", zipBytes),
                        statusMessage = "Split into $count PDFs",
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(isLoading = false, statusMessage = err.message ?: "Split failed") }
            }
        }
    }

    fun prepareExtractPages(pages: List<Int>) {
        val doc = _state.value.doc ?: return
        if (pages.isEmpty()) return
        val base = doc.name.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { "document" }
        viewModelScope.launch {
            runCatching {
                repository.extractPages(doc.docId, pages.sorted().toIntArray())
            }.onSuccess { bytes ->
                _state.update {
                    it.copy(pendingExportFile = PendingExportFile("${base}_extracted.pdf", "application/pdf", bytes))
                }
            }.onFailure { err ->
                _state.update { it.copy(statusMessage = err.message ?: "Extract failed") }
            }
        }
    }

    fun handleLinkTap(link: PageLinkItem, context: Context) {
        link.targetPage?.let { page ->
            jumpToPage(page)
            return
        }
        val uriStr = link.uri?.trim() ?: return
        if (uriStr.startsWith("https://", ignoreCase = true) || uriStr.startsWith("http://", ignoreCase = true)) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uriStr)))
            }.onFailure {
                _state.update { it.copy(statusMessage = "Unable to open link") }
            }
        }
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

    private fun runDocumentEdit(
        statusMsg: String? = null,
        onDone: (() -> Unit)? = null,
        block: suspend () -> DocSummary,
    ) {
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
                        pageLinks = emptyMap(),
                        statusMessage = statusMsg ?: st.statusMessage,
                    )
                }
                onDone?.invoke()
            }.onFailure { err ->
                _state.update { it.copy(statusMessage = err.message ?: "Operation failed") }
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
                withContext(Dispatchers.IO) { saf.writeUri(uri, bytes) }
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
                withContext(Dispatchers.IO) {
                    saf.takePersistableReadWrite(destUri)
                    saf.writeUri(destUri, bytes)
                    val savedData = saf.readUri(destUri)
                    saf.recordRecent(destUri, savedData.name)
                    savedData
                }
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

    fun shareCurrentDocument(authority: String) {
        val doc = _state.value.doc ?: return
        viewModelScope.launch {
            runCatching {
                val bytes = repository.saveBytes(doc.docId)
                withContext(Dispatchers.IO) { saf.sharePdfIntent(authority, doc.name, bytes) }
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

private fun argbToRgb(argb: Long): List<Double> {
    val r = ((argb shr 16) and 0xFF) / 255.0
    val g = ((argb shr 8) and 0xFF) / 255.0
    val b = (argb and 0xFF) / 255.0
    return listOf(r, g, b)
}
