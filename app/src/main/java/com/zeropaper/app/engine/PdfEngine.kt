package com.zeropaper.app.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.zeropaper.app.data.ProjectStore
import com.zeropaper.app.model.ExportConfig
import com.zeropaper.app.model.PdfPageSize
import com.zeropaper.app.model.PdfProject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PagePlacement(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float
)

data class JpegPage(
    val pixelWidth: Int,
    val pixelHeight: Int,
    val jpegBytes: ByteArray
)

data class ExportResult(
    val uri: Uri,
    val fileName: String,
    val byteSize: Long,
    val locationLabel: String
)

/** Pure-Kotlin PDF 1.4 JPEG-embedding writer and sizing math (JVM-testable). */
object PdfMath {
    private const val A4_SHORT = 595
    private const val A4_LONG = 842
    private const val LETTER_SHORT = 612
    private const val LETTER_LONG = 792
    private const val STANDARD_MARGIN_PT = 24f

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("""[\\/:*?"<>|\r\n]+"""), "_")
            .trim('.', ' ')
        val base = if (cleaned.isEmpty()) "ZeroPaper" else cleaned
        val stem = if (base.endsWith(".pdf", ignoreCase = true)) {
            base.dropLast(4).ifEmpty { "ZeroPaper" }
        } else {
            base
        }
        return "$stem.pdf"
    }

    fun computePageSizePoints(imageWidth: Int, imageHeight: Int, pageSize: PdfPageSize): Pair<Int, Int> {
        val safeW = max(1, imageWidth)
        val safeH = max(1, imageHeight)
        val isLandscape = safeW > safeH
        return when (pageSize) {
            PdfPageSize.A4 -> if (isLandscape) A4_LONG to A4_SHORT else A4_SHORT to A4_LONG
            PdfPageSize.LETTER -> if (isLandscape) LETTER_LONG to LETTER_SHORT else LETTER_SHORT to LETTER_LONG
            PdfPageSize.FIT_IMAGE -> {
                val maxPt = 1000f
                val maxSide = max(safeW, safeH).toFloat()
                val scale = if (maxSide > maxPt) maxPt / maxSide else 1f
                max(72, (safeW * scale).roundToInt()) to max(72, (safeH * scale).roundToInt())
            }
        }
    }

    fun computeImagePlacement(
        pageWidth: Int,
        pageHeight: Int,
        imageWidth: Int,
        imageHeight: Int,
        pageSize: PdfPageSize
    ): PagePlacement {
        val margin = if (pageSize == PdfPageSize.FIT_IMAGE) 0f else STANDARD_MARGIN_PT
        val availW = max(1f, pageWidth - margin * 2f)
        val availH = max(1f, pageHeight - margin * 2f)
        val scale = min(availW / max(1, imageWidth), availH / max(1, imageHeight))
        val drawW = imageWidth * scale
        val drawH = imageHeight * scale
        val x = (pageWidth - drawW) / 2f
        val y = (pageHeight - drawH) / 2f
        return PagePlacement(x = x, y = y, width = drawW, height = drawH)
    }

    fun estimatePdfBytes(pageCount: Int, jpegQuality: Int, maxDimensionPx: Int): Long {
        if (pageCount <= 0) return 0L
        val clampedQ = jpegQuality.coerceIn(10, 100)
        val dimFactor = (maxDimensionPx.coerceIn(600, 3000) / 1800.0).let { it * it }
        // Empirical bytes-per-page curve for typical photo/document JPEGs
        val qualityFactor = 0.14 + 0.86 * ((clampedQ / 100.0) * (clampedQ / 100.0))
        val estimatedPerPage = (340_000.0 * dimFactor * qualityFactor).toLong().coerceAtLeast(18_000L)
        return 2_048L + pageCount * estimatedPerPage
    }

    fun formatBytes(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }

    /**
     * Streams a standards-compliant PDF 1.4 document embedding each page's JPEG bytes
     * directly via /DCTDecode so compression settings produce genuinely small files
     * while keeping memory usage O(1 page).
     */
    fun writeJpegPagesToPdf(
        pages: Sequence<JpegPage>,
        pageSize: PdfPageSize,
        output: OutputStream
    ): Long {
        val counter = CountingOutputStream(output)

        fun writeAscii(text: String) {
            counter.write(text.toByteArray(StandardCharsets.US_ASCII))
        }

        // PDF 1.4 header + 4-byte binary marker
        writeAscii("%PDF-1.4\n")
        counter.write(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))

        val offsets = mutableMapOf<Int, Long>()
        val pageObjIds = mutableListOf<Int>()

        // Object 1: Catalog
        offsets[1] = counter.bytesWritten
        writeAscii("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

        var nextObjId = 3
        for (page in pages) {
            val pageId = nextObjId++
            val contentId = nextObjId++
            val imageId = nextObjId++
            pageObjIds.add(pageId)

            val (pageW, pageH) = computePageSizePoints(page.pixelWidth, page.pixelHeight, pageSize)
            val placement = computeImagePlacement(pageW, pageH, page.pixelWidth, page.pixelHeight, pageSize)

            // Page object
            offsets[pageId] = counter.bytesWritten
            writeAscii(
                "$pageId 0 obj\n" +
                    "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $pageW $pageH] " +
                    "/Resources << /XObject << /Im0 $imageId 0 R >> >> " +
                    "/Contents $contentId 0 R >>\nendobj\n"
            )

            // Content stream
            val contentStream = String.format(
                Locale.US,
                "q %.2f 0 0 %.2f %.2f %.2f cm /Im0 Do Q\n",
                placement.width,
                placement.height,
                placement.x,
                placement.y
            )
            val contentBytes = contentStream.toByteArray(StandardCharsets.US_ASCII)
            offsets[contentId] = counter.bytesWritten
            writeAscii("$contentId 0 obj\n<< /Length ${contentBytes.size} >>\nstream\n")
            counter.write(contentBytes)
            writeAscii("endstream\nendobj\n")

            // Image XObject (raw JPEG stream)
            offsets[imageId] = counter.bytesWritten
            writeAscii(
                "$imageId 0 obj\n" +
                    "<< /Type /XObject /Subtype /Image " +
                    "/Width ${page.pixelWidth} /Height ${page.pixelHeight} " +
                    "/ColorSpace /DeviceRGB /BitsPerComponent 8 " +
                    "/Filter /DCTDecode /Length ${page.jpegBytes.size} >>\nstream\n"
            )
            counter.write(page.jpegBytes)
            writeAscii("\nendstream\nendobj\n")
        }

        // Object 2: Pages root
        offsets[2] = counter.bytesWritten
        val kids = pageObjIds.joinToString(" ") { "$it 0 R" }
        writeAscii("2 0 obj\n<< /Type /Pages /Kids [$kids] /Count ${pageObjIds.size} >>\nendobj\n")

        // Cross-reference table
        val xrefOffset = counter.bytesWritten
        val totalObjects = nextObjId // includes object 0
        writeAscii("xref\n0 $totalObjects\n")
        writeAscii("0000000000 65535 f \n")
        for (id in 1 until totalObjects) {
            val offset = offsets[id] ?: 0L
            writeAscii(String.format(Locale.US, "%010d 00000 n \n", offset))
        }

        writeAscii(
            "trailer\n<< /Size $totalObjects /Root 1 0 R >>\n" +
                "startxref\n$xrefOffset\n%%EOF\n"
        )
        counter.flush()
        return counter.bytesWritten
    }

    private class CountingOutputStream(private val delegate: OutputStream) : OutputStream() {
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            delegate.write(b)
            bytesWritten += 1
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            delegate.write(b, off, len)
            bytesWritten += len
        }

        override fun flush() = delegate.flush()
    }
}

object PdfEngine {
    fun exportToDownloads(
        context: Context,
        store: ProjectStore,
        project: PdfProject,
        config: ExportConfig,
        onProgress: (completed: Int, total: Int) -> Unit
    ): ExportResult {
        val safeName = PdfMath.sanitizeFileName(config.fileName)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ZeroPaper")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create file in Downloads/ZeroPaper")
            try {
                val bytes = resolver.openOutputStream(uri)?.use { out ->
                    writeProjectPdf(store, project, config, out, onProgress)
                } ?: error("Could not open output stream")
                val doneValues = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, doneValues, null, null)
                ExportResult(uri, safeName, bytes, "Downloads/ZeroPaper")
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
        } else {
            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val outFile = File(exportDir, safeName)
            val bytes = FileOutputStream(outFile).use { out ->
                writeProjectPdf(store, project, config, out, onProgress)
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            ExportResult(uri, safeName, bytes, "App Exports")
        }
    }

    fun exportToUri(
        context: Context,
        store: ProjectStore,
        project: PdfProject,
        config: ExportConfig,
        targetUri: Uri,
        onProgress: (completed: Int, total: Int) -> Unit
    ): ExportResult {
        val safeName = PdfMath.sanitizeFileName(config.fileName)
        val bytes = context.contentResolver.openOutputStream(targetUri)?.use { out ->
            writeProjectPdf(store, project, config, out, onProgress)
        } ?: error("Could not open chosen destination")
        return ExportResult(targetUri, safeName, bytes, "Chosen folder")
    }

    private fun writeProjectPdf(
        store: ProjectStore,
        project: PdfProject,
        config: ExportConfig,
        output: OutputStream,
        onProgress: (completed: Int, total: Int) -> Unit
    ): Long {
        require(project.pages.isNotEmpty()) { "Project has no pages to export" }
        val total = project.pages.size
        val quality = config.jpegQuality.coerceIn(10, 100)
        val maxDim = config.maxDimensionPx.coerceIn(600, 3000)

        val sequence = sequence {
            project.pages.forEachIndexed { index, page ->
                val file = store.pageFile(project.id, page.originalFileName)
                val bitmap = ImageProcessor.loadEditedBitmap(
                    file = file,
                    edits = page.edits,
                    maxDimensionPx = maxDim,
                    useCache = false
                ) ?: error("Could not decode page ${index + 1} (${page.originalFileName})")
                try {
                    val baos = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                    yield(JpegPage(bitmap.width, bitmap.height, baos.toByteArray()))
                } finally {
                    bitmap.recycle()
                }
                onProgress(index + 1, total)
            }
        }
        return PdfMath.writeJpegPagesToPdf(sequence, config.pageSize, output)
    }
}
