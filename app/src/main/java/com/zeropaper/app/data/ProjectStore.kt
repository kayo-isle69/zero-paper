package com.zeropaper.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import com.zeropaper.app.engine.ImageMath
import com.zeropaper.app.model.PageItem
import com.zeropaper.app.model.PdfProject
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

class ProjectStore(private val rootDir: File) {
    private val projectsDir: File = File(rootDir, "projects").apply { mkdirs() }
    private val saveLock = Any()

    private fun projectDir(projectId: String): File {
        require(projectId.matches(Regex("[a-zA-Z0-9_-]+"))) { "Invalid project id" }
        return File(projectsDir, projectId)
    }

    private fun pagesDir(projectId: String): File =
        File(projectDir(projectId), "pages").apply { mkdirs() }

    fun pageFile(projectId: String, fileName: String): File {
        require(!fileName.contains("/") && !fileName.contains("\\") && !fileName.contains("..")) {
            "Invalid page filename"
        }
        return File(pagesDir(projectId), fileName)
    }

    fun listProjects(): List<PdfProject> {
        val dirs = projectsDir.listFiles { f -> f.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            val meta = File(dir, "project.json")
            if (!meta.exists()) return@mapNotNull null
            runCatching { PdfProject.fromJson(JSONObject(meta.readText())) }.getOrNull()
        }.sortedByDescending { it.updatedAt }
    }

    fun createProject(name: String): PdfProject {
        val project = PdfProject(name = name.trim().ifEmpty { "Untitled PDF" })
        projectDir(project.id).mkdirs()
        pagesDir(project.id).mkdirs()
        saveProject(project)
        return project
    }

    fun saveProject(project: PdfProject): PdfProject = synchronized(saveLock) {
        val updated = project.copy(updatedAt = System.currentTimeMillis())
        val dir = projectDir(updated.id).apply { mkdirs() }
        val target = File(dir, "project.json")
        val tmp = File.createTempFile("project_", ".tmp", dir)
        try {
            tmp.writeText(updated.toJson().toString(2))
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
        updated
    }

    fun deleteProject(projectId: String) {
        projectDir(projectId).deleteRecursively()
    }

    fun deletePageFile(projectId: String, page: PageItem) {
        runCatching { pageFile(projectId, page.originalFileName).delete() }
    }

    fun duplicateProject(source: PdfProject): PdfProject {
        val newId = UUID.randomUUID().toString()
        val destPagesDir = pagesDir(newId)
        val copiedPages = source.pages.mapNotNull { page ->
            val srcFile = pageFile(source.id, page.originalFileName)
            if (!srcFile.exists()) return@mapNotNull null
            val newPageId = UUID.randomUUID().toString()
            val newFileName = "$newPageId.jpg"
            srcFile.copyTo(File(destPagesDir, newFileName), overwrite = true)
            page.copy(id = newPageId, originalFileName = newFileName)
        }
        val copy = PdfProject(
            id = newId,
            name = "${source.name} (Copy)",
            pages = copiedPages
        )
        return saveProject(copy)
    }

    fun importImageFromUri(context: Context, projectId: String, uri: Uri): PageItem? {
        val tempFile = File.createTempFile("zp_import_", ".img", context.cacheDir)
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output -> input.copyTo(output) }
            } ?: return null
            importImageFromFile(projectId, tempFile)
        } finally {
            tempFile.delete()
        }
    }

    fun importImageFromFile(projectId: String, sourceFile: File): PageItem? {
        if (!sourceFile.exists() || sourceFile.length() == 0L) return null
        val exifOrientation = runCatching {
            ExifInterface(sourceFile.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val opts = BitmapFactory.Options().apply {
            inSampleSize = ImageMath.calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_STORED_DIM_PX)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(sourceFile.absolutePath, opts) ?: return null
        val upright = applyExifOrientation(decoded, exifOrientation)
        if (upright !== decoded) decoded.recycle()

        val pageId = UUID.randomUUID().toString()
        val fileName = "$pageId.jpg"
        val destFile = pageFile(projectId, fileName)
        return try {
            val ok = FileOutputStream(destFile).use { out ->
                upright.compress(Bitmap.CompressFormat.JPEG, 94, out)
            }
            if (!ok) {
                destFile.delete()
                null
            } else {
                PageItem(id = pageId, originalFileName = fileName)
            }
        } finally {
            upright.recycle()
        }
    }

    fun importPdfFromUri(context: Context, projectId: String, uri: Uri): List<PageItem> {
        val tempPdf = File.createTempFile("zp_pdf_", ".pdf", context.cacheDir)
        val imported = mutableListOf<PageItem>()
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempPdf).use { output -> input.copyTo(output) }
            } ?: return emptyList()
            ParcelFileDescriptor.open(tempPdf, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    for (i in 0 until renderer.pageCount) {
                        renderer.openPage(i).use { page ->
                            val maxSide = max(page.width, page.height).coerceAtLeast(1)
                            val scale = (2200f / maxSide).coerceAtMost(2.5f)
                            val bmpW = (page.width * scale).roundToInt().coerceAtLeast(1)
                            val bmpH = (page.height * scale).roundToInt().coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                            try {
                                Canvas(bitmap).drawColor(Color.WHITE)
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val pageId = UUID.randomUUID().toString()
                                val fileName = "$pageId.jpg"
                                val destFile = pageFile(projectId, fileName)
                                val ok = FileOutputStream(destFile).use { out ->
                                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                                }
                                if (!ok) {
                                    destFile.delete()
                                    error("Failed to save rendered PDF page ${i + 1}")
                                }
                                imported.add(PageItem(id = pageId, originalFileName = fileName))
                            } finally {
                                bitmap.recycle()
                            }
                        }
                    }
                }
            }
            imported
        } finally {
            tempPdf.delete()
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    companion object {
        private const val MAX_STORED_DIM_PX = 2800
    }
}
