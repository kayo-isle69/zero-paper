package com.zeropaper.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.zeropaper.app.data.ProjectStore
import com.zeropaper.app.engine.ImageProcessor
import com.zeropaper.app.model.PageItem
import com.zeropaper.app.model.PdfProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectEditorScreen(
    project: PdfProject,
    store: ProjectStore,
    onBack: () -> Unit,
    onRenameProject: (String) -> Unit,
    onAddFromGallery: () -> Unit,
    onAddFromCamera: () -> Unit,
    onImportPdf: () -> Unit,
    onEditPage: (PageItem) -> Unit,
    onQuickRotatePage: (PageItem) -> Unit,
    onDeletePage: (PageItem) -> Unit,
    onReorderPages: (fromIndex: Int, toIndex: Int) -> Unit,
    onOpenExport: () -> Unit
) {
    var showRenameDialog by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    var draggedIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    val currentPages by rememberUpdatedState(project.pages)
    val currentOnReorder by rememberUpdatedState(onReorderPages)

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { showRenameDialog = true }
                    ) {
                        Text(
                            text = project.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.DriveFileRenameOutline,
                            contentDescription = "Rename",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    Text(
                        text = "${project.pages.size}p",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                }
            )
        },
        bottomBar = {
            BottomAppBar(
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) {
                IconButton(onClick = onAddFromGallery) {
                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = "Add from gallery")
                }
                IconButton(onClick = onAddFromCamera) {
                    Icon(Icons.Rounded.CameraAlt, contentDescription = "Capture photo")
                }
                IconButton(onClick = onImportPdf) {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Import PDF")
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = onOpenExport,
                    enabled = project.pages.isNotEmpty(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Export PDF")
                }
            }
        }
    ) { innerPadding ->
        if (project.pages.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "No pages yet",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Use the toolbar below to add photos from Gallery, Camera, or an existing PDF.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Text(
                    text = "Long-press & drag pages to reorder • Tap a page to crop or filter",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )

                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { startOffset ->
                                    val hit = gridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                        startOffset.x.toInt() in item.offset.x..(item.offset.x + item.size.width) &&
                                            startOffset.y.toInt() in item.offset.y..(item.offset.y + item.size.height)
                                    }
                                    draggedIndex = hit?.index
                                    dragOffset = Offset.Zero
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val from = draggedIndex ?: return@detectDragGesturesAfterLongPress
                                    dragOffset += dragAmount
                                    val draggedInfo = gridState.layoutInfo.visibleItemsInfo
                                        .firstOrNull { it.index == from }
                                        ?: return@detectDragGesturesAfterLongPress
                                    val centerX = draggedInfo.offset.x + draggedInfo.size.width / 2f + dragOffset.x
                                    val centerY = draggedInfo.offset.y + draggedInfo.size.height / 2f + dragOffset.y
                                    val target = gridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                        item.index != from &&
                                            centerX in item.offset.x.toFloat()..(item.offset.x + item.size.width).toFloat() &&
                                            centerY in item.offset.y.toFloat()..(item.offset.y + item.size.height).toFloat()
                                    }
                                    if (target != null && target.index in currentPages.indices) {
                                        val deltaX = (draggedInfo.offset.x - target.offset.x).toFloat()
                                        val deltaY = (draggedInfo.offset.y - target.offset.y).toFloat()
                                        currentOnReorder(from, target.index)
                                        draggedIndex = target.index
                                        dragOffset = Offset(dragOffset.x + deltaX, dragOffset.y + deltaY)
                                    }
                                },
                                onDragEnd = {
                                    draggedIndex = null
                                    dragOffset = Offset.Zero
                                },
                                onDragCancel = {
                                    draggedIndex = null
                                    dragOffset = Offset.Zero
                                }
                            )
                        }
                ) {
                    itemsIndexed(project.pages, key = { _, page -> page.id }) { index, page ->
                        val isDragging = draggedIndex == index
                        PageGridCard(
                            projectId = project.id,
                            page = page,
                            pageNumber = index + 1,
                            store = store,
                            isDragging = isDragging,
                            dragOffset = if (isDragging) dragOffset else Offset.Zero,
                            onEdit = { onEditPage(page) },
                            onRotate = { onQuickRotatePage(page) },
                            onDelete = { onDeletePage(page) }
                        )
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        var name by remember(project.name) { mutableStateOf(project.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename Project") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Project name") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameProject(name)
                        showRenameDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PageGridCard(
    projectId: String,
    page: PageItem,
    pageNumber: Int,
    store: ProjectStore,
    isDragging: Boolean,
    dragOffset: Offset,
    onEdit: () -> Unit,
    onRotate: () -> Unit,
    onDelete: () -> Unit
) {
    var thumb by remember(projectId, page.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(projectId, page.id, page.edits) {
        thumb = withContext(Dispatchers.IO) {
            val file = store.pageFile(projectId, page.originalFileName)
            ImageProcessor.loadEditedBitmap(file, page.edits, maxDimensionPx = 560)
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 2f else 0f)
            .graphicsLayer {
                translationX = dragOffset.x
                translationY = dragOffset.y
                scaleX = if (isDragging) 1.04f else 1f
                scaleY = if (isDragging) 1.04f else 1f
                shadowElevation = if (isDragging) 16f else 2f
            }
            .then(
                if (isDragging) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onEdit),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (thumb != null) {
                    Image(
                        bitmap = thumb!!.asImageBitmap(),
                        contentDescription = "Page $pageNumber",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                    )
                }

                // Page number badge
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "$pageNumber",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }

                // Edited indicator
                if (!page.edits.isDefault) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.92f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "Edited",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onRotate, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotate 90°", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit page", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = "Delete page",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
