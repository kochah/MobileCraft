package com.mobilecraft.pdfcraft.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DynamicForm
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Reply
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobilecraft.pdfcraft.engine.CommentItem
import com.mobilecraft.pdfcraft.engine.DocSummary
import com.mobilecraft.pdfcraft.engine.FormFieldItem
import com.mobilecraft.pdfcraft.engine.LayerItem
import com.mobilecraft.pdfcraft.engine.SecurityInfo
import com.mobilecraft.pdfcraft.engine.SignatureItem
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsHubSheet(
    doc: DocSummary,
    onOpenFillSign: () -> Unit,
    onOpenDigitalSign: () -> Unit,
    onOpenForms: () -> Unit,
    onOpenWatermark: () -> Unit,
    onOpenHeaderFooter: () -> Unit,
    onSelectRedact: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOptimize: () -> Unit,
    onFlattenAll: () -> Unit,
    onSanitize: () -> Unit,
    onOpenExport: () -> Unit,
    onPrint: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirmFlatten by remember { mutableStateOf(false) }
    var confirmSanitize by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("PDF Tools", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))

            ToolActionRow(
                icon = Icons.Rounded.Edit,
                title = "Fill & Sign",
                enabled = doc.editable,
                onClick = {
                    onDismiss()
                    onOpenFillSign()
                },
            )
            ToolActionRow(
                icon = Icons.Rounded.VerifiedUser,
                title = "Digital Signature (.p12)",
                badge = if (doc.signatureCount > 0) "${doc.signatureCount}" else null,
                enabled = doc.editable,
                onClick = {
                    onDismiss()
                    onOpenDigitalSign()
                },
            )
            ToolActionRow(
                icon = Icons.Rounded.DynamicForm,
                title = "Interactive Forms",
                badge = if (doc.formFieldCount > 0) "${doc.formFieldCount}" else null,
                enabled = doc.editable && doc.formFieldCount > 0,
                onClick = {
                    onDismiss()
                    onOpenForms()
                },
            )
            ToolActionRow(
                icon = Icons.Rounded.WaterDrop,
                title = "Watermark",
                badge = if (doc.hasWatermark) "Active" else null,
                enabled = doc.editable,
                onClick = {
                    onDismiss()
                    onOpenWatermark()
                },
            )
            ToolActionRow(
                icon = Icons.Rounded.ViewAgenda,
                title = "Header & Footer",
                badge = if (doc.hasHeaderFooter) "Active" else null,
                enabled = doc.editable,
                onClick = {
                    onDismiss()
                    onOpenHeaderFooter()
                },
            )
            ToolActionRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "Redact Area",
                badge = if (doc.redactionCount > 0) "${doc.redactionCount}" else null,
                enabled = doc.editable,
                onClick = {
                    onDismiss()
                    onSelectRedact()
                },
            )
            ToolActionRow(
                icon = Icons.Rounded.Security,
                title = "Password & Security",
                badge = if (doc.encrypted) "Protected" else null,
                enabled = doc.editable,
                onClick = {
                    onDismiss()
                    onOpenSecurity()
                },
            )
            ToolActionRow(
                icon = Icons.Rounded.Compress,
                title = "Reduce File Size",
                enabled = doc.editable && !doc.isSigned,
                onClick = {
                    onDismiss()
                    onOptimize()
                },
            )
            ToolActionRow(
                icon = Icons.Rounded.LayersClear,
                title = "Flatten Comments & Forms",
                enabled = doc.editable && (doc.commentCount > 0 || doc.formFieldCount > 0),
                onClick = { confirmFlatten = true },
            )
            ToolActionRow(
                icon = Icons.Rounded.CleaningServices,
                title = "Sanitize Hidden Data",
                enabled = doc.editable && !doc.isSigned,
                onClick = { confirmSanitize = true },
            )
            ToolActionRow(
                icon = Icons.Rounded.FileDownload,
                title = "Export (Word, HTML, Image…)",
                enabled = true,
                onClick = {
                    onDismiss()
                    onOpenExport()
                },
            )
            ToolActionRow(
                icon = Icons.Rounded.Print,
                title = "Print",
                enabled = doc.allowsPrinting,
                onClick = {
                    onDismiss()
                    onPrint()
                },
            )
        }
    }

    if (confirmFlatten) {
        AlertDialog(
            onDismissRequest = { confirmFlatten = false },
            title = { Text("Flatten document?") },
            text = { Text("Comments and form fields will become permanent page artwork.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmFlatten = false
                        onDismiss()
                        onFlattenAll()
                    },
                ) { Text("Flatten") }
            },
            dismissButton = {
                TextButton(onClick = { confirmFlatten = false }) { Text("Cancel") }
            },
        )
    }

    if (confirmSanitize) {
        AlertDialog(
            onDismissRequest = { confirmSanitize = false },
            title = { Text("Sanitize document?") },
            text = { Text("All hidden metadata, comments, and unused objects will be permanently stripped on save.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmSanitize = false
                        onDismiss()
                        onSanitize()
                    },
                ) { Text("Sanitize") }
            },
            dismissButton = {
                TextButton(onClick = { confirmSanitize = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ToolActionRow(
    icon: ImageVector,
    title: String,
    badge: String? = null,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (enabled) 0.45f else 0.18f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.weight(1f),
            )
            badge?.let {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormsSheet(
    fields: List<FormFieldItem>,
    onUpdateField: (String, String, String?, Boolean?, List<String>) -> Unit,
    onResetForm: () -> Unit,
    onFlattenForms: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Form Fields", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = onResetForm) { Text("Reset") }
                    TextButton(onClick = {
                        onFlattenForms()
                        onDismiss()
                    }) { Text("Flatten") }
                }
            }

            if (fields.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("No form fields", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(fields, key = { it.name }) { field ->
                        when (field.kind) {
                            "checkbox" -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(field.name, modifier = Modifier.weight(1f))
                                    Switch(
                                        checked = field.checked,
                                        enabled = !field.readOnly,
                                        onCheckedChange = { checked ->
                                            onUpdateField(field.name, "checkbox", null, checked, emptyList())
                                        },
                                    )
                                }
                            }
                            "radio" -> {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(field.name, style = MaterialTheme.typography.labelLarge)
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        field.radioOptions.forEach { opt ->
                                            FilterChip(
                                                selected = field.value == opt,
                                                enabled = !field.readOnly,
                                                onClick = { onUpdateField(field.name, "radio", opt, null, emptyList()) },
                                                label = { Text(opt) },
                                            )
                                        }
                                    }
                                }
                            }
                            "combo", "list" -> {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(field.name, style = MaterialTheme.typography.labelLarge)
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        field.options.forEach { opt ->
                                            FilterChip(
                                                selected = field.value == opt.export,
                                                enabled = !field.readOnly,
                                                onClick = {
                                                    onUpdateField(field.name, field.kind, opt.export, null, listOf(opt.export))
                                                },
                                                label = { Text(opt.label) },
                                            )
                                        }
                                    }
                                }
                            }
                            "signature" -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(field.name, style = MaterialTheme.typography.bodyMedium)
                                    Text("Signature field", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            else -> {
                                var text by remember(field.name, field.value) { mutableStateOf(field.value) }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OutlinedTextField(
                                        value = text,
                                        onValueChange = { text = it },
                                        label = { Text(field.name) },
                                        enabled = !field.readOnly,
                                        singleLine = !field.multiline,
                                        visualTransformation = if (field.password) {
                                            PasswordVisualTransformation()
                                        } else {
                                            androidx.compose.ui.text.input.VisualTransformation.None
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        enabled = !field.readOnly && text != field.value,
                                        onClick = { onUpdateField(field.name, "text", text, null, emptyList()) },
                                    ) {
                                        Text("Apply")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InspectorSheet(
    doc: DocSummary,
    currentPage: Int,
    comments: List<CommentItem>,
    signatures: List<SignatureItem>,
    layers: List<LayerItem>,
    onJumpToPage: (Int) -> Unit,
    onAddBookmark: (String, Int) -> Unit,
    onRenameBookmark: (List<Int>, String) -> Unit,
    onDeleteBookmark: (List<Int>) -> Unit,
    onUpdateCommentText: (Int, Int, String) -> Unit,
    onReplyComment: (Int, Int, String) -> Unit,
    onDeleteComment: (Int, Int) -> Unit,
    onToggleHideComments: (Boolean) -> Unit,
    onOpenDigitalSign: (String?) -> Unit,
    onToggleLayer: (Int, Boolean) -> Unit,
    onResetLayers: () -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var bookmarkAddOpen by remember { mutableStateOf(false) }
    var bookmarkRenameTarget by remember { mutableStateOf<Pair<List<Int>, String>?>(null) }
    var commentEditTarget by remember { mutableStateOf<CommentItem?>(null) }
    var commentReplyTarget by remember { mutableStateOf<CommentItem?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Outline") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Comments") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Signatures") })
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Info") })
            }

            when (selectedTab) {
                0 -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (doc.editable) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(onClick = { bookmarkAddOpen = true }) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Bookmark p.${currentPage + 1}")
                                }
                            }
                        }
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 360.dp),
                                contentPadding = PaddingValues(vertical = 4.dp),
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
                                                end = 8.dp,
                                                top = 8.dp,
                                                bottom = 8.dp,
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
                                                modifier = Modifier.padding(horizontal = 6.dp),
                                            )
                                        }
                                        if (doc.editable && node.path.isNotEmpty()) {
                                            IconButton(
                                                onClick = { bookmarkRenameTarget = node.path to node.title },
                                                modifier = Modifier.size(30.dp),
                                            ) {
                                                Icon(Icons.Rounded.Edit, contentDescription = "Rename bookmark", modifier = Modifier.size(16.dp))
                                            }
                                            IconButton(
                                                onClick = { onDeleteBookmark(node.path) },
                                                modifier = Modifier.size(30.dp),
                                            ) {
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete bookmark", modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${comments.size} items", style = MaterialTheme.typography.labelLarge)
                            TextButton(onClick = { onToggleHideComments(!doc.commentsHidden) }) {
                                Icon(
                                    if (doc.commentsHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.size(4.dp))
                                Text(if (doc.commentsHidden) "Show" else "Hide")
                            }
                        }
                        if (comments.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("No comments", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 360.dp),
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(comments, key = { "${it.page}_${it.index}" }) { item ->
                                    Surface(
                                        onClick = { onJumpToPage(item.page) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                        modifier = Modifier.padding(start = if (item.isReply) 16.dp else 0.dp),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = "${item.subtype} · p.${item.page + 1}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                                if (doc.editable) {
                                                    Row {
                                                        IconButton(
                                                            onClick = { commentEditTarget = item },
                                                            modifier = Modifier.size(28.dp),
                                                        ) {
                                                            Icon(Icons.Rounded.Edit, contentDescription = "Edit comment", modifier = Modifier.size(16.dp))
                                                        }
                                                        if (!item.isReply) {
                                                            IconButton(
                                                                onClick = { commentReplyTarget = item },
                                                                modifier = Modifier.size(28.dp),
                                                            ) {
                                                                Icon(Icons.Rounded.Reply, contentDescription = "Reply", modifier = Modifier.size(16.dp))
                                                            }
                                                        }
                                                        IconButton(
                                                            onClick = { onDeleteComment(item.page, item.index) },
                                                            modifier = Modifier.size(28.dp),
                                                        ) {
                                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                                                        }
                                                    }
                                                }
                                            }
                                            if (item.contents.isNotBlank()) {
                                                Text(item.contents, style = MaterialTheme.typography.bodyMedium)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (doc.editable) {
                            Button(
                                onClick = { onOpenDigitalSign(null) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.VerifiedUser, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text("Sign Document with Digital ID")
                            }
                        }
                        if (signatures.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("No digital signatures", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.heightIn(max = 320.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(signatures, key = { it.field }) { sig ->
                                    val badgeColor = when (sig.status) {
                                        "valid" -> Color(0xFF1B7F3B)
                                        "invalid" -> Color(0xFFC62828)
                                        "unknown" -> Color(0xFFB26A00)
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                        onClick = { sig.page?.let(onJumpToPage) },
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(sig.signer ?: sig.field, style = MaterialTheme.typography.titleSmall)
                                                Text(sig.status.uppercase(), style = MaterialTheme.typography.labelSmall, color = badgeColor)
                                            }
                                            Text(sig.summary, style = MaterialTheme.typography.bodySmall, color = badgeColor)
                                            sig.date?.let {
                                                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            if (!sig.signed && !sig.readOnly && doc.editable) {
                                                TextButton(onClick = { onOpenDigitalSign(sig.field) }) {
                                                    Text("Sign field")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                3 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        InfoRow("Pages", "${doc.pageCount}")
                        InfoRow("PDF Version", doc.pdfVersion.ifBlank { "-" })
                        InfoRow("Size", formatByteCount(doc.fileSize))
                        doc.title?.takeIf { it.isNotBlank() }?.let { InfoRow("Title", it) }
                        doc.author?.takeIf { it.isNotBlank() }?.let { InfoRow("Author", it) }
                        if (doc.encrypted) InfoRow("Security", "Encrypted")
                        doc.readOnlyReason?.let { InfoRow("Access", it) }

                        if (layers.isNotEmpty()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Layers", style = MaterialTheme.typography.titleSmall)
                                TextButton(onClick = onResetLayers) { Text("Reset") }
                            }
                            layers.forEach { layer ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(layer.name, modifier = Modifier.weight(1f))
                                    Switch(
                                        checked = layer.visible,
                                        onCheckedChange = { onToggleLayer(layer.index, it) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (bookmarkAddOpen) {
        SingleLinePromptDialog(
            title = "Add bookmark",
            initial = "Page ${currentPage + 1}",
            confirmLabel = "Add",
            onConfirm = { title ->
                bookmarkAddOpen = false
                onAddBookmark(title, currentPage)
            },
            onDismiss = { bookmarkAddOpen = false },
        )
    }

    bookmarkRenameTarget?.let { (path, current) ->
        SingleLinePromptDialog(
            title = "Rename bookmark",
            initial = current,
            confirmLabel = "Save",
            onConfirm = { next ->
                bookmarkRenameTarget = null
                onRenameBookmark(path, next)
            },
            onDismiss = { bookmarkRenameTarget = null },
        )
    }

    commentEditTarget?.let { target ->
        SingleLinePromptDialog(
            title = "Edit comment",
            initial = target.contents,
            confirmLabel = "Save",
            onConfirm = { text ->
                commentEditTarget = null
                onUpdateCommentText(target.page, target.index, text)
            },
            onDismiss = { commentEditTarget = null },
        )
    }

    commentReplyTarget?.let { target ->
        SingleLinePromptDialog(
            title = "Reply",
            initial = "",
            confirmLabel = "Reply",
            onConfirm = { text ->
                commentReplyTarget = null
                onReplyComment(target.page, target.index, text)
            },
            onDismiss = { commentReplyTarget = null },
        )
    }
}

@Composable
private fun SingleLinePromptDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                minLines = 1,
                maxLines = 4,
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value) }, enabled = value.trim().isNotEmpty()) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun SecurityDialog(
    security: SecurityInfo?,
    onProtect: (String, String, String, String, Boolean) -> Unit,
    onUnlockOwner: (String) -> Unit,
    onRemoveProtection: () -> Unit,
    onDismiss: () -> Unit,
) {
    var openPw by remember { mutableStateOf("") }
    var permPw by remember { mutableStateOf("") }
    var unlockPw by remember { mutableStateOf("") }
    var allowPrint by remember { mutableStateOf(true) }
    var allowCopy by remember { mutableStateOf(false) }
    var allowComments by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Lock, contentDescription = null)
                Text("Security (AES-256)")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InfoRow("Encryption", security?.method ?: "None")
                if (security?.canUnlock == true) {
                    OutlinedTextField(
                        value = unlockPw,
                        onValueChange = { unlockPw = it },
                        label = { Text("Permissions Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        enabled = unlockPw.isNotEmpty(),
                        onClick = { onUnlockOwner(unlockPw) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Unlock Restrictions") }
                } else {
                    OutlinedTextField(
                        value = openPw,
                        onValueChange = { openPw = it },
                        label = { Text("Open Password (optional)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = permPw,
                        onValueChange = { permPw = it },
                        label = { Text("Permissions Password (optional)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { allowPrint = !allowPrint }) {
                        Checkbox(checked = allowPrint, onCheckedChange = { allowPrint = it })
                        Text("Allow printing")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { allowCopy = !allowCopy }) {
                        Checkbox(checked = allowCopy, onCheckedChange = { allowCopy = it })
                        Text("Allow copying")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { allowComments = !allowComments }) {
                        Checkbox(checked = allowComments, onCheckedChange = { allowComments = it })
                        Text("Allow comments & forms")
                    }
                    if (security?.encrypted == true && security.allowsSecurityChange) {
                        OutlinedButton(onClick = onRemoveProtection, modifier = Modifier.fillMaxWidth()) {
                            Text("Remove Protection")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (security?.canUnlock != true) {
                TextButton(
                    enabled = openPw.isNotEmpty() || permPw.isNotEmpty(),
                    onClick = {
                        onProtect(
                            openPw,
                            permPw,
                            if (allowPrint) "high" else "none",
                            if (allowComments) "commentFillSign" else "none",
                            allowCopy,
                        )
                    },
                ) { Text("Protect") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
fun WatermarkDialog(
    hasWatermark: Boolean,
    onApply: (String, Double, Double, Boolean) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("CONFIDENTIAL") }
    var opacity by remember { mutableFloatStateOf(0.35f) }
    var rotation by remember { mutableFloatStateOf(45f) }
    var behind by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Watermark") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Opacity ${(opacity * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.1f..1f)
                Text("Angle ${rotation.roundToInt()}°", style = MaterialTheme.typography.labelMedium)
                Slider(value = rotation, onValueChange = { rotation = it }, valueRange = -90f..90f)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { behind = !behind }) {
                    Checkbox(checked = behind, onCheckedChange = { behind = it })
                    Text("Behind page content")
                }
                if (hasWatermark) {
                    OutlinedButton(onClick = {
                        onRemove()
                        onDismiss()
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text("Remove Watermark")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = text.trim().isNotEmpty(), onClick = {
                onApply(text.trim(), opacity.toDouble(), rotation.toDouble(), behind)
            }) { Text("Apply") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun HeaderFooterDialog(
    hasHeaderFooter: Boolean,
    onApply: (String, String, String, String) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var headerCenter by remember { mutableStateOf("") }
    var footerLeft by remember { mutableStateOf("<<mm/dd/yyyy>>") }
    var footerCenter by remember { mutableStateOf("<<Page 1 of n>>") }
    var footerRight by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Header & Footer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = headerCenter, onValueChange = { headerCenter = it }, label = { Text("Header") }, singleLine = true)
                OutlinedTextField(value = footerLeft, onValueChange = { footerLeft = it }, label = { Text("Footer Left") }, singleLine = true)
                OutlinedTextField(value = footerCenter, onValueChange = { footerCenter = it }, label = { Text("Footer Center") }, singleLine = true)
                OutlinedTextField(value = footerRight, onValueChange = { footerRight = it }, label = { Text("Footer Right") }, singleLine = true)
                if (hasHeaderFooter) {
                    OutlinedButton(onClick = {
                        onRemove()
                        onDismiss()
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text("Remove Header & Footer")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = listOf(headerCenter, footerLeft, footerCenter, footerRight).any { it.trim().isNotEmpty() },
                onClick = { onApply(headerCenter, footerLeft, footerCenter, footerRight) },
            ) { Text("Apply") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportFormatSheet(
    currentPage: Int,
    onSelectFormat: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val formats = listOf(
        "docx" to "Word Document (.docx)",
        "pptx" to "PowerPoint (.pptx)",
        "html" to "Web Page (.html)",
        "rtf" to "Rich Text (.rtf)",
        "md" to "Markdown (.md)",
        "txt" to "Plain Text (.txt)",
        "png" to "Page ${currentPage + 1} Image (.png)",
        "jpeg" to "Page ${currentPage + 1} Photo (.jpg)",
    )
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Export As", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
            formats.forEach { (fmt, label) ->
                Surface(
                    onClick = { onSelectFormat(fmt) },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(label)
                    }
                }
            }
        }
    }
}

@Composable
fun OptimizeResultDialog(
    preview: OptimizePreview,
    onSaveOptimized: () -> Unit,
    onDismiss: () -> Unit,
) {
    val before = formatByteCount(preview.originalBytes)
    val after = formatByteCount(preview.optimizedBytes.size.toLong())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reduced PDF Ready") },
        text = { Text("$before → $after") },
        confirmButton = {
            TextButton(onClick = onSaveOptimized) { Text("Save Copy") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

fun formatByteCount(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}
