package com.mobilecraft.pdfcraft.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mobilecraft.pdfcraft.engine.DocSummary
import com.mobilecraft.pdfcraft.engine.PageMeta

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrganizerScreen(
    doc: DocSummary,
    revision: Long,
    onBack: () -> Unit,
    onRotatePages: (List<Int>) -> Unit,
    onInsertBlank: (Int) -> Unit,
    onInsertPdf: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onDuplicatePages: (List<Int>) -> Unit,
    onReversePages: (List<Int>) -> Unit,
    onSplitPdf: (Int) -> Unit,
    onExtractPages: (List<Int>) -> Unit,
    onDeletePages: (List<Int>) -> Unit,
    onOpenPage: (Int) -> Unit,
    renderThumbnail: suspend (Int, Int, Int, Boolean) -> Bitmap?,
) {
    var selected by remember(doc.docId, doc.pageCount) { mutableStateOf(emptySet<Int>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var splitDialogOpen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    val targets = selected.sorted()
    val insertAt = targets.maxOrNull()?.plus(1) ?: doc.pageCount

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Text(
                        text = if (selected.isEmpty()) "${doc.pageCount} pages" else "${selected.size} selected",
                    )
                },
                actions = {
                    if (selected.isNotEmpty()) {
                        TextButton(onClick = { selected = emptySet() }) {
                            Text("Clear")
                        }
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "More")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Insert PDF") },
                                leadingIcon = { Icon(Icons.Rounded.NoteAdd, contentDescription = null) },
                                enabled = doc.editable,
                                onClick = {
                                    menuOpen = false
                                    onInsertPdf(insertAt)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Duplicate") },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                enabled = doc.editable && targets.isNotEmpty(),
                                onClick = {
                                    menuOpen = false
                                    onDuplicatePages(targets)
                                    selected = emptySet()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Reverse Order") },
                                leadingIcon = { Icon(Icons.Rounded.SwapVert, contentDescription = null) },
                                enabled = doc.editable && doc.pageCount >= 2,
                                onClick = {
                                    menuOpen = false
                                    onReversePages(targets)
                                    selected = emptySet()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Split PDF…") },
                                leadingIcon = { Icon(Icons.Rounded.CallSplit, contentDescription = null) },
                                enabled = doc.pageCount >= 2,
                                onClick = {
                                    menuOpen = false
                                    splitDialogOpen = true
                                },
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val single = targets.singleOrNull()
                    IconButton(
                        onClick = { onRotatePages(targets) },
                        enabled = doc.editable && targets.isNotEmpty(),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotate")
                    }
                    IconButton(
                        onClick = { onInsertBlank(insertAt) },
                        enabled = doc.editable,
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Insert blank")
                    }
                    IconButton(
                        onClick = {
                            if (single != null && single > 0) {
                                onMovePage(single, single - 1)
                                selected = setOf(single - 1)
                            }
                        },
                        enabled = doc.editable && single != null && single > 0,
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move back")
                    }
                    IconButton(
                        onClick = {
                            if (single != null && single < doc.pageCount - 1) {
                                onMovePage(single, single + 1)
                                selected = setOf(single + 1)
                            }
                        },
                        enabled = doc.editable && single != null && single < doc.pageCount - 1,
                    ) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move forward")
                    }
                    IconButton(
                        onClick = { onExtractPages(targets) },
                        enabled = targets.isNotEmpty(),
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = "Extract")
                    }
                    IconButton(
                        onClick = { confirmDelete = true },
                        enabled = doc.editable && targets.isNotEmpty() && targets.size < doc.pageCount,
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete")
                    }
                }
            }
        },
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 152.dp),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            itemsIndexed(
                items = doc.pages,
                key = { index, _ -> "${doc.docId}_thumb_$index" },
            ) { index, pageMeta ->
                val isSelected = selected.contains(index)
                ThumbnailCard(
                    docId = doc.docId,
                    revision = revision,
                    pageMeta = pageMeta,
                    selected = isSelected,
                    onToggleSelect = {
                        selected = if (isSelected) selected - index else selected + index
                    },
                    onOpen = { onOpenPage(index) },
                    renderThumbnail = renderThumbnail,
                )
            }
        }
    }

    if (confirmDelete) {
        val count = selected.size
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete $count ${if (count == 1) "page" else "pages"}?") },
            text = { Text("Selected pages will be removed from the document.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        selected = emptySet()
                        onDeletePages(targets)
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }

    if (splitDialogOpen) {
        var perPart by remember { mutableStateOf("1") }
        AlertDialog(
            onDismissRequest = { splitDialogOpen = false },
            title = { Text("Split PDF") },
            text = {
                OutlinedTextField(
                    value = perPart,
                    onValueChange = { s -> perPart = s.filter { it.isDigit() } },
                    label = { Text("Pages per file (ZIP)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = {
                val n = perPart.toIntOrNull()?.coerceAtLeast(1) ?: 1
                TextButton(onClick = {
                    splitDialogOpen = false
                    onSplitPdf(n)
                }) { Text("Split") }
            },
            dismissButton = {
                TextButton(onClick = { splitDialogOpen = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ThumbnailCard(
    docId: Long,
    revision: Long,
    pageMeta: PageMeta,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onOpen: () -> Unit,
    renderThumbnail: suspend (Int, Int, Int, Boolean) -> Bitmap?,
) {
    val ratio = (pageMeta.width / pageMeta.height.coerceAtLeast(1f)).coerceIn(0.45f, 2.0f)
    val bitmap by produceState<Bitmap?>(
        initialValue = null,
        key1 = docId,
        key2 = revision,
        key3 = "thumb_${pageMeta.index}",
    ) {
        value = renderThumbnail(pageMeta.index, 360, 520, true)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White)
                .border(
                    width = if (selected) 3.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(10.dp),
                )
                .clickable(onClick = onToggleSelect),
        ) {
            val bmp = bitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Page ${pageMeta.label}",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }

            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        Surface(
            onClick = onOpen,
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        ) {
            Text(
                text = pageMeta.label,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
    }
}
