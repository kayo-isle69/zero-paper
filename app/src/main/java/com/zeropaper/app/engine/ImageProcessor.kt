package com.zeropaper.app.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.util.LruCache
import com.zeropaper.app.model.CropRect
import com.zeropaper.app.model.ImageFilter
import com.zeropaper.app.model.PageEdits
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pure-Kotlin image math so unit tests run directly on the JVM without Robolectric. */
object ImageMath {
    const val MIN_CROP_SIZE = 0.08f

    fun normalizeRotation(degrees: Int): Int = ((degrees % 360) + 360) % 360

    fun rotateCropClockwise(rect: CropRect): CropRect {
        if (rect.isFull) return CropRect()
        return clampCropRect(
            CropRect(
                left = 1f - rect.bottom,
                top = rect.left,
                right = 1f - rect.top,
                bottom = rect.right
            )
        )
    }

    fun clampCropRect(rect: CropRect): CropRect {
        val left = rect.left.coerceIn(0f, 1f - MIN_CROP_SIZE)
        val top = rect.top.coerceIn(0f, 1f - MIN_CROP_SIZE)
        val right = rect.right.coerceIn(left + MIN_CROP_SIZE, 1f)
        val bottom = rect.bottom.coerceIn(top + MIN_CROP_SIZE, 1f)
        return CropRect(left = left, top = top, right = right, bottom = bottom)
    }

    /**
     * Fits a centered crop rectangle with the requested target [aspectRatio] (width / height)
     * inside an image whose display aspect ratio is [imageAspect] (width / height).
     * Passing null resets to full frame (Free).
     */
    fun applyAspectRatio(targetAspect: Float?, imageAspect: Float): CropRect {
        if (targetAspect == null || targetAspect <= 0f || imageAspect <= 0f) {
            return CropRect(0f, 0f, 1f, 1f)
        }
        val ratio = targetAspect / imageAspect
        return if (ratio >= 1f) {
            // Constrained by width; reduce height
            val normHeight = (1f / ratio).coerceIn(MIN_CROP_SIZE, 1f)
            val marginY = (1f - normHeight) / 2f
            clampCropRect(CropRect(0f, marginY, 1f, 1f - marginY))
        } else {
            // Constrained by height; reduce width
            val normWidth = ratio.coerceIn(MIN_CROP_SIZE, 1f)
            val marginX = (1f - normWidth) / 2f
            clampCropRect(CropRect(marginX, 0f, 1f - marginX, 1f))
        }
    }

    fun calculateInSampleSize(srcWidth: Int, srcHeight: Int, reqMaxDim: Int): Int {
        if (reqMaxDim <= 0 || srcWidth <= 0 || srcHeight <= 0) return 1
        val maxSide = max(srcWidth, srcHeight)
        var sample = 1
        while (maxSide / (sample * 2) >= reqMaxDim) {
            sample *= 2
        }
        return sample
    }

    /**
     * Builds a 4x5 Android ColorMatrix array combining [filter], [brightness] (-0.5..0.5),
     * and [contrast] (0.5..2.0).
     */
    fun computeColorMatrix(
        filter: ImageFilter,
        brightness: Float,
        contrast: Float
    ): FloatArray {
        val base = when (filter) {
            ImageFilter.ORIGINAL -> identityMatrix()
            ImageFilter.AUTO_ENHANCE -> floatArrayOf(
                1.18f, 0f, 0f, 0f, -12f,
                0f, 1.18f, 0f, 0f, -12f,
                0f, 0f, 1.18f, 0f, -12f,
                0f, 0f, 0f, 1f, 0f
            )
            ImageFilter.GRAYSCALE -> floatArrayOf(
                0.299f, 0.587f, 0.114f, 0f, 0f,
                0.299f, 0.587f, 0.114f, 0f, 0f,
                0.299f, 0.587f, 0.114f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
            ImageFilter.BLACK_WHITE -> {
                // High-contrast monochrome suitable for scanned documents
                val c = 2.4f
                val t = -128f * c + 140f
                floatArrayOf(
                    0.299f * c, 0.587f * c, 0.114f * c, 0f, t,
                    0.299f * c, 0.587f * c, 0.114f * c, 0f, t,
                    0.299f * c, 0.587f * c, 0.114f * c, 0f, t,
                    0f, 0f, 0f, 1f, 0f
                )
            }
        }

        val c = contrast.coerceIn(0.5f, 2.0f)
        val b = brightness.coerceIn(-0.5f, 0.5f) * 255f
        val offset = (1f - c) * 128f + b

        val adjust = floatArrayOf(
            c, 0f, 0f, 0f, offset,
            0f, c, 0f, 0f, offset,
            0f, 0f, c, 0f, offset,
            0f, 0f, 0f, 1f, 0f
        )

        return multiplyColorMatrices(adjust, base)
    }

    private fun identityMatrix(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )

    private fun multiplyColorMatrices(a: FloatArray, b: FloatArray): FloatArray {
        val out = FloatArray(20)
        for (row in 0 until 4) {
            val rOff = row * 5
            for (col in 0 until 4) {
                out[rOff + col] =
                    a[rOff + 0] * b[0 * 5 + col] +
                    a[rOff + 1] * b[1 * 5 + col] +
                    a[rOff + 2] * b[2 * 5 + col] +
                    a[rOff + 3] * b[3 * 5 + col]
            }
            out[rOff + 4] =
                a[rOff + 0] * b[4] +
                a[rOff + 1] * b[9] +
                a[rOff + 2] * b[14] +
                a[rOff + 3] * b[19] +
                a[rOff + 4]
        }
        return out
    }
}

object ImageProcessor {
    private val maxCacheKb = ((Runtime.getRuntime().maxMemory() / 1024L) / 8L).toInt().coerceIn(8192, 65536)

    private val cache = object : LruCache<String, Bitmap>(maxCacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun clearCache() {
        cache.evictAll()
    }

    fun loadEditedBitmap(
        file: File,
        edits: PageEdits,
        maxDimensionPx: Int,
        useCache: Boolean = true
    ): Bitmap? {
        if (!file.exists()) return null
        val key = "${file.absolutePath}|${file.lastModified()}|${edits.cacheKey()}|$maxDimensionPx"
        if (useCache) {
            cache.get(key)?.let { if (!it.isRecycled) return it }
        }
        val rendered = renderBitmapInternal(file, edits, applyCrop = true, maxDimensionPx = maxDimensionPx)
        if (rendered != null && useCache) {
            cache.put(key, rendered)
        }
        return rendered
    }

    /** Renders rotated + filtered bitmap without applying crop (used by the interactive crop editor). */
    fun loadEditorPreviewBitmap(
        file: File,
        edits: PageEdits,
        maxDimensionPx: Int = 1400
    ): Bitmap? {
        if (!file.exists()) return null
        return renderBitmapInternal(file, edits, applyCrop = false, maxDimensionPx = maxDimensionPx)
    }

    private fun renderBitmapInternal(
        file: File,
        edits: PageEdits,
        applyCrop: Boolean,
        maxDimensionPx: Int
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = ImageMath.calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var current = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null

        // 1. Rotate
        val rot = ImageMath.normalizeRotation(edits.rotationDegrees)
        if (rot != 0) {
            val matrix = Matrix().apply { postRotate(rot.toFloat()) }
            val rotated = Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
            if (rotated !== current) current.recycle()
            current = rotated
        }

        // 2. Crop
        if (applyCrop && !edits.crop.isFull) {
            val c = ImageMath.clampCropRect(edits.crop)
            val x = (c.left * current.width).roundToInt().coerceIn(0, current.width - 1)
            val y = (c.top * current.height).roundToInt().coerceIn(0, current.height - 1)
            val w = ((c.right - c.left) * current.width).roundToInt().coerceIn(1, current.width - x)
            val h = ((c.bottom - c.top) * current.height).roundToInt().coerceIn(1, current.height - y)
            val cropped = Bitmap.createBitmap(current, x, y, w, h)
            if (cropped !== current) current.recycle()
            current = cropped
        }

        // 3. Downscale if still larger than maxDimensionPx
        val maxSide = max(current.width, current.height)
        if (maxDimensionPx > 0 && maxSide > maxDimensionPx) {
            val scale = maxDimensionPx.toFloat() / maxSide.toFloat()
            val targetW = max(1, (current.width * scale).roundToInt())
            val targetH = max(1, (current.height * scale).roundToInt())
            val scaled = Bitmap.createScaledBitmap(current, targetW, targetH, true)
            if (scaled !== current) current.recycle()
            current = scaled
        }

        // 4. Filter + Brightness + Contrast
        val needsColorAdjust = edits.filter != ImageFilter.ORIGINAL ||
            edits.brightness != 0f ||
            edits.contrast != 1f
        if (needsColorAdjust) {
            val cm = ColorMatrix(ImageMath.computeColorMatrix(edits.filter, edits.brightness, edits.contrast))
            val out = Bitmap.createBitmap(current.width, current.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(cm)
            }
            canvas.drawBitmap(current, 0f, 0f, paint)
            current.recycle()
            current = out
        }

        return current
    }
}
