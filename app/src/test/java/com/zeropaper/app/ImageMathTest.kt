package com.zeropaper.app

import com.zeropaper.app.engine.ImageMath
import com.zeropaper.app.model.CropRect
import com.zeropaper.app.model.ImageFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageMathTest {

    @Test
    fun normalizeRotationWrapsCorrectly() {
        assertEquals(0, ImageMath.normalizeRotation(0))
        assertEquals(90, ImageMath.normalizeRotation(90))
        assertEquals(270, ImageMath.normalizeRotation(-90))
        assertEquals(0, ImageMath.normalizeRotation(360))
        assertEquals(180, ImageMath.normalizeRotation(-540))
    }

    @Test
    fun clampCropRectEnforcesBoundsAndMinSize() {
        val clamped = ImageMath.clampCropRect(CropRect(-0.5f, 0.99f, 0.01f, 1.5f))
        assertTrue(clamped.left >= 0f)
        assertTrue(clamped.top >= 0f)
        assertTrue(clamped.right <= 1f)
        assertTrue(clamped.bottom <= 1f)
        assertTrue(clamped.right - clamped.left >= ImageMath.MIN_CROP_SIZE - 0.0001f)
        assertTrue(clamped.bottom - clamped.top >= ImageMath.MIN_CROP_SIZE - 0.0001f)
    }

    @Test
    fun applyAspectRatioCentersSquareInLandscape() {
        val crop = ImageMath.applyAspectRatio(targetAspect = 1f, imageAspect = 2f)
        assertEquals(0.25f, crop.left, 0.001f)
        assertEquals(0.75f, crop.right, 0.001f)
        assertEquals(0f, crop.top, 0.001f)
        assertEquals(1f, crop.bottom, 0.001f)
    }

    @Test
    fun calculateInSampleSizeUsesPowersOfTwo() {
        assertEquals(1, ImageMath.calculateInSampleSize(1000, 800, 1200))
        assertEquals(2, ImageMath.calculateInSampleSize(4000, 3000, 1500))
        assertEquals(4, ImageMath.calculateInSampleSize(6000, 4000, 1000))
    }

    @Test
    fun computeColorMatrixReturns20ElementsAndPreservesAlpha() {
        val gray = ImageMath.computeColorMatrix(ImageFilter.GRAYSCALE, brightness = 0f, contrast = 1f)
        assertEquals(20, gray.size)
        // Luminance weights sum to 1.0
        assertEquals(1f, gray[0] + gray[1] + gray[2], 0.001f)
        // Alpha channel untouched
        assertEquals(1f, gray[18], 0.001f)
        assertEquals(0f, gray[19], 0.001f)
    }

    @Test
    fun rotateCropClockwiseMapsNormalizedCoordinates() {
        val leftHalf = CropRect(left = 0f, top = 0f, right = 0.5f, bottom = 1f)
        val rotated = ImageMath.rotateCropClockwise(leftHalf)
        assertEquals(0f, rotated.left, 0.001f)
        assertEquals(0f, rotated.top, 0.001f)
        assertEquals(1f, rotated.right, 0.001f)
        assertEquals(0.5f, rotated.bottom, 0.001f)
        assertEquals(CropRect(), ImageMath.rotateCropClockwise(CropRect()))
    }
}
