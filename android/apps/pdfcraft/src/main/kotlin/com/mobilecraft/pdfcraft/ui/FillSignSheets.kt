package com.mobilecraft.pdfcraft.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Approval
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobilecraft.pdfcraft.engine.SavedDigitalIdEntry
import com.mobilecraft.pdfcraft.engine.SavedSignatureEntry
import com.mobilecraft.pdfcraft.engine.SignatureItem

@Composable
fun FillSignToolbar(
    tool: FillSignTool,
    hasActiveSignature: Boolean,
    canUndo: Boolean,
    onSelectTool: (FillSignTool) -> Unit,
    onOpenSignatureManager: () -> Unit,
    onOpenStampPicker: () -> Unit,
    onFlatten: () -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FillSignTool.entries.forEach { entry ->
                    FilterChip(
                        selected = tool == entry,
                        onClick = {
                            if (entry == FillSignTool.Signature && tool == FillSignTool.Signature) {
                                onOpenSignatureManager()
                            } else if (entry == FillSignTool.Stamp && tool == FillSignTool.Stamp) {
                                onOpenStampPicker()
                            } else {
                                onSelectTool(entry)
                            }
                        },
                        label = { Text(entry.label) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onOpenSignatureManager) {
                        Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(if (hasActiveSignature) "Signatures" else "New Signature")
                    }
                    IconButton(onClick = onFlatten) {
                        Icon(Icons.Rounded.LayersClear, contentDescription = "Flatten signatures")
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignatureManagerSheet(
    savedSignatures: List<SavedSignatureEntry>,
    activeSignatureId: String?,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit,
    onSaveDrawn: (String, List<List<List<Double>>>, Long) -> Unit,
    onSaveTyped: (String, Long) -> Unit,
    onPickImage: () -> Unit,
    onDismiss: () -> Unit,
) {
    var tab by remember { mutableIntStateOf(if (savedSignatures.isEmpty()) 1 else 0) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Saved") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Draw") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Type") })
                Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("Image") })
            }

            when (tab) {
                0 -> {
                    if (savedSignatures.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("No saved signatures", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(savedSignatures, key = { it.id }) { entry ->
                                val selected = entry.id == activeSignatureId
                                Surface(
                                    onClick = { onSelect(entry.id) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                    },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        if (entry.kind == "drawn" && entry.strokes.isNotEmpty()) {
                                            Canvas(
                                                modifier = Modifier
                                                    .size(width = 120.dp, height = 42.dp)
                                                    .background(Color.White, RoundedCornerShape(8.dp))
                                                    .padding(4.dp),
                                            ) {
                                                val ink = Color(entry.colorArgb)
                                                for (stroke in entry.strokes) {
                                                    if (stroke.size >= 2) {
                                                        val p = Path().apply {
                                                            moveTo((stroke[0][0] * size.width).toFloat(), (stroke[0][1] * size.height).toFloat())
                                                            for (i in 1 until stroke.size) {
                                                                lineTo((stroke[i][0] * size.width).toFloat(), (stroke[i][1] * size.height).toFloat())
                                                            }
                                                        }
                                                        drawPath(p, ink, style = Stroke(3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                                    }
                                                }
                                            }
                                        } else if (entry.kind == "typed") {
                                            Text(
                                                text = entry.typedText,
                                                fontFamily = FontFamily.Serif,
                                                fontStyle = FontStyle.Italic,
                                                fontSize = 22.sp,
                                                color = Color(entry.colorArgb),
                                            )
                                        } else {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(Icons.Rounded.Image, contentDescription = null)
                                                Text(entry.label)
                                            }
                                        }
                                        IconButton(onClick = { onDelete(entry.id) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    val strokes = remember { mutableStateListOf<List<Pair<Float, Float>>>() }
                    val currentStroke = remember { mutableStateListOf<Pair<Float, Float>>() }
                    var inkColor by remember { mutableLongStateOf(0xFF141824) }
                    val inkPalette = listOf(0xFF141824L, 0xFF0E3E99L, 0xFFB71C1CL)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            val w = size.width.toFloat().coerceAtLeast(1f)
                                            val h = size.height.toFloat().coerceAtLeast(1f)
                                            currentStroke.clear()
                                            currentStroke.add((start.x / w).coerceIn(0f, 1f) to (start.y / h).coerceIn(0f, 1f))
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val w = size.width.toFloat().coerceAtLeast(1f)
                                            val h = size.height.toFloat().coerceAtLeast(1f)
                                            currentStroke.add(
                                                (change.position.x / w).coerceIn(0f, 1f) to (change.position.y / h).coerceIn(0f, 1f),
                                            )
                                        },
                                        onDragEnd = {
                                            if (currentStroke.size >= 2) {
                                                strokes.add(currentStroke.toList())
                                            }
                                            currentStroke.clear()
                                        },
                                        onDragCancel = { currentStroke.clear() },
                                    )
                                },
                        ) {
                            val drawColor = Color(inkColor)
                            val allStrokes = strokes + listOf(currentStroke.toList())
                            for (st in allStrokes) {
                                if (st.size >= 2) {
                                    val path = Path().apply {
                                        moveTo(st[0].first * size.width, st[0].second * size.height)
                                        for (i in 1 until st.size) {
                                            lineTo(st[i].first * size.width, st[i].second * size.height)
                                        }
                                    }
                                    drawPath(path, drawColor, style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                inkPalette.forEach { argb ->
                                    val selected = argb == inkColor
                                    Box(
                                        modifier = Modifier
                                            .size(if (selected) 28.dp else 22.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                            .border(
                                                width = if (selected) 2.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.primary else Color.LightGray,
                                                shape = CircleShape,
                                            )
                                            .clickable { inkColor = argb },
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = {
                                    strokes.clear()
                                    currentStroke.clear()
                                }) {
                                    Text("Clear")
                                }
                                Button(
                                    enabled = strokes.isNotEmpty(),
                                    onClick = {
                                        val normalized = strokes.map { s -> s.map { (x, y) -> listOf(x.toDouble(), y.toDouble()) } }
                                        onSaveDrawn("Handwritten", normalized, inkColor)
                                    },
                                ) {
                                    Text("Use")
                                }
                            }
                        }
                    }
                }

                2 -> {
                    var typed by remember { mutableStateOf("") }
                    var inkColor by remember { mutableLongStateOf(0xFF141824) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedTextField(
                            value = typed,
                            onValueChange = { typed = it },
                            label = { Text("Full name (Latin script)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp, horizontal = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = typed.ifBlank { "Signature Preview" },
                                    fontFamily = FontFamily.Serif,
                                    fontStyle = FontStyle.Italic,
                                    fontSize = 28.sp,
                                    color = if (typed.isBlank()) Color.LightGray else Color(inkColor),
                                )
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Button(
                                enabled = typed.trim().isNotEmpty(),
                                onClick = { onSaveTyped(typed, inkColor) },
                            ) {
                                Text("Use")
                            }
                        }
                    }
                }

                3 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(onClick = onPickImage) {
                            Icon(Icons.Rounded.Image, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Choose PNG or JPEG")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StampPickerSheet(
    selectedStamp: StampPreset,
    onSelect: (StampPreset) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Stamps", style = MaterialTheme.typography.titleMedium)
            StampPreset.entries.groupBy { it.group }.forEach { (group, items) ->
                Text(group, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items.forEach { preset ->
                        FilterChip(
                            selected = preset == selectedStamp,
                            onClick = { onSelect(preset) },
                            label = { Text(preset.display) },
                            leadingIcon = { Icon(Icons.Rounded.Approval, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DigitalSignDialog(
    pending: PendingDigitalSign,
    digitalIds: List<SavedDigitalIdEntry>,
    signatures: List<SignatureItem>,
    hasSavedGraphic: Boolean,
    onImportP12: () -> Unit,
    onCreateSelfSigned: (String, String, String, String) -> Unit,
    onDeleteId: (String) -> Unit,
    onSignPdf: (SavedDigitalIdEntry, String, String?, Int, List<Double>?, String, String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val unsignedFields = remember(signatures) { signatures.filter { !it.signed && !it.readOnly } }
    var selectedId by remember(digitalIds) {
        mutableStateOf(digitalIds.firstOrNull()?.id)
    }
    var selectedField by remember(pending.preselectedField, unsignedFields) {
        mutableStateOf(pending.preselectedField ?: unsignedFields.firstOrNull()?.field ?: "")
    }
    var password by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var includeGraphic by remember(hasSavedGraphic) { mutableStateOf(hasSavedGraphic) }
    var createMode by remember(digitalIds) { mutableStateOf(digitalIds.isEmpty()) }

    var newName by remember { mutableStateOf("") }
    var newOrg by remember { mutableStateOf("") }
    var newEmail by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Digital Signature")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!createMode || digitalIds.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { createMode = !createMode },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text(
                                if (createMode) "Saved IDs" else "New ID",
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onImportP12,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(
                            "Import .p12",
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                if (createMode) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newOrg,
                        onValueChange = { newOrg = it },
                        label = { Text("Organization") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newEmail,
                        onValueChange = { newEmail = it },
                        label = { Text("Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newPw,
                        onValueChange = { newPw = it },
                        label = { Text("Password (min 8 chars)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        enabled = newName.trim().isNotEmpty() && newPw.length >= 8,
                        onClick = {
                            onCreateSelfSigned(newName, newOrg, newEmail, newPw)
                            password = newPw
                            createMode = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Create PKCS#12 Digital ID")
                    }
                } else {
                    if (digitalIds.isNotEmpty()) {
                        digitalIds.forEach { id ->
                            val isSel = id.id == selectedId
                            Surface(
                                onClick = { selectedId = id.id },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(id.label, modifier = Modifier.weight(1f))
                                    IconButton(onClick = { onDeleteId(id.id) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove ID", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    if (unsignedFields.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            unsignedFields.forEach { sig ->
                                FilterChip(
                                    selected = selectedField == sig.field,
                                    onClick = { selectedField = sig.field },
                                    label = { Text(sig.field) },
                                )
                            }
                            FilterChip(
                                selected = selectedField.isBlank(),
                                onClick = { selectedField = "" },
                                label = { Text("New field p.${pending.page + 1}") },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Certificate Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Reason") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text("Location") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (hasSavedGraphic) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { includeGraphic = !includeGraphic },
                        ) {
                            Checkbox(checked = includeGraphic, onCheckedChange = { includeGraphic = it })
                            Text("Include signature graphic")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!createMode) {
                val chosen = digitalIds.firstOrNull { it.id == selectedId }
                TextButton(
                    enabled = chosen != null && password.isNotEmpty(),
                    onClick = {
                        chosen?.let {
                            onSignPdf(
                                it,
                                password,
                                selectedField.takeIf { f -> f.isNotBlank() },
                                pending.page,
                                pending.rectNormalized,
                                reason,
                                location,
                                includeGraphic,
                            )
                        }
                    },
                ) {
                    Text("Sign PDF")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
