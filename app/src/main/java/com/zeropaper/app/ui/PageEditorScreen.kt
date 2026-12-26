package com.zeropaper.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateLeft
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.zeropaper.app.data.ProjectStore
import com.zeropaper.app.engine.ImageMath
import com.zeropaper.app.engine.ImageProcessor
import com.zeropaper.app.model.CropRect
import com.zeropaper.app.model.ImageFilter
import com.zeropaper.app.model.PageEdits
import com.zeropaper.app.model.PageItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private enum class CropHandle { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, MOVE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageEditorScreen(
    projectId: String,
    page: PageItem,
    store: ProjectStore,
    onCancel: () -> Unit,
    onSave: (PageEdits) -> Unit
) {
    var edits by remember(page.id) { mutableStateOf(page.edits) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0=Crop/Rotate, 1=Filters, 2=Adjust

    var previewState by remember(projectId, page.id) {
        mutableStateOf<Pair<Int, Bitmap?>>(edits.rotationDegrees to null)
    }
    LaunchedEffect(
        projectId,
        page.id,
        edits.rotationDegrees,
        edits.filter,
        edits.brightness,
        edits.contrast
    ) {
        val targetRot = edits.rotationDegrees
        val loaded = withContext(Dispatchers.IO) {
            val file = store.pageFile(projectId, page.originalFileName)
            ImageProcessor.loadEditorPreviewBitmap(file, edits, maxDimensionPx = 1400)
        }
        previewState = targetRot to loaded
    }
    val previewRotation = previewState.first
    val previewBitmap = previewState.second
    val isPreviewSynced = previewBitmap != null && previewRotation == edits.rotationDegrees

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Cancel")
                    }
                },
                title = { Text("Edit Page") },
                actions = {
                    IconButton(
                        onClick = { edits = PageEdits() },
                        enabled = !edits.isDefault
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset edits")
                    }
                    TextButton(onClick = { onSave(edits) }) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Done")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Interactive preview canvas
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(Color(0xFF14161A))
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                val bmp = previewBitmap
                if (bmp != null) {
                    val density = LocalDensity.current
                    val maxW = with(density) { maxWidth.toPx() }
                    val maxH = with(density) { maxHeight.toPx() }
                    val scale = min(maxW / bmp.width.toFloat(), maxH / bmp.height.toFloat())
                    val dispW = bmp.width * scale
                    val dispH = bmp.height * scale
                    val dispWDp = with(density) { dispW.toDp() }
                    val dispHDp = with(density) { dispH.toDp() }

                    Box(modifier = Modifier.size(dispWDp, dispHDp)) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Page preview",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize()
                        )
                        CropOverlay(
                            crop = edits.crop,
                            interactive = selectedTab == 0,
                            onCropChange = { newCrop -> edits = edits.copy(crop = newCrop) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            // Editor controls
            Surface(tonalElevation = 2.dp) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    TabRow(selectedTabIndex = selectedTab) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text("Crop") },
                            icon = { Icon(Icons.Rounded.Crop, null, modifier = Modifier.size(18.dp)) }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("Filter") },
                            icon = { Icon(Icons.Rounded.AutoFixHigh, null, modifier = Modifier.size(18.dp)) }
                        )
                        Tab(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            text = { Text("Adjust") },
                            icon = { Icon(Icons.Rounded.Tune, null, modifier = Modifier.size(18.dp)) }
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(148.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        when (selectedTab) {
                            0 -> CropAndRotateControls(
                                imageAspect = previewBitmap?.let { it.width.toFloat() / it.height.toFloat() } ?: 1f,
                                aspectEnabled = isPreviewSynced,
                                onRotateLeft = {
                                    edits = edits.copy(
                                        rotationDegrees = ImageMath.normalizeRotation(edits.rotationDegrees - 90),
                                        crop = CropRect()
                                    )
                                },
                                onRotateRight = {
                                    edits = edits.copy(
                                        rotationDegrees = ImageMath.normalizeRotation(edits.rotationDegrees + 90),
                                        crop = CropRect()
                                    )
                                },
                                onSelectAspect = { aspect ->
                                    if (isPreviewSynced) {
                                        val imgAspect = previewBitmap!!.width.toFloat() / previewBitmap.height.toFloat()
                                        edits = edits.copy(crop = ImageMath.applyAspectRatio(aspect, imgAspect))
                                    }
                                }
                            )
                            1 -> FilterControls(
                                selected = edits.filter,
                                onSelect = { f -> edits = edits.copy(filter = f) }
                            )
                            2 -> AdjustControls(
                                brightness = edits.brightness,
                                contrast = edits.contrast,
                                onBrightnessChange = { b -> edits = edits.copy(brightness = b) },
                                onContrastChange = { c -> edits = edits.copy(contrast = c) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CropOverlay(
    crop: CropRect,
    interactive: Boolean,
    onCropChange: (CropRect) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentCrop by rememberUpdatedState(crop)
    val currentOnChange by rememberUpdatedState(onCropChange)
    var activeHandle by remember { mutableStateOf<CropHandle?>(null) }

    Canvas(
        modifier = modifier.then(
            if (interactive) {
                Modifier.pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { pos ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val c = currentCrop
                            val tl = Offset(c.left * w, c.top * h)
                            val tr = Offset(c.right * w, c.top * h)
                            val bl = Offset(c.left * w, c.bottom * h)
                            val br = Offset(c.right * w, c.bottom * h)
                            val threshold = 64f
                            activeHandle = when {
                                hypot(pos.x - tl.x, pos.y - tl.y) <= threshold -> CropHandle.TOP_LEFT
                                hypot(pos.x - tr.x, pos.y - tr.y) <= threshold -> CropHandle.TOP_RIGHT
                                hypot(pos.x - bl.x, pos.y - bl.y) <= threshold -> CropHandle.BOTTOM_LEFT
                                hypot(pos.x - br.x, pos.y - br.y) <= threshold -> CropHandle.BOTTOM_RIGHT
                                pos.x in tl.x..tr.x && pos.y in tl.y..bl.y -> CropHandle.MOVE
                                else -> null
                            }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val handle = activeHandle ?: return@detectDragGestures
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val dx = dragAmount.x / w
                            val dy = dragAmount.y / h
                            val c = currentCrop
                            val minSize = ImageMath.MIN_CROP_SIZE
                            val next = when (handle) {
                                CropHandle.TOP_LEFT -> c.copy(
                                    left = (c.left + dx).coerceIn(0f, c.right - minSize),
                                    top = (c.top + dy).coerceIn(0f, c.bottom - minSize)
                                )
                                CropHandle.TOP_RIGHT -> c.copy(
                                    right = (c.right + dx).coerceIn(c.left + minSize, 1f),
                                    top = (c.top + dy).coerceIn(0f, c.bottom - minSize)
                                )
                                CropHandle.BOTTOM_LEFT -> c.copy(
                                    left = (c.left + dx).coerceIn(0f, c.right - minSize),
                                    bottom = (c.bottom + dy).coerceIn(c.top + minSize, 1f)
                                )
                                CropHandle.BOTTOM_RIGHT -> c.copy(
                                    right = (c.right + dx).coerceIn(c.left + minSize, 1f),
                                    bottom = (c.bottom + dy).coerceIn(c.top + minSize, 1f)
                                )
                                CropHandle.MOVE -> {
                                    val cw = c.right - c.left
                                    val ch = c.bottom - c.top
                                    val nl = (c.left + dx).coerceIn(0f, 1f - cw)
                                    val nt = (c.top + dy).coerceIn(0f, 1f - ch)
                                    CropRect(nl, nt, nl + cw, nt + ch)
                                }
                            }
                            currentOnChange(ImageMath.clampCropRect(next))
                        },
                        onDragEnd = { activeHandle = null },
                        onDragCancel = { activeHandle = null }
                    )
                }
            } else {
                Modifier
            }
        )
    ) {
        val left = crop.left * size.width
        val top = crop.top * size.height
        val right = crop.right * size.width
        val bottom = crop.bottom * size.height
        val rect = Rect(left, top, right, bottom)
        val scrim = Color.Black.copy(alpha = 0.56f)

        // Outside darkened scrim (4 bands around crop rect)
        drawRect(scrim, Offset.Zero, Size(size.width, top))
        drawRect(scrim, Offset(0f, bottom), Size(size.width, size.height - bottom))
        drawRect(scrim, Offset(0f, top), Size(left, rect.height))
        drawRect(scrim, Offset(right, top), Size(size.width - right, rect.height))

        // Border
        drawRect(
            color = Color.White,
            topLeft = rect.topLeft,
            size = rect.size,
            style = Stroke(width = 2.dp.toPx())
        )

        if (interactive) {
            // Rule of thirds grid
            val gridColor = Color.White.copy(alpha = 0.35f)
            val thirdW = rect.width / 3f
            val thirdH = rect.height / 3f
            for (i in 1..2) {
                drawLine(gridColor, Offset(left + thirdW * i, top), Offset(left + thirdW * i, bottom), 1.dp.toPx())
                drawLine(gridColor, Offset(left, top + thirdH * i), Offset(right, top + thirdH * i), 1.dp.toPx())
            }

            // Corner handles
            val r = 9.dp.toPx()
            listOf(rect.topLeft, rect.topRight, rect.bottomLeft, rect.bottomRight).forEach { corner ->
                drawCircle(color = Color.White, radius = r, center = corner)
                drawCircle(color = Color(0xFF1B4D89), radius = r * 0.55f, center = corner)
            }
        }
    }
}

@Composable
private fun CropAndRotateControls(
    imageAspect: Float,
    aspectEnabled: Boolean,
    onRotateLeft: () -> Unit,
    onRotateRight: () -> Unit,
    onSelectAspect: (Float?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = onRotateLeft,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.RotateLeft, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Rotate Left")
            }
            FilledTonalButton(
                onClick = onRotateRight,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.RotateRight, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Rotate Right")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "Free" to null,
                "Original" to imageAspect,
                "A4" to (595f / 842f),
                "1:1" to 1f
            ).forEach { (label, ratio) ->
                FilterChip(
                    selected = false,
                    enabled = aspectEnabled,
                    onClick = { onSelectAspect(ratio) },
                    label = { Text(label) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun FilterControls(
    selected: ImageFilter,
    onSelect: (ImageFilter) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Document Filter",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ImageFilter.entries.forEach { filter ->
                FilterChip(
                    selected = selected == filter,
                    onClick = { onSelect(filter) },
                    label = { Text(filter.label) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun AdjustControls(
    brightness: Float,
    contrast: Float,
    onBrightnessChange: (Float) -> Unit,
    onContrastChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Brightness", style = MaterialTheme.typography.labelMedium)
            Text("${(brightness * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
        }
        Slider(
            value = brightness,
            onValueChange = onBrightnessChange,
            valueRange = -0.5f..0.5f
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Contrast", style = MaterialTheme.typography.labelMedium)
            Text("${(contrast * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
        }
        Slider(
            value = contrast,
            onValueChange = onContrastChange,
            valueRange = 0.5f..2.0f
        )
    }
}
