package com.zeropaper.app

import com.zeropaper.app.data.ProjectStore
import com.zeropaper.app.model.CropRect
import com.zeropaper.app.model.ImageFilter
import com.zeropaper.app.model.PageEdits
import com.zeropaper.app.model.PageItem
import com.zeropaper.app.model.PdfProject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProjectStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun projectRoundTripPreservesPagesAndEdits() {
        val store = ProjectStore(tempFolder.newFolder("zp"))
        val created = store.createProject("Receipt Scan")
        val page = PageItem(
            id = "p1",
            originalFileName = "p1.jpg",
            edits = PageEdits(
                rotationDegrees = 90,
                crop = CropRect(0.1f, 0.2f, 0.9f, 0.8f),
                filter = ImageFilter.BLACK_WHITE,
                brightness = 0.15f,
                contrast = 1.3f
            )
        )
        store.saveProject(created.copy(pages = listOf(page), lastExportedFileName = "Receipt.pdf"))

        val loaded = store.listProjects()
        assertEquals(1, loaded.size)
        val p = loaded.first()
        assertEquals("Receipt Scan", p.name)
        assertEquals("Receipt.pdf", p.lastExportedFileName)
        assertEquals(1, p.pages.size)
        val loadedEdits = p.pages.first().edits
        assertEquals(90, loadedEdits.rotationDegrees)
        assertEquals(ImageFilter.BLACK_WHITE, loadedEdits.filter)
        assertEquals(0.1f, loadedEdits.crop.left, 0.001f)
        assertEquals(0.15f, loadedEdits.brightness, 0.001f)
        assertEquals(1.3f, loadedEdits.contrast, 0.001f)
    }

    @Test
    fun deleteProjectRemovesDirectory() {
        val store = ProjectStore(tempFolder.newFolder("zp2"))
        val project = store.createProject("Temp")
        assertEquals(1, store.listProjects().size)
        store.deleteProject(project.id)
        assertTrue(store.listProjects().isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun pageFileRejectsPathTraversal() {
        val store = ProjectStore(tempFolder.newFolder("zp3"))
        val project = store.createProject("Safe")
        store.pageFile(project.id, "../secret.txt")
    }
}
