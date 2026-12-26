package com.zeropaper.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zeropaper.app.engine.ExportResult
import com.zeropaper.app.engine.PdfMath
import com.zeropaper.app.model.CompressionPreset
import com.zeropaper.app.model.ExportConfig
import com.zeropaper.app.model.PdfPageSize
import com.zeropaper.app.model.PdfProject
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSheet(
    project: PdfProject,
    isExporting: Boolean,
    exportProgress: Pair<Int, Int>?,
    exportResult: ExportResult?,
    exportError: String?,
    onDismiss: () -> Unit,
    onExportToDownloads: (ExportConfig) -> Unit,
    onExportToCustomFolder: (ExportConfig) -> Unit,
    onOpenPdf: (ExportResult) -> Unit,
    onSharePdf: (ExportResult) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var fileName by remember(project.id) { mutableStateOf(project.name) }
    var preset by remember { mutableStateOf<CompressionPreset?>(CompressionPreset.MEDIUM) }
    var jpegQuality by remember { mutableIntStateOf(CompressionPreset.MEDIUM.jpegQuality) }
    var maxDim by remember { mutableIntStateOf(CompressionPreset.MEDIUM.maxDimensionPx) }
    var pageSize by remember { mutableStateOf(PdfPageSize.A4) }

    val currentConfig = ExportConfig(
        fileName = fileName,
        preset = preset,
        jpegQuality = jpegQuality,
        maxDimensionPx = maxDim,
        pageSize = pageSize
    )

    val estimatedBytes = PdfMath.estimatePdfBytes(project.pages.size, jpegQuality, maxDim)

    ModalBottomSheet(
        onDismissRequest = { if (!isExporting) onDismiss() },
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (exportResult != null) {
                // Completed state
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                    Column {
                        Text(
                            text = "PDF Saved!",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${exportResult.fileName} • ${PdfMath.formatBytes(exportResult.byteSize)} • ${exportResult.locationLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onOpenPdf(exportResult) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open PDF")
                    }
                    OutlinedButton(
                        onClick = { onSharePdf(exportResult) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Share, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share")
                    }
                }
            } else {
                Text(
                    text = "Export PDF",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )

                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("File name") },
                    suffix = { Text(".pdf") },
                    singleLine = true,
                    enabled = !isExporting,
                    modifier = Modifier.fillMaxWidth()
                )

                // Compression presets
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Compression",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CompressionPreset.entries.forEach { p ->
                            FilterChip(
                                selected = preset == p,
                                enabled = !isExporting,
                                onClick = {
                                    preset = p
                                    jpegQuality = p.jpegQuality
                                    maxDim = p.maxDimensionPx
                                },
                                label = { Text(p.label) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Quality", style = MaterialTheme.typography.bodySmall)
                        Text("$jpegQuality%", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    }
                    Slider(
                        value = jpegQuality.toFloat(),
                        onValueChange = { v ->
                            val q = v.roundToInt().coerceIn(10, 100)
                            jpegQuality = q
                            val matched = CompressionPreset.entries.firstOrNull { it.jpegQuality == q }
                            preset = matched
                            maxDim = matched?.maxDimensionPx
                                ?: (1000 + ((q - 10) / 90f) * 1400f).roundToInt()
                        },
                        valueRange = 10f..100f,
                        enabled = !isExporting
                    )
                }

                // Page size
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Page Size",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PdfPageSize.entries.forEach { size ->
                            FilterChip(
                                selected = pageSize == size,
                                enabled = !isExporting,
                                onClick = { pageSize = size },
                                label = { Text(size.label) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Estimated size banner
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Estimated size (${project.pages.size} page${if (project.pages.size == 1) "" else "s"})",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "~${PdfMath.formatBytes(estimatedBytes)}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (exportError != null) {
                    Text(
                        text = exportError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (isExporting) {
                    val (done, total) = exportProgress ?: (0 to project.pages.size.coerceAtLeast(1))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { (done.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "Building PDF ($done / $total)...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onExportToDownloads(currentConfig) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Save to Downloads/ZeroPaper")
                        }
                        OutlinedButton(
                            onClick = { onExportToCustomFolder(currentConfig) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Save to Custom Folder...")
                        }
                    }
                }
            }
        }
    }
}
