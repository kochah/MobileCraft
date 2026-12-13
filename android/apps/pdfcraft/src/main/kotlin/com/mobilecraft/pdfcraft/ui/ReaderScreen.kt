package com.mobilecraft.pdfcraft.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import com.mobilecraft.pdfcraft.engine.PageMeta
import com.mobilecraft.pdfcraft.engine.ReaderMath
import com.mobilecraft.pdfcraft.engine.SearchHit
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull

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
    onToggleOutline: (Boolean) -> Unit,
    onSetAnnotateMode: (Boolean) -> Unit,
    onSelectTool: (AnnotateTool) -> Unit,
    onSelectColor: (AnnotateColor) -> Unit,
    onCommitStroke: (Int, List<Pair<Float, Float>>) -> Unit,
    onTapNote: (Int, Float, Float) -> Unit,
    onSubmitNote: (String) -> Unit,
    onDismissNote: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSave: () -> Unit,
    onSaveAs: () -> Unit,
    onShare: () -> Unit,
    onToggleDarkReading: () -> Unit,
    onCopyPageText: () -> Unit,
    renderPage: suspend (Int, Int, Int, Boolean) -> android.graphics.Bitmap?,
) {
    val listState = rememberLazyListState()
    var chromeVisible by remember { mutableStateOf(true) }
    var menuOpen by remember { mutableStateOf(false) }
    var jumpDialogOpen by remember { mutableStateOf(false) }

    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backdropColor),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (!state.annotateMode) {
                        Modifier.pointerInput(doc.docId) {
                            detectTapGestures(
                                onTap = {
                                    if (!state.searchOpen) {
                                        chromeVisible = !chromeVisible
                                    }
                                },
                                onDoubleTap = {
                                    if (zoom > 1.1f) {
                                        zoom = 1f
                                        panX = 0f
                                        panY = 0f
                                    } else {
                                        zoom = ReaderMath.DOUBLE_TAP_ZOOM
                                    }
                                },
                            )
                        }
                    } else {
                        Modifier
                    },
                )
                .then(
                    if (!state.annotateMode) {
                        Modifier.pointerInput(doc.docId) {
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
                userScrollEnabled = !state.annotateMode && zoom <= 1.05f,
                contentPadding = PaddingValues(
                    start = 10.dp,
                    end = 10.dp,
                    top = when {
                        state.searchOpen -> 186.dp
                        chromeVisible -> 114.dp
                        else -> 20.dp
                    },
                    bottom = 96.dp,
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
                    ReaderPageCard(
                        docId = doc.docId,
                        revision = state.revision,
                        pageMeta = pageMeta,
                        viewportWidthPx = viewportWidthPx,
                        viewportHeightPx = viewportHeightPx,
                        zoom = zoom,
                        hits = pageHits,
                        activeHit = activeHit,
                        annotateMode = state.annotateMode,
                        annotateTool = state.annotateTool,
                        annotateColor = state.annotateColor,
                        onCommitStroke = { pts -> onCommitStroke(pageIndex, pts) },
                        onTapNote = { nx, ny -> onTapNote(pageIndex, nx, ny) },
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
                        }
                    },
                    actions = {
                        IconButton(onClick = { onToggleSearch(!state.searchOpen) }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Search")
                        }
                        IconButton(onClick = { onToggleOutline(true) }) {
                            Icon(Icons.AutoMirrored.Rounded.List, contentDescription = "Outline")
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
            }
        }

        if (state.annotateMode) {
            AnnotateToolbar(
                tool = state.annotateTool,
                color = state.annotateColor,
                canUndo = doc.canUndo,
                onSelectTool = onSelectTool,
                onSelectColor = onSelectColor,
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
                        text = "${state.currentPage + 1} / ${doc.pageCount.coerceAtLeast(1)}",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
                IconButton(
                    onClick = {
                        zoom = 1f
                        panX = 0f
                        panY = 0f
                        onSetAnnotateMode(true)
                    },
                    enabled = doc.editable,
                ) {
                    Icon(Icons.Rounded.Brush, contentDescription = "Annotate")
                }
                IconButton(onClick = onOpenOrganizer) {
                    Icon(Icons.Rounded.GridView, contentDescription = "Organize")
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

    state.pendingNote?.let {
        NoteTextDialog(
            onSubmit = onSubmitNote,
            onDismiss = onDismissNote,
        )
    }

    if (state.outlineSheetOpen) {
        OutlineAndInfoSheet(
            doc = doc,
            onJumpToPage = { page ->
                onToggleOutline(false)
                onJumpToPage(page)
            },
            onDismiss = { onToggleOutline(false) },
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
    annotateMode: Boolean,
    annotateTool: AnnotateTool,
    annotateColor: AnnotateColor,
    onCommitStroke: (List<Pair<Float, Float>>) -> Unit,
    onTapNote: (Float, Float) -> Unit,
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
        Box(modifier = Modifier.fillMaxSize()) {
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
                        val boxColor = if (isActive) {
                            Color(0x88FF6D00)
                        } else {
                            Color(0x55FFEB3B)
                        }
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

            if (annotateMode) {
                AnnotatePageOverlay(
                    tool = annotateTool,
                    color = annotateColor,
                    onCommitStroke = onCommitStroke,
                    onTapNote = onTapNote,
                )
            }
        }
    }
}

@Composable
private fun AnnotatePageOverlay(
    tool: AnnotateTool,
    color: AnnotateColor,
    onCommitStroke: (List<Pair<Float, Float>>) -> Unit,
    onTapNote: (Float, Float) -> Unit,
) {
    val activeStroke = remember { mutableStateListOf<Pair<Float, Float>>() }
    val strokeColor = Color(color.argb).copy(alpha = if (tool == AnnotateTool.Highlight) 0.38f else 0.95f)

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (tool == AnnotateTool.Note) {
                    Modifier.pointerInput(tool) {
                        detectTapGestures { offset ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            onTapNote((offset.x / w).coerceIn(0f, 1f), (offset.y / h).coerceIn(0f, 1f))
                        }
                    }
                } else {
                    Modifier.pointerInput(tool, color) {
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
                            onDragCancel = {
                                activeStroke.clear()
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
                color = strokeColor,
                style = Stroke(
                    width = if (tool == AnnotateTool.Highlight) 24f else 5f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = tool == AnnotateTool.Highlight,
                    onClick = { onSelectTool(AnnotateTool.Highlight) },
                    label = { Text("Highlight") },
                    leadingIcon = { Icon(Icons.Rounded.Highlight, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
                FilterChip(
                    selected = tool == AnnotateTool.Ink,
                    onClick = { onSelectTool(AnnotateTool.Ink) },
                    label = { Text("Pen") },
                    leadingIcon = { Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
                FilterChip(
                    selected = tool == AnnotateTool.Note,
                    onClick = { onSelectTool(AnnotateTool.Note) },
                    label = { Text("Note") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.StickyNote2, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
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
                    TextButton(onClick = onDone) {
                        Text("Done")
                    }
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
            ) {
                Text("Go")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun NoteTextDialog(
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add note") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Note") },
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OutlineAndInfoSheet(
    doc: DocSummary,
    onJumpToPage: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Outline") },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Info") },
                )
            }
            if (selectedTab == 0) {
                if (doc.outline.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("No outline", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 8.dp),
                    ) {
                        itemsIndexed(doc.outline) { _, node ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = node.page != null) {
                                        node.page?.let(onJumpToPage)
                                    }
                                    .padding(
                                        start = (16 + node.level.coerceAtMost(4) * 16).dp,
                                        end = 16.dp,
                                        top = 12.dp,
                                        bottom = 12.dp,
                                    ),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = node.title,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                node.page?.let { p ->
                                    Text(
                                        text = "${p + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    InfoRow("Pages", "${doc.pageCount}")
                    InfoRow("PDF Version", doc.pdfVersion.ifBlank { "-" })
                    InfoRow("Size", formatByteCount(doc.fileSize))
                    doc.title?.takeIf { it.isNotBlank() }?.let { InfoRow("Title", it) }
                    doc.author?.takeIf { it.isNotBlank() }?.let { InfoRow("Author", it) }
                    if (doc.encrypted) InfoRow("Security", "Encrypted")
                    doc.readOnlyReason?.let { InfoRow("Access", it) }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun formatByteCount(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}
