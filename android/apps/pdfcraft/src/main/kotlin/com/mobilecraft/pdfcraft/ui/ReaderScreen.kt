package com.mobilecraft.pdfcraft.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobilecraft.kit.ui.MobileCraftPillBar
import com.mobilecraft.pdfcraft.engine.DocSummary
import com.mobilecraft.pdfcraft.engine.PageLinkItem
import com.mobilecraft.pdfcraft.engine.PageMeta
import com.mobilecraft.pdfcraft.engine.ReaderMath
import com.mobilecraft.pdfcraft.engine.SearchHit
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    state: PdfUiState,
    doc: DocSummary,
    onBack: () -> Unit,
    onJumpToPage: (Int) -> Unit,
    onCurrentPageChanged: (Int) -> Unit,
    onOpenOrganizer: () -> Unit,
    onToggleSearch: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onStepHit: (Int) -> Unit,
    onToggleInspector: (Boolean) -> Unit,
    onToggleToolsSheet: (Boolean) -> Unit,
    onSetAnnotateMode: (Boolean) -> Unit,
    onSelectAnnotateTool: (AnnotateTool) -> Unit,
    onSelectAnnotateColor: (AnnotateColor) -> Unit,
    onCommitStroke: (Int, List<Pair<Float, Float>>) -> Unit,
    onCommitShapeBox: (Int, List<Double>) -> Unit,
    onTapNote: (Int, Float, Float) -> Unit,
    onSetFillSignMode: (Boolean) -> Unit,
    onSelectFillSignTool: (FillSignTool) -> Unit,
    onOpenSignatureManager: () -> Unit,
    onOpenStampPicker: () -> Unit,
    onFlattenFillSign: () -> Unit,
    onFillSignTap: (Int, Float, Float) -> Unit,
    onFillSignBoxDrag: (Int, List<Double>) -> Unit,
    onApplyRedactions: () -> Unit,
    onClearRedactions: () -> Unit,
    onSubmitTextPrompt: (String) -> Unit,
    onDismissTextPrompt: () -> Unit,
    onLinkTap: (PageLinkItem) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSave: () -> Unit,
    onSaveAs: () -> Unit,
    onShare: () -> Unit,
    onPrint: () -> Unit,
    onToggleDarkReading: () -> Unit,
    onCopyPageText: () -> Unit,
    renderPage: suspend (Int, Int, Int, Boolean) -> android.graphics.Bitmap?,
) {
    val listState = rememberLazyListState()
    var chromeVisible by remember { mutableStateOf(true) }
    var menuOpen by remember { mutableStateOf(false) }
    var jumpDialogOpen by remember { mutableStateOf(false) }
    var confirmApplyRedactions by remember { mutableStateOf(false) }

    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }

    val resetViewport: () -> Unit = {
        zoom = 1f
        panX = 0f
        panY = 0f
    }

    LaunchedEffect(state.jumpRequestId) {
        if (doc.pageCount > 0) {
            val target = state.jumpTargetPage.coerceIn(0, doc.pageCount - 1)
            listState.scrollToItem(target)
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { onCurrentPageChanged(it) }
    }

    val backdropColor = if (doc.darkReading) Color(0xFF0E0D0E) else Color(0xFF211E1F)
    val interactiveOverlayActive = state.annotateMode || state.fillSignMode

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backdropColor),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (!interactiveOverlayActive) {
                        Modifier
                            .pointerInput(doc.docId) {
                                detectTapGestures(
                                    onTap = {
                                        if (!state.searchOpen) {
                                            chromeVisible = !chromeVisible
                                        }
                                    },
                                    onDoubleTap = {
                                        if (zoom > 1.1f) {
                                            resetViewport()
                                        } else {
                                            zoom = ReaderMath.DOUBLE_TAP_ZOOM
                                        }
                                    },
                                )
                            }
                            .pointerInput(doc.docId) {
                                detectTransformGestures { _, pan, gestureZoom, _ ->
                                    val nextZoom = ReaderMath.clampZoom(zoom * gestureZoom)
                                    zoom = nextZoom
                                    if (nextZoom > 1.02f) {
                                        val maxOffsetX = (size.width * (nextZoom - 1f)) / 2f
                                        val maxOffsetY = (size.height * (nextZoom - 1f)) / 2f
                                        panX = (panX + pan.x).coerceIn(-maxOffsetX, maxOffsetX)
                                        panY = (panY + pan.y).coerceIn(-maxOffsetY, maxOffsetY)
                                    } else {
                                        panX = 0f
                                        panY = 0f
                                    }
                                }
                            }
                    } else {
                        Modifier
                    },
                ),
        ) {
            val density = LocalDensity.current
            val viewportWidthPx = with(density) { maxWidth.roundToPx() }
            val viewportHeightPx = with(density) { maxHeight.roundToPx() }

            LazyColumn(
                state = listState,
                userScrollEnabled = !interactiveOverlayActive && zoom <= 1.05f,
                contentPadding = PaddingValues(
                    start = 10.dp,
                    end = 10.dp,
                    top = when {
                        state.searchOpen -> 186.dp
                        chromeVisible -> 114.dp
                        else -> 20.dp
                    },
                    bottom = 120.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = panX
                        translationY = panY
                    },
            ) {
                itemsIndexed(
                    items = doc.pages,
                    key = { index, _ -> "${doc.docId}_$index" },
                ) { pageIndex, pageMeta ->
                    val pageHits = remember(state.searchHits, pageIndex) {
                        state.searchHits.filter { it.page == pageIndex }
                    }
                    val activeHit = state.searchHits.getOrNull(state.activeHitIndex)
                    val links = state.pageLinks[pageIndex].orEmpty()
                    ReaderPageCard(
                        docId = doc.docId,
                        revision = state.revision,
                        pageMeta = pageMeta,
                        viewportWidthPx = viewportWidthPx,
                        viewportHeightPx = viewportHeightPx,
                        zoom = zoom,
                        hits = pageHits,
                        activeHit = activeHit,
                        links = links,
                        annotateMode = state.annotateMode,
                        annotateTool = state.annotateTool,
                        annotateColor = state.annotateColor,
                        fillSignMode = state.fillSignMode,
                        fillSignTool = state.fillSignTool,
                        onLinkTap = onLinkTap,
                        onCommitStroke = { pts -> onCommitStroke(pageIndex, pts) },
                        onCommitShapeBox = { rect -> onCommitShapeBox(pageIndex, rect) },
                        onTapNote = { nx, ny -> onTapNote(pageIndex, nx, ny) },
                        onFillSignTap = { nx, ny -> onFillSignTap(pageIndex, nx, ny) },
                        onFillSignBoxDrag = { rect -> onFillSignBoxDrag(pageIndex, rect) },
                        renderPage = renderPage,
                    )
                }
            }
        }

        if (chromeVisible || state.searchOpen) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
            ) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = doc.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (doc.dirty) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                            }
                            if (doc.isSigned) {
                                Icon(
                                    Icons.Rounded.VerifiedUser,
                                    contentDescription = "Signed",
                                    tint = Color(0xFF1B7F3B),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            if (doc.encrypted) {
                                Icon(
                                    Icons.Rounded.Lock,
                                    contentDescription = "Encrypted",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { onToggleSearch(!state.searchOpen) }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Search")
                        }
                        IconButton(onClick = { onToggleInspector(true) }) {
                            Icon(Icons.AutoMirrored.Rounded.List, contentDescription = "Inspector")
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "More")
                            }
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false },
                            ) {
                                if (state.canWriteUri) {
                                    DropdownMenuItem(
                                        text = { Text("Save") },
                                        leadingIcon = { Icon(Icons.Rounded.Save, contentDescription = null) },
                                        enabled = doc.dirty,
                                        onClick = {
                                            menuOpen = false
                                            onSave()
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Save As") },
                                    leadingIcon = { Icon(Icons.Rounded.Save, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        onSaveAs()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Share") },
                                    leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        onShare()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Print") },
                                    leadingIcon = { Icon(Icons.Rounded.Print, contentDescription = null) },
                                    enabled = doc.allowsPrinting,
                                    onClick = {
                                        menuOpen = false
                                        onPrint()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (doc.darkReading) "Standard Colors" else "Night Reading") },
                                    leadingIcon = { Icon(Icons.Rounded.DarkMode, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        onToggleDarkReading()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Copy Page Text") },
                                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        onCopyPageText()
                                    },
                                )
                            }
                        }
                    },
                )

                if (state.searchOpen) {
                    SearchBarStrip(
                        query = state.searchQuery,
                        hitCount = state.searchHits.size,
                        activeIndex = state.activeHitIndex,
                        isSearching = state.isSearching,
                        onQueryChange = onSearchQueryChange,
                        onPrev = { onStepHit(-1) },
                        onNext = { onStepHit(1) },
                        onClose = { onToggleSearch(false) },
                    )
                }

                if (doc.redactionCount > 0) {
                    Surface(
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .align(Alignment.CenterHorizontally),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        shadowElevation = 4.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "${doc.redactionCount} redaction(s)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            TextButton(onClick = { confirmApplyRedactions = true }) { Text("Apply") }
                            TextButton(onClick = onClearRedactions) { Text("Clear") }
                        }
                    }
                }
            }
        }

        if (state.fillSignMode) {
            FillSignToolbar(
                tool = state.fillSignTool,
                hasActiveSignature = state.activeSignatureId != null,
                canUndo = doc.canUndo,
                onSelectTool = onSelectFillSignTool,
                onOpenSignatureManager = onOpenSignatureManager,
                onOpenStampPicker = onOpenStampPicker,
                onFlatten = onFlattenFillSign,
                onUndo = onUndo,
                onDone = { onSetFillSignMode(false) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            )
        } else if (state.annotateMode) {
            AnnotateToolbar(
                tool = state.annotateTool,
                color = state.annotateColor,
                canUndo = doc.canUndo,
                onSelectTool = onSelectAnnotateTool,
                onSelectColor = onSelectAnnotateColor,
                onUndo = onUndo,
                onDone = { onSetAnnotateMode(false) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            )
        } else if (chromeVisible) {
            MobileCraftPillBar(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp),
            ) {
                Surface(
                    onClick = { jumpDialogOpen = true },
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = "${state.currentPage + 1}/${doc.pageCount.coerceAtLeast(1)}",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
                IconButton(
                    onClick = {
                        resetViewport()
                        onSetFillSignMode(true)
                    },
                    enabled = doc.editable,
                ) {
                    Icon(Icons.Rounded.Draw, contentDescription = "Sign")
                }
                IconButton(
                    onClick = {
                        resetViewport()
                        onSetAnnotateMode(true)
                    },
                    enabled = doc.editable,
                ) {
                    Icon(Icons.Rounded.Brush, contentDescription = "Annotate")
                }
                IconButton(onClick = onOpenOrganizer) {
                    Icon(Icons.Rounded.GridView, contentDescription = "Organize")
                }
                IconButton(onClick = { onToggleToolsSheet(true) }) {
                    Icon(Icons.Rounded.Build, contentDescription = "Tools")
                }
                if (doc.canUndo) {
                    IconButton(onClick = onUndo) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                    }
                }
                if (doc.canRedo) {
                    IconButton(onClick = onRedo) {
                        Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
                    }
                }
            }
        }
    }

    if (jumpDialogOpen) {
        JumpPageDialog(
            currentPage = state.currentPage,
            pageCount = doc.pageCount,
            onJump = { page ->
                jumpDialogOpen = false
                onJumpToPage(page)
            },
            onDismiss = { jumpDialogOpen = false },
        )
    }

    state.pendingTextPrompt?.let { prompt ->
        val title = when (prompt.mode) {
            is TextPromptMode.Note -> "Add note"
            is TextPromptMode.Typewriter -> "Add text"
            is TextPromptMode.TextBox -> "Text box"
            is TextPromptMode.RedactOverlay -> "Redaction label"
        }
        TextPromptDialog(
            title = title,
            onSubmit = onSubmitTextPrompt,
            onDismiss = onDismissTextPrompt,
        )
    }

    if (confirmApplyRedactions) {
        AlertDialog(
            onDismissRequest = { confirmApplyRedactions = false },
            title = { Text("Apply redactions?") },
            text = { Text("Content beneath redaction marks will be permanently erased and cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmApplyRedactions = false
                        onApplyRedactions()
                    },
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { confirmApplyRedactions = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ReaderPageCard(
    docId: Long,
    revision: Long,
    pageMeta: PageMeta,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    zoom: Float,
    hits: List<SearchHit>,
    activeHit: SearchHit?,
    links: List<PageLinkItem>,
    annotateMode: Boolean,
    annotateTool: AnnotateTool,
    annotateColor: AnnotateColor,
    fillSignMode: Boolean,
    fillSignTool: FillSignTool,
    onLinkTap: (PageLinkItem) -> Unit,
    onCommitStroke: (List<Pair<Float, Float>>) -> Unit,
    onCommitShapeBox: (List<Double>) -> Unit,
    onTapNote: (Float, Float) -> Unit,
    onFillSignTap: (Float, Float) -> Unit,
    onFillSignBoxDrag: (List<Double>) -> Unit,
    renderPage: suspend (Int, Int, Int, Boolean) -> android.graphics.Bitmap?,
) {
    val ratio = (pageMeta.width / pageMeta.height.coerceAtLeast(1f)).coerceIn(0.25f, 4f)
    val renderWidth = ReaderMath.renderWidthPx(viewportWidthPx, zoom, preview = false)
    val renderHeight = (viewportHeightPx.coerceAtLeast(1080) * 1.6f).toInt().coerceIn(720, 2560)

    val bitmap by produceState<android.graphics.Bitmap?>(
        initialValue = null,
        key1 = docId,
        key2 = revision,
        key3 = "${pageMeta.index}_$renderWidth",
    ) {
        value = renderPage(pageMeta.index, renderWidth, renderHeight, false)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(ratio),
        shape = RoundedCornerShape(4.dp),
        shadowElevation = 4.dp,
        color = Color.White,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val bmp = bitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Page ${pageMeta.label}",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                }
            }

            if (hits.isNotEmpty()) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    for (hit in hits) {
                        val isActive = hit == activeHit
                        val boxColor = if (isActive) Color(0x88FF6D00) else Color(0x55FFEB3B)
                        for (rect in hit.rects) {
                            if (rect.size == 4) {
                                val left = rect[0] * size.width
                                val top = rect[1] * size.height
                                val right = rect[2] * size.width
                                val bottom = rect[3] * size.height
                                drawRect(
                                    color = boxColor,
                                    topLeft = Offset(left, top),
                                    size = Size((right - left).coerceAtLeast(2f), (bottom - top).coerceAtLeast(2f)),
                                )
                            }
                        }
                    }
                }
            }

            if (!annotateMode && !fillSignMode && links.isNotEmpty()) {
                links.forEach { link ->
                    if (link.rectNormalized.size == 4) {
                        val x0 = link.rectNormalized[0]
                        val y0 = link.rectNormalized[1]
                        val x1 = link.rectNormalized[2]
                        val y1 = link.rectNormalized[3]
                        Box(
                            modifier = Modifier
                                .offset(x = maxWidth * x0, y = maxHeight * y0)
                                .width((maxWidth * (x1 - x0)).coerceAtLeast(12.dp))
                                .height((maxHeight * (y1 - y0)).coerceAtLeast(12.dp))
                                .clickable { onLinkTap(link) },
                        )
                    }
                }
            }

            if (annotateMode) {
                AnnotatePageOverlay(
                    tool = annotateTool,
                    color = annotateColor,
                    onCommitStroke = onCommitStroke,
                    onCommitShapeBox = onCommitShapeBox,
                    onTapNote = onTapNote,
                )
            } else if (fillSignMode) {
                FillSignPageOverlay(
                    tool = fillSignTool,
                    onTap = onFillSignTap,
                    onBoxDrag = onFillSignBoxDrag,
                )
            }
        }
    }
}

@Composable
private fun FillSignPageOverlay(
    tool: FillSignTool,
    onTap: (Float, Float) -> Unit,
    onBoxDrag: (List<Double>) -> Unit,
) {
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragCurrent by remember { mutableStateOf<Offset?>(null) }
    val supportsDragBox = tool == FillSignTool.Signature || tool == FillSignTool.DigitalSign

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(tool) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val start = down.position
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    var dragged = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            val end = change.position
                            dragStart = null
                            dragCurrent = null
                            if (dragged && supportsDragBox) {
                                val x0 = (min(start.x, end.x) / w).coerceIn(0f, 1f).toDouble()
                                val y0 = (min(start.y, end.y) / h).coerceIn(0f, 1f).toDouble()
                                val x1 = (max(start.x, end.x) / w).coerceIn(0f, 1f).toDouble()
                                val y1 = (max(start.y, end.y) / h).coerceIn(0f, 1f).toDouble()
                                if (x1 - x0 > 0.03 && y1 - y0 > 0.015) {
                                    onBoxDrag(listOf(x0, y0, x1, y1))
                                    return@awaitEachGesture
                                }
                            }
                            onTap((start.x / w).coerceIn(0f, 1f), (start.y / h).coerceIn(0f, 1f))
                            return@awaitEachGesture
                        } else if (supportsDragBox) {
                            val dist = hypot(change.position.x - start.x, change.position.y - start.y)
                            if (dist > viewConfiguration.touchSlop) {
                                dragged = true
                                dragStart = start
                                dragCurrent = change.position
                                change.consume()
                            }
                        }
                    }
                }
            },
    ) {
        val s = dragStart
        val c = dragCurrent
        if (s != null && c != null) {
            val left = min(s.x, c.x)
            val top = min(s.y, c.y)
            val width = max(c.x - s.x, s.x - c.x)
            val height = max(c.y - s.y, s.y - c.y)
            drawRect(
                color = Color(0x22146BE0),
                topLeft = Offset(left, top),
                size = Size(width, height),
            )
            drawRect(
                color = Color(0xFF146BE0),
                topLeft = Offset(left, top),
                size = Size(width, height),
                style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))),
            )
        }
    }
}

@Composable
private fun AnnotatePageOverlay(
    tool: AnnotateTool,
    color: AnnotateColor,
    onCommitStroke: (List<Pair<Float, Float>>) -> Unit,
    onCommitShapeBox: (List<Double>) -> Unit,
    onTapNote: (Float, Float) -> Unit,
) {
    val activeStroke = remember { mutableStateListOf<Pair<Float, Float>>() }
    var boxStart by remember { mutableStateOf<Offset?>(null) }
    var boxEnd by remember { mutableStateOf<Offset?>(null) }
    val drawColor = when (tool) {
        AnnotateTool.Redact -> Color(0x88000000)
        AnnotateTool.Highlight -> Color(color.argb).copy(alpha = 0.38f)
        else -> Color(color.argb).copy(alpha = 0.92f)
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .then(
                when {
                    tool.isTap -> Modifier.pointerInput(tool) {
                        detectTapGestures { offset ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            onTapNote((offset.x / w).coerceIn(0f, 1f), (offset.y / h).coerceIn(0f, 1f))
                        }
                    }
                    tool.isFreehand -> Modifier.pointerInput(tool, color) {
                        detectDragGestures(
                            onDragStart = { start ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                activeStroke.clear()
                                activeStroke.add((start.x / w).coerceIn(0f, 1f) to (start.y / h).coerceIn(0f, 1f))
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val pos = change.position
                                activeStroke.add((pos.x / w).coerceIn(0f, 1f) to (pos.y / h).coerceIn(0f, 1f))
                            },
                            onDragEnd = {
                                val snapshot = activeStroke.toList()
                                activeStroke.clear()
                                if (snapshot.size >= 2) {
                                    onCommitStroke(snapshot)
                                }
                            },
                            onDragCancel = { activeStroke.clear() },
                        )
                    }
                    else -> Modifier.pointerInput(tool, color) {
                        detectDragGestures(
                            onDragStart = { start ->
                                boxStart = start
                                boxEnd = start
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                boxEnd = change.position
                            },
                            onDragEnd = {
                                val s = boxStart
                                val e = boxEnd
                                boxStart = null
                                boxEnd = null
                                if (s != null && e != null) {
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val sx = (s.x / w).coerceIn(0f, 1f).toDouble()
                                    val sy = (s.y / h).coerceIn(0f, 1f).toDouble()
                                    val ex = (e.x / w).coerceIn(0f, 1f).toDouble()
                                    val ey = (e.y / h).coerceIn(0f, 1f).toDouble()
                                    if (hypot(ex - sx, ey - sy) >= 0.02) {
                                        onCommitShapeBox(listOf(sx, sy, ex, ey))
                                    }
                                }
                            },
                            onDragCancel = {
                                boxStart = null
                                boxEnd = null
                            },
                        )
                    }
                },
            ),
    ) {
        if (activeStroke.size >= 2) {
            val path = Path().apply {
                val first = activeStroke.first()
                moveTo(first.first * size.width, first.second * size.height)
                for (i in 1 until activeStroke.size) {
                    val pt = activeStroke[i]
                    lineTo(pt.first * size.width, pt.second * size.height)
                }
            }
            drawPath(
                path = path,
                color = drawColor,
                style = Stroke(
                    width = if (tool == AnnotateTool.Highlight) 24f else 5f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
        val s = boxStart
        val e = boxEnd
        if (s != null && e != null) {
            if (tool == AnnotateTool.Line || tool == AnnotateTool.Arrow) {
                drawLine(color = drawColor, start = s, end = e, strokeWidth = 4f, cap = StrokeCap.Round)
            } else {
                val left = min(s.x, e.x)
                val top = min(s.y, e.y)
                val w = max(s.x, e.x) - left
                val h = max(s.y, e.y) - top
                if (tool == AnnotateTool.Oval) {
                    drawOval(color = drawColor, topLeft = Offset(left, top), size = Size(w, h), style = Stroke(4f))
                } else {
                    if (tool == AnnotateTool.Redact || tool == AnnotateTool.StrikeOut || tool == AnnotateTool.Underline) {
                        drawRect(color = drawColor.copy(alpha = 0.35f), topLeft = Offset(left, top), size = Size(w, h))
                    }
                    drawRect(color = drawColor, topLeft = Offset(left, top), size = Size(w, h), style = Stroke(3.5f))
                }
            }
        }
    }
}

@Composable
private fun AnnotateToolbar(
    tool: AnnotateTool,
    color: AnnotateColor,
    canUndo: Boolean,
    onSelectTool: (AnnotateTool) -> Unit,
    onSelectColor: (AnnotateColor) -> Unit,
    onUndo: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnnotateTool.entries.forEach { entry ->
                    FilterChip(
                        selected = tool == entry,
                        onClick = { onSelectTool(entry) },
                        label = { Text(entry.label) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    AnnotateColor.entries.forEach { entry ->
                        val selected = entry == color
                        Box(
                            modifier = Modifier
                                .size(if (selected) 28.dp else 22.dp)
                                .clip(CircleShape)
                                .background(Color(entry.argb))
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Gray.copy(alpha = 0.4f),
                                    shape = CircleShape,
                                )
                                .clickable { onSelectColor(entry) },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canUndo) {
                        IconButton(onClick = onUndo) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                        }
                    }
                    TextButton(onClick = onDone) { Text("Done") }
                }
            }
        }
    }
}

@Composable
private fun SearchBarStrip(
    query: String,
    hitCount: Int,
    activeIndex: Int,
    isSearching: Boolean,
    onQueryChange: (String) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        tonalElevation = 4.dp,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    placeholder = { Text("Search") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onNext() }),
                    modifier = Modifier.weight(1f),
                )
                if (hitCount > 0) {
                    Text(
                        text = "${activeIndex + 1}/$hitCount",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    IconButton(onClick = onPrev) {
                        Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous")
                    }
                    IconButton(onClick = onNext) {
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next")
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close search")
                }
            }
            if (isSearching) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun JumpPageDialog(
    currentPage: Int,
    pageCount: Int,
    onJump: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember { mutableStateOf((currentPage + 1).toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Go to page") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { s -> input = s.filter { it.isDigit() } },
                singleLine = true,
                label = { Text("1 – $pageCount") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val target = (input.toIntOrNull() ?: (currentPage + 1)) - 1
                    onJump(target)
                },
            ) { Text("Go") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun TextPromptDialog(
    title: String,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                minLines = 2,
                maxLines = 5,
            )
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(text) }, enabled = text.isNotBlank()) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
