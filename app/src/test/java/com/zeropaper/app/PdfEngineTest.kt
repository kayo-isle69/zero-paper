package com.zeropaper.app

import com.zeropaper.app.engine.JpegPage
import com.zeropaper.app.engine.PdfMath
import com.zeropaper.app.model.PdfPageSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class PdfEngineTest {

    @Test
    fun sanitizeFileNameCleansIllegalCharsAndAddsExtension() {
        assertEquals("Invoice_2026.pdf", PdfMath.sanitizeFileName("Invoice/2026"))
        assertEquals("Notes.pdf", PdfMath.sanitizeFileName("Notes.PDF"))
        assertEquals("ZeroPaper.pdf", PdfMath.sanitizeFileName("   "))
    }

    @Test
    fun computePageSizePointsAutoOrientsA4AndLetter() {
        assertEquals(595 to 842, PdfMath.computePageSizePoints(1000, 1400, PdfPageSize.A4))
        assertEquals(842 to 595, PdfMath.computePageSizePoints(1400, 1000, PdfPageSize.A4))
        assertEquals(612 to 792, PdfMath.computePageSizePoints(800, 1000, PdfPageSize.LETTER))
    }

    @Test
    fun computeImagePlacementCentersImageWithinMargins() {
        val p = PdfMath.computeImagePlacement(595, 842, 1000, 1000, PdfPageSize.A4)
        assertEquals(547f, p.width, 0.5f)
        assertEquals(547f, p.height, 0.5f)
        assertEquals(24f, p.x, 0.5f)
        assertTrue(p.y > 24f)
    }

    @Test
    fun estimatePdfBytesScalesWithPagesAndQuality() {
        val small = PdfMath.estimatePdfBytes(pageCount = 2, jpegQuality = 50, maxDimensionPx = 1280)
        val large = PdfMath.estimatePdfBytes(pageCount = 5, jpegQuality = 90, maxDimensionPx = 2400)
        assertTrue(small > 0L)
        assertTrue(large > small)
    }

    @Test
    fun writeJpegPagesToPdfProducesValidPdfStructure() {
        val fakeJpeg1 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02, 0xFF.toByte(), 0xD9.toByte())
        val fakeJpeg2 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x03, 0x04, 0x05, 0xFF.toByte(), 0xD9.toByte())
        val pages = sequenceOf(
            JpegPage(1000, 1400, fakeJpeg1),
            JpegPage(1600, 900, fakeJpeg2)
        )

        val baos = ByteArrayOutputStream()
        val written = PdfMath.writeJpegPagesToPdf(pages, PdfPageSize.A4, baos)
        val bytes = baos.toByteArray()
        assertEquals(bytes.size.toLong(), written)

        val text = String(bytes, StandardCharsets.ISO_8859_1)
        assertTrue(text.startsWith("%PDF-1.4\n"))
        assertTrue(text.contains("/Type /Catalog /Pages 2 0 R"))
        assertTrue(text.contains("/Kids [3 0 R 6 0 R] /Count 2"))
        assertTrue(text.contains("/MediaBox [0 0 595 842]"))
        assertTrue(text.contains("/MediaBox [0 0 842 595]"))
        assertTrue(text.contains("/Filter /DCTDecode"))
        assertTrue(text.contains("xref\n0 9\n"))
        assertTrue(text.trimEnd().endsWith("%%EOF"))
    }
}
