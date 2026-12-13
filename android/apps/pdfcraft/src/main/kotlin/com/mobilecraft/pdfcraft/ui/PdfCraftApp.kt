package com.mobilecraft.pdfcraft.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun PdfCraftApp(
    viewModel: PdfViewModel,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var discardDialogOpen by remember { mutableStateOf(false) }
    var pendingInsertAt by remember { mutableIntStateOf(0) }

    val openPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) viewModel.openUri(uri)
    }

    val combineLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.combinePdfUris(uris)
    }

    val imageCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.createFromImageUris(uris)
    }

    val signatureImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) viewModel.importSignatureImageUri(uri)
    }

    val importP12Launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) viewModel.importPkcs12Uri(uri)
    }

    val insertPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) viewModel.insertPagesFromUri(uri, pendingInsertAt)
    }

    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri: Uri? ->
        if (uri != null) viewModel.saveAsToUri(uri)
    }

    val createExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let(viewModel::writePendingExport) ?: viewModel.dismissPendingExport()
        } else {
            viewModel.dismissPendingExport()
        }
    }

    LaunchedEffect(state.pendingExportFile) {
        val pending = state.pendingExportFile ?: return@LaunchedEffect
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = pending.mimeType
            putExtra(Intent.EXTRA_TITLE, pending.suggestedName)
        }
        createExportLauncher.launch(intent)
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatus()
    }

    LaunchedEffect(state.shareIntent) {
        val intent = state.shareIntent ?: return@LaunchedEffect
        context.startActivity(intent)
        viewModel.consumeShareIntent()
    }

    val handleReaderBack: () -> Unit = {
        if (state.doc?.dirty == true) {
            discardDialogOpen = true
        } else {
            viewModel.closeDocument()
        }
    }

    BackHandler(enabled = state.screen != PdfScreen.Home) {
        when (state.screen) {
            PdfScreen.Organizer -> viewModel.closeOrganizer()
            PdfScreen.Reader -> handleReaderBack()
            PdfScreen.Home -> Unit
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding()),
        ) {
            when (state.screen) {
                PdfScreen.Home -> {
                    HomeScreen(
                        recents = state.recents,
                        isLoading = state.isLoading,
                        onOpenPdf = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                        onCombinePdfs = { combineLauncher.launch(arrayOf("application/pdf")) },
                        onCreateFromImages = { imageCreateLauncher.launch(arrayOf("image/*")) },
                        onCreateBlank = { viewModel.createBlankPdf() },
                        onOpenSample = { viewModel.openSamplePdf() },
                        onOpenRecent = { uri -> viewModel.openUri(uri) },
                        onRemoveRecent = { uriStr -> viewModel.removeRecent(uriStr) },
                    )
                }

                PdfScreen.Reader -> {
                    val doc = state.doc
                    if (doc != null) {
                        ReaderScreen(
                            state = state,
                            doc = doc,
                            onBack = handleReaderBack,
                            onJumpToPage = { viewModel.jumpToPage(it) },
                            onCurrentPageChanged = { viewModel.onCurrentPageChanged(it) },
                            onOpenOrganizer = { viewModel.openOrganizer() },
                            onToggleSearch = { viewModel.toggleSearch(it) },
                            onSearchQueryChange = { viewModel.updateSearchQuery(it) },
                            onStepHit = { viewModel.stepSearchHit(it) },
                            onToggleInspector = { viewModel.toggleInspector(it) },
                            onToggleToolsSheet = { viewModel.toggleToolsSheet(it) },
                            onSetAnnotateMode = { viewModel.setAnnotateMode(it) },
                            onSelectAnnotateTool = { viewModel.selectAnnotateTool(it) },
                            onSelectAnnotateColor = { viewModel.selectAnnotateColor(it) },
                            onCommitStroke = { page, pts -> viewModel.commitStroke(page, pts) },
                            onCommitShapeBox = { page, rect -> viewModel.commitShapeBox(page, rect) },
                            onTapNote = { page, nx, ny -> viewModel.requestNoteAt(page, nx, ny) },
                            onSetFillSignMode = { viewModel.setFillSignMode(it) },
                            onSelectFillSignTool = { viewModel.selectFillSignTool(it) },
                            onOpenSignatureManager = { viewModel.toggleSignatureManager(true) },
                            onOpenStampPicker = { viewModel.toggleStampPicker(true) },
                            onFlattenFillSign = { viewModel.flattenFillSign() },
                            onFillSignTap = { page, nx, ny -> viewModel.onFillSignPageTap(page, nx, ny) },
                            onFillSignBoxDrag = { page, rect -> viewModel.onFillSignBoxDrag(page, rect) },
                            onApplyRedactions = { viewModel.applyRedactions() },
                            onClearRedactions = { viewModel.clearRedactions() },
                            onSubmitTextPrompt = { viewModel.submitTextPrompt(it) },
                            onDismissTextPrompt = { viewModel.dismissTextPrompt() },
                            onLinkTap = { link -> viewModel.handleLinkTap(link, context) },
                            onUndo = { viewModel.undo() },
                            onRedo = { viewModel.redo() },
                            onSave = { viewModel.saveInPlace() },
                            onSaveAs = { saveAsLauncher.launch(doc.name) },
                            onShare = { viewModel.shareCurrentDocument("${context.packageName}.fileprovider") },
                            onPrint = { viewModel.printCurrentDocument(context) },
                            onToggleDarkReading = { viewModel.toggleDarkReading() },
                            onCopyPageText = { viewModel.copyCurrentPageText() },
                            renderPage = { p, w, h, prev -> viewModel.loadPageBitmap(p, w, h, prev) },
                        )
                    }
                }

                PdfScreen.Organizer -> {
                    val doc = state.doc
                    if (doc != null) {
                        OrganizerScreen(
                            doc = doc,
                            revision = state.revision,
                            onBack = { viewModel.closeOrganizer() },
                            onRotatePages = { viewModel.rotatePages(it, 90) },
                            onInsertBlank = { viewModel.insertBlankPage(it) },
                            onInsertPdf = { at ->
                                pendingInsertAt = at
                                insertPdfLauncher.launch(arrayOf("application/pdf"))
                            },
                            onMovePage = { from, to -> viewModel.movePage(from, to) },
                            onDuplicatePages = { viewModel.duplicatePages(it) },
                            onReversePages = { viewModel.reversePages(it) },
                            onSplitPdf = { pagesPerPart -> viewModel.splitPdfParts(pagesPerPart) },
                            onExtractPages = { pages -> viewModel.prepareExtractPages(pages) },
                            onDeletePages = { viewModel.deletePages(it) },
                            onOpenPage = { page ->
                                viewModel.closeOrganizer()
                                viewModel.jumpToPage(page)
                            },
                            renderThumbnail = { p, w, h, prev -> viewModel.loadPageBitmap(p, w, h, prev) },
                        )
                    }
                }
            }
        }
    }

    val activeDoc = state.doc

    if (state.signatureManagerOpen) {
        SignatureManagerSheet(
            savedSignatures = state.savedSignatures,
            activeSignatureId = state.activeSignatureId,
            onSelect = { viewModel.selectActiveSignature(it) },
            onDelete = { viewModel.deleteSavedSignature(it) },
            onSaveDrawn = { label, strokes, argb -> viewModel.saveDrawnSignature(label, strokes, argb) },
            onSaveTyped = { text, argb -> viewModel.saveTypedSignature(text, argb) },
            onPickImage = { signatureImageLauncher.launch(arrayOf("image/png", "image/jpeg")) },
            onDismiss = { viewModel.toggleSignatureManager(false) },
        )
    }

    if (state.stampPickerOpen) {
        StampPickerSheet(
            selectedStamp = state.selectedStamp,
            onSelect = { viewModel.selectStampPreset(it) },
            onDismiss = { viewModel.toggleStampPicker(false) },
        )
    }

    state.pendingDigitalSign?.let { pending ->
        DigitalSignDialog(
            pending = pending,
            digitalIds = state.savedDigitalIds,
            signatures = state.signatures,
            hasSavedGraphic = state.activeSignatureId != null,
            onImportP12 = { importP12Launcher.launch(arrayOf("*/*")) },
            onCreateSelfSigned = { cn, org, email, pw -> viewModel.createSelfSignedDigitalId(cn, org, email, pw) },
            onDeleteId = { viewModel.deleteDigitalId(it) },
            onSignPdf = { idEntry, pw, field, page, rect, reason, location, useGraphic ->
                viewModel.signPdfWithDigitalId(idEntry, pw, field, page, rect, reason, location, useGraphic)
            },
            onDismiss = { viewModel.dismissDigitalSignDialog() },
        )
    }

    if (state.inspectorOpen && activeDoc != null) {
        InspectorSheet(
            doc = activeDoc,
            currentPage = state.currentPage,
            comments = state.comments,
            signatures = state.signatures,
            layers = state.layers,
            onJumpToPage = { page ->
                viewModel.toggleInspector(false)
                viewModel.jumpToPage(page)
            },
            onAddBookmark = { title, page -> viewModel.addBookmark(title, page) },
            onRenameBookmark = { path, title -> viewModel.renameBookmark(path, title) },
            onDeleteBookmark = { path -> viewModel.deleteBookmark(path) },
            onUpdateCommentText = { page, idx, text -> viewModel.updateCommentText(page, idx, text) },
            onReplyComment = { page, idx, text -> viewModel.replyComment(page, idx, text) },
            onDeleteComment = { page, idx -> viewModel.deleteComment(page, idx) },
            onToggleHideComments = { hide -> viewModel.setHideComments(hide) },
            onOpenDigitalSign = { field -> viewModel.openDigitalSignDialog(preselectedField = field) },
            onToggleLayer = { idx, visible -> viewModel.setLayerVisible(idx, visible) },
            onResetLayers = { viewModel.resetLayers() },
            onDismiss = { viewModel.toggleInspector(false) },
        )
    }

    if (state.toolsSheetOpen && activeDoc != null) {
        ToolsHubSheet(
            doc = activeDoc,
            onOpenFillSign = { viewModel.setFillSignMode(true) },
            onOpenDigitalSign = { viewModel.openDigitalSignDialog() },
            onOpenForms = { viewModel.toggleFormsSheet(true) },
            onOpenWatermark = { viewModel.toggleWatermarkDialog(true) },
            onOpenHeaderFooter = { viewModel.toggleHeaderFooterDialog(true) },
            onSelectRedact = {
                viewModel.selectAnnotateTool(AnnotateTool.Redact)
                viewModel.setAnnotateMode(true)
            },
            onOpenSecurity = { viewModel.toggleSecurityDialog(true) },
            onOptimize = { viewModel.runOptimizePdf() },
            onFlattenAll = { viewModel.flattenDocument(comments = true, fields = true) },
            onSanitize = { viewModel.sanitizeDocument() },
            onOpenExport = { viewModel.toggleExportSheet(true) },
            onPrint = { viewModel.printCurrentDocument(context) },
            onDismiss = { viewModel.toggleToolsSheet(false) },
        )
    }

    if (state.formsSheetOpen) {
        FormsSheet(
            fields = state.formFields,
            onUpdateField = { name, kind, txt, checked, choices ->
                viewModel.setFieldValue(name, kind, txt, checked, choices)
            },
            onResetForm = { viewModel.resetForm() },
            onFlattenForms = { viewModel.flattenDocument(comments = false, fields = true) },
            onDismiss = { viewModel.toggleFormsSheet(false) },
        )
    }

    if (state.securityDialogOpen) {
        SecurityDialog(
            security = state.securityInfo,
            onProtect = { openPw, permPw, printMode, changesMode, copy ->
                viewModel.protectDocument(openPw, permPw, printMode, changesMode, copy)
            },
            onUnlockOwner = { pw -> viewModel.unlockOwner(pw) },
            onRemoveProtection = { viewModel.removeProtection() },
            onDismiss = { viewModel.toggleSecurityDialog(false) },
        )
    }

    if (state.watermarkDialogOpen && activeDoc != null) {
        WatermarkDialog(
            hasWatermark = activeDoc.hasWatermark,
            onApply = { text, opacity, angle, behind -> viewModel.addWatermark(text, opacity, angle, behind) },
            onRemove = { viewModel.removeMarks("watermark") },
            onDismiss = { viewModel.toggleWatermarkDialog(false) },
        )
    }

    if (state.headerFooterDialogOpen && activeDoc != null) {
        HeaderFooterDialog(
            hasHeaderFooter = activeDoc.hasHeaderFooter,
            onApply = { hc, fl, fc, fr -> viewModel.addHeaderFooter(hc, fl, fc, fr) },
            onRemove = { viewModel.removeMarks("headerFooter") },
            onDismiss = { viewModel.toggleHeaderFooterDialog(false) },
        )
    }

    if (state.exportSheetOpen) {
        ExportFormatSheet(
            currentPage = state.currentPage,
            onSelectFormat = { fmt -> viewModel.exportAs(fmt) },
            onDismiss = { viewModel.toggleExportSheet(false) },
        )
    }

    state.optimizePreview?.let { preview ->
        OptimizeResultDialog(
            preview = preview,
            onSaveOptimized = { viewModel.saveOptimizedCopy() },
            onDismiss = { viewModel.dismissOptimizePreview() },
        )
    }

    state.pendingPassword?.let { pending ->
        PasswordPromptDialog(
            name = pending.name,
            wrongAttempt = pending.wrongAttempt,
            onSubmit = { viewModel.submitPassword(it) },
            onDismiss = { viewModel.dismissPassword() },
        )
    }

    if (discardDialogOpen) {
        val doc = state.doc
        AlertDialog(
            onDismissRequest = { discardDialogOpen = false },
            title = { Text("Unsaved changes") },
            text = { Text("Save edits before closing ${doc?.name ?: "document"}?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        discardDialogOpen = false
                        if (state.canWriteUri) {
                            viewModel.saveInPlace()
                        } else if (doc != null) {
                            saveAsLauncher.launch(doc.name)
                        }
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        discardDialogOpen = false
                        viewModel.closeDocument()
                    },
                ) { Text("Discard") }
            },
        )
    }
}

@Composable
private fun PasswordPromptDialog(
    name: String,
    wrongAttempt: Boolean,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(name) },
        text = {
            Column {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    isError = wrongAttempt,
                    supportingText = if (wrongAttempt) {
                        { Text("Incorrect password") }
                    } else {
                        null
                    },
                    visualTransformation = PasswordVisualTransformation(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(password) }, enabled = password.isNotEmpty()) {
                Text("Unlock")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
