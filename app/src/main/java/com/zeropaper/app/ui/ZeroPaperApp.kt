package com.zeropaper.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.zeropaper.app.data.ProjectStore
import com.zeropaper.app.engine.ExportResult
import com.zeropaper.app.engine.ImageMath
import com.zeropaper.app.engine.PdfEngine
import com.zeropaper.app.engine.PdfMath
import com.zeropaper.app.model.CompressionPreset
import com.zeropaper.app.model.ExportConfig
import com.zeropaper.app.model.PageEdits
import com.zeropaper.app.model.PageItem
import com.zeropaper.app.model.PdfPageSize
import com.zeropaper.app.model.PdfProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val SCREEN_HOME = "home"
private const val SCREEN_PROJECT = "project"
private const val SCREEN_PAGE_EDITOR = "page_editor"

@Composable
fun ZeroPaperApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { ProjectStore(context.filesDir) }

    var projects by remember { mutableStateOf<List<PdfProject>>(emptyList()) }
    var projectsLoaded by remember { mutableStateOf(false) }
    var screenKind by rememberSaveable { mutableStateOf(SCREEN_HOME) }
    var activeProjectId by rememberSaveable { mutableStateOf<String?>(null) }
    var activePageId by rememberSaveable { mutableStateOf<String?>(null) }
    var busyMessage by remember { mutableStateOf<String?>(null) }

    // Restorable pending request state across activity recreation (camera/picker/SAF)
    var pendingTargetProjectId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExportProjectId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExportFileName by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExportQuality by rememberSaveable { mutableIntStateOf(CompressionPreset.MEDIUM.jpegQuality) }
    var pendingExportMaxDim by rememberSaveable { mutableIntStateOf(CompressionPreset.MEDIUM.maxDimensionPx) }
    var pendingExportPageSizeName by rememberSaveable { mutableStateOf(PdfPageSize.A4.name) }

    var showExportSheet by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var exportResult by remember { mutableStateOf<ExportResult?>(null) }
    var exportError by remember { mutableStateOf<String?>(null) }

    // Ordered persistence queue so rapid mutations never overwrite newer snapshots on disk
    val saveQueue = remember { Channel<PdfProject>(Channel.UNLIMITED) }
    LaunchedEffect(Unit) {
        projects = withContext(Dispatchers.IO) { store.listProjects() }
        projectsLoaded = true
        for (snapshot in saveQueue) {
            withContext(Dispatchers.IO) { store.saveProject(snapshot) }
        }
    }

    fun refreshProjects() {
        scope.launch {
            projects = withContext(Dispatchers.IO) { store.listProjects() }
            projectsLoaded = true
        }
    }

    fun openHome() {
        screenKind = SCREEN_HOME
        activeProjectId = null
        activePageId = null
    }

    fun openProject(projectId: String) {
        screenKind = SCREEN_PROJECT
        activeProjectId = projectId
        activePageId = null
    }

    fun openPageEditor(projectId: String, pageId: String) {
        screenKind = SCREEN_PAGE_EDITOR
        activeProjectId = projectId
        activePageId = pageId
    }

    fun defaultProjectName(): String {
        val stamp = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date())
        return "Document $stamp"
    }

    /** Applies [transform] to the latest in-memory project snapshot immediately and queues ordered disk persistence. */
    fun mutateProject(projectId: String, transform: (PdfProject) -> PdfProject) {
        val current = projects.firstOrNull { it.id == projectId } ?: return
        val updated = transform(current).copy(updatedAt = System.currentTimeMillis())
        projects = projects.map { if (it.id == projectId) updated else it }.sortedByDescending { it.updatedAt }
        saveQueue.trySend(updated)
    }

    // Gallery multi-picker
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
    ) { uris ->
        val targetId = pendingTargetProjectId
        pendingTargetProjectId = null
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            busyMessage = "Importing ${uris.size} image(s)..."
            try {
                val updated = withContext(Dispatchers.IO) {
                    val base = if (targetId != null) {
                        store.listProjects().firstOrNull { it.id == targetId } ?: store.createProject(defaultProjectName())
                    } else {
                        store.createProject(defaultProjectName())
                    }
                    val imported = uris.mapNotNull { uri -> store.importImageFromUri(context, base.id, uri) }
                    store.saveProject(base.copy(pages = base.pages + imported))
                }
                projects = withContext(Dispatchers.IO) { store.listProjects() }
                projectsLoaded = true
                openProject(updated.id)
            } catch (t: Throwable) {
                Toast.makeText(context, "Import failed: ${t.message}", Toast.LENGTH_LONG).show()
            } finally {
                busyMessage = null
            }
        }
    }

    // Camera launcher
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraPath?.let { File(it) }
        val targetId = pendingTargetProjectId
        pendingCameraPath = null
        pendingTargetProjectId = null
        if (!success || file == null || !file.exists()) {
            file?.delete()
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            busyMessage = "Processing photo..."
            try {
                val updated = withContext(Dispatchers.IO) {
                    val base = if (targetId != null) {
                        store.listProjects().firstOrNull { it.id == targetId } ?: store.createProject(defaultProjectName())
                    } else {
                        store.createProject(defaultProjectName())
                    }
                    val page = store.importImageFromFile(base.id, file)
                    file.delete()
                    if (page != null) store.saveProject(base.copy(pages = base.pages + page)) else base
                }
                projects = withContext(Dispatchers.IO) { store.listProjects() }
                projectsLoaded = true
                openProject(updated.id)
            } catch (t: Throwable) {
                file.delete()
                Toast.makeText(context, "Camera import failed: ${t.message}", Toast.LENGTH_LONG).show()
            } finally {
                busyMessage = null
            }
        }
    }

    // External PDF importer
    val pdfImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val targetId = pendingTargetProjectId
        pendingTargetProjectId = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busyMessage = "Importing PDF pages..."
            try {
                val updated = withContext(Dispatchers.IO) {
                    val pdfTitle = queryDisplayName(context, uri)?.removeSuffix(".pdf") ?: defaultProjectName()
                    val base = if (targetId != null) {
                        store.listProjects().firstOrNull { it.id == targetId } ?: store.createProject(pdfTitle)
                    } else {
                        store.createProject(pdfTitle)
                    }
                    val imported = store.importPdfFromUri(context, base.id, uri)
                    store.saveProject(base.copy(pages = base.pages + imported))
                }
                projects = withContext(Dispatchers.IO) { store.listProjects() }
                projectsLoaded = true
                openProject(updated.id)
            } catch (t: Throwable) {
                Toast.makeText(context, "Could not import PDF: ${t.message}", Toast.LENGTH_LONG).show()
            } finally {
                busyMessage = null
            }
        }
    }

    // Custom folder PDF exporter (SAF) — restores request from rememberSaveable fields
    val customExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val exportProjId = pendingExportProjectId
        val exportName = pendingExportFileName
        val exportQ = pendingExportQuality
        val exportDim = pendingExportMaxDim
        val exportSize = runCatching { PdfPageSize.valueOf(pendingExportPageSizeName) }.getOrDefault(PdfPageSize.A4)
        pendingExportProjectId = null
        pendingExportFileName = null

        if (uri == null || exportProjId == null || exportName == null) return@rememberLauncherForActivityResult
        val config = ExportConfig(
            fileName = exportName,
            preset = null,
            jpegQuality = exportQ,
            maxDimensionPx = exportDim,
            pageSize = exportSize
        )

        scope.launch {
            val targetProject = projects.firstOrNull { it.id == exportProjId }
                ?: withContext(Dispatchers.IO) { store.listProjects().firstOrNull { it.id == exportProjId } }
                ?: return@launch
            showExportSheet = true
            isExporting = true
            exportError = null
            exportProgress = 0 to targetProject.pages.size
            try {
                val result = withContext(Dispatchers.IO) {
                    PdfEngine.exportToUri(context, store, targetProject, config, uri) { done, total ->
                        exportProgress = done to total
                    }
                }
                exportResult = result
                mutateProject(targetProject.id) { it.copy(lastExportedFileName = result.fileName) }
            } catch (t: Throwable) {
                exportError = t.message ?: "Export failed"
            } finally {
                isExporting = false
            }
        }
    }

    fun launchGallery(projectId: String?) {
        pendingTargetProjectId = projectId
        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    fun launchCamera(projectId: String?) {
        pendingTargetProjectId = projectId
        val camDir = File(context.cacheDir, "camera").apply { mkdirs() }
        val captureFile = File(camDir, "capture_${System.currentTimeMillis()}.jpg")
        pendingCameraPath = captureFile.absolutePath
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", captureFile)
        cameraLauncher.launch(uri)
    }

    fun launchPdfImport(projectId: String?) {
        pendingTargetProjectId = projectId
        pdfImportLauncher.launch(arrayOf("application/pdf"))
    }

    fun openPdfUri(result: ExportResult) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(result.uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(intent) }
            .onFailure { Toast.makeText(context, "No PDF viewer installed", Toast.LENGTH_SHORT).show() }
    }

    fun sharePdfUri(result: ExportResult) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, result.uri)
            putExtra(Intent.EXTRA_SUBJECT, result.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${result.fileName}"))
    }

    // Block back navigation while busy; otherwise step back through screens
    BackHandler(enabled = busyMessage != null || screenKind != SCREEN_HOME) {
        if (busyMessage != null) return@BackHandler
        when (screenKind) {
            SCREEN_PAGE_EDITOR -> activeProjectId?.let(::openProject) ?: openHome()
            SCREEN_PROJECT -> openHome()
            else -> Unit
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (screenKind) {
            SCREEN_HOME -> {
                HomeScreen(
                    projects = projects,
                    store = store,
                    onCreateFromGallery = { launchGallery(null) },
                    onCreateFromCamera = { launchCamera(null) },
                    onImportPdf = { launchPdfImport(null) },
                    onOpenProject = { project -> openProject(project.id) },
                    onRenameProject = { project, newName ->
                        val cleaned = newName.trim()
                        if (cleaned.isNotEmpty()) mutateProject(project.id) { it.copy(name = cleaned) }
                    },
                    onDuplicateProject = { project ->
                        scope.launch {
                            withContext(Dispatchers.IO) { store.duplicateProject(project) }
                            refreshProjects()
                        }
                    },
                    onDeleteProject = { project ->
                        scope.launch {
                            withContext(Dispatchers.IO) { store.deleteProject(project.id) }
                            refreshProjects()
                        }
                    }
                )
            }

            SCREEN_PROJECT -> {
                val project = activeProjectId?.let { id -> projects.firstOrNull { it.id == id } }
                if (project == null) {
                    LaunchedEffect(projectsLoaded, activeProjectId) {
                        if (projectsLoaded) openHome()
                    }
                } else {
                    ProjectEditorScreen(
                        project = project,
                        store = store,
                        onBack = ::openHome,
                        onRenameProject = { newName ->
                            val cleaned = newName.trim()
                            if (cleaned.isNotEmpty()) mutateProject(project.id) { it.copy(name = cleaned) }
                        },
                        onAddFromGallery = { launchGallery(project.id) },
                        onAddFromCamera = { launchCamera(project.id) },
                        onImportPdf = { launchPdfImport(project.id) },
                        onEditPage = { page -> openPageEditor(project.id, page.id) },
                        onQuickRotatePage = { page ->
                            mutateProject(project.id) { latest ->
                                val newPages = latest.pages.map { p ->
                                    if (p.id == page.id) {
                                        p.copy(
                                            edits = p.edits.copy(
                                                rotationDegrees = ImageMath.normalizeRotation(p.edits.rotationDegrees + 90),
                                                crop = ImageMath.rotateCropClockwise(p.edits.crop)
                                            )
                                        )
                                    } else {
                                        p
                                    }
                                }
                                latest.copy(pages = newPages)
                            }
                        },
                        onDeletePage = { page ->
                            mutateProject(project.id) { latest ->
                                latest.copy(pages = latest.pages.filterNot { it.id == page.id })
                            }
                            scope.launch(Dispatchers.IO) { store.deletePageFile(project.id, page) }
                        },
                        onReorderPages = { fromIndex, toIndex ->
                            mutateProject(project.id) { latest ->
                                if (fromIndex !in latest.pages.indices || toIndex !in latest.pages.indices || fromIndex == toIndex) {
                                    latest
                                } else {
                                    val mutable = latest.pages.toMutableList()
                                    val moved = mutable.removeAt(fromIndex)
                                    mutable.add(toIndex, moved)
                                    latest.copy(pages = mutable)
                                }
                            }
                        },
                        onOpenExport = {
                            exportResult = null
                            exportError = null
                            exportProgress = null
                            showExportSheet = true
                        }
                    )

                    if (showExportSheet) {
                        ExportSheet(
                            project = project,
                            isExporting = isExporting,
                            exportProgress = exportProgress,
                            exportResult = exportResult,
                            exportError = exportError,
                            onDismiss = { showExportSheet = false },
                            onExportToDownloads = { config ->
                                scope.launch {
                                    isExporting = true
                                    exportError = null
                                    exportProgress = 0 to project.pages.size
                                    try {
                                        val result = withContext(Dispatchers.IO) {
                                            PdfEngine.exportToDownloads(context, store, project, config) { done, total ->
                                                exportProgress = done to total
                                            }
                                        }
                                        exportResult = result
                                        mutateProject(project.id) { it.copy(lastExportedFileName = result.fileName) }
                                    } catch (t: Throwable) {
                                        exportError = t.message ?: "Export failed"
                                    } finally {
                                        isExporting = false
                                    }
                                }
                            },
                            onExportToCustomFolder = { config ->
                                pendingExportProjectId = project.id
                                pendingExportFileName = config.fileName
                                pendingExportQuality = config.jpegQuality
                                pendingExportMaxDim = config.maxDimensionPx
                                pendingExportPageSizeName = config.pageSize.name
                                customExportLauncher.launch(PdfMath.sanitizeFileName(config.fileName))
                            },
                            onOpenPdf = ::openPdfUri,
                            onSharePdf = ::sharePdfUri
                        )
                    }
                }
            }

            SCREEN_PAGE_EDITOR -> {
                val project = activeProjectId?.let { id -> projects.firstOrNull { it.id == id } }
                val page = activePageId?.let { pid -> project?.pages?.firstOrNull { it.id == pid } }
                if (project == null || page == null) {
                    LaunchedEffect(projectsLoaded, activeProjectId, activePageId) {
                        if (projectsLoaded) openHome()
                    }
                } else {
                    PageEditorScreen(
                        projectId = project.id,
                        page = page,
                        store = store,
                        onCancel = { openProject(project.id) },
                        onSave = { newEdits: PageEdits ->
                            mutateProject(project.id) { latest ->
                                latest.copy(
                                    pages = latest.pages.map { p: PageItem ->
                                        if (p.id == page.id) p.copy(edits = newEdits) else p
                                    }
                                )
                            }
                            openProject(project.id)
                        }
                    )
                }
            }
        }

        // Modal input-blocking overlay during multi-image or PDF imports
        busyMessage?.let { msg ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(text = msg, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

private fun queryDisplayName(context: android.content.Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
