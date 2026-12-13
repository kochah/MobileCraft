package com.mobilecraft.pdfcraft.ui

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

    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri: Uri? ->
        if (uri != null) viewModel.saveAsToUri(uri)
    }

    val extractSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri: Uri? ->
        if (uri != null) viewModel.writePendingExtract(uri)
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
                            onToggleOutline = { viewModel.toggleOutlineSheet(it) },
                            onSetAnnotateMode = { viewModel.setAnnotateMode(it) },
                            onSelectTool = { viewModel.selectAnnotateTool(it) },
                            onSelectColor = { viewModel.selectAnnotateColor(it) },
                            onCommitStroke = { page, pts -> viewModel.commitStroke(page, pts) },
                            onTapNote = { page, nx, ny -> viewModel.requestNoteAt(page, nx, ny) },
                            onSubmitNote = { viewModel.submitNote(it) },
                            onDismissNote = { viewModel.dismissNoteDialog() },
                            onUndo = { viewModel.undo() },
                            onRedo = { viewModel.redo() },
                            onSave = { viewModel.saveInPlace() },
                            onSaveAs = { saveAsLauncher.launch(doc.name) },
                            onShare = { viewModel.shareCurrentDocument("${context.packageName}.fileprovider") },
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
                            onMovePage = { from, to -> viewModel.movePage(from, to) },
                            onExtractPages = { pages ->
                                val base = doc.name.removeSuffix(".pdf")
                                viewModel.prepareExtractPages(pages) {
                                    extractSaveLauncher.launch("${base}_extracted.pdf")
                                }
                            },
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
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        discardDialogOpen = false
                        viewModel.closeDocument()
                    },
                ) {
                    Text("Discard")
                }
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
