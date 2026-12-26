package com.zeropaper.app.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class CropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
) {
    val isFull: Boolean
        get() = left <= 0.001f && top <= 0.001f && right >= 0.999f && bottom >= 0.999f

    fun toJson(): JSONObject = JSONObject().apply {
        put("left", left.toDouble())
        put("top", top.toDouble())
        put("right", right.toDouble())
        put("bottom", bottom.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject?): CropRect {
            if (obj == null) return CropRect()
            return CropRect(
                left = obj.optDouble("left", 0.0).toFloat(),
                top = obj.optDouble("top", 0.0).toFloat(),
                right = obj.optDouble("right", 1.0).toFloat(),
                bottom = obj.optDouble("bottom", 1.0).toFloat()
            )
        }
    }
}

enum class ImageFilter(val label: String) {
    ORIGINAL("Original"),
    AUTO_ENHANCE("Enhance"),
    GRAYSCALE("Grayscale"),
    BLACK_WHITE("B&W");

    companion object {
        fun fromName(name: String?): ImageFilter =
            entries.firstOrNull { it.name == name } ?: ORIGINAL
    }
}

data class PageEdits(
    val rotationDegrees: Int = 0,
    val crop: CropRect = CropRect(),
    val filter: ImageFilter = ImageFilter.ORIGINAL,
    val brightness: Float = 0f, // -0.5f .. +0.5f
    val contrast: Float = 1f    // 0.5f .. 2.0f
) {
    val isDefault: Boolean
        get() = rotationDegrees == 0 &&
            crop.isFull &&
            filter == ImageFilter.ORIGINAL &&
            brightness == 0f &&
            contrast == 1f

    fun cacheKey(): String =
        "$rotationDegrees|${crop.left},${crop.top},${crop.right},${crop.bottom}|${filter.name}|$brightness|$contrast"

    fun toJson(): JSONObject = JSONObject().apply {
        put("rotationDegrees", rotationDegrees)
        put("crop", crop.toJson())
        put("filter", filter.name)
        put("brightness", brightness.toDouble())
        put("contrast", contrast.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject?): PageEdits {
            if (obj == null) return PageEdits()
            return PageEdits(
                rotationDegrees = obj.optInt("rotationDegrees", 0),
                crop = CropRect.fromJson(obj.optJSONObject("crop")),
                filter = ImageFilter.fromName(obj.optString("filter", ImageFilter.ORIGINAL.name)),
                brightness = obj.optDouble("brightness", 0.0).toFloat().coerceIn(-0.5f, 0.5f),
                contrast = obj.optDouble("contrast", 1.0).toFloat().coerceIn(0.5f, 2.0f)
            )
        }
    }
}

data class PageItem(
    val id: String = UUID.randomUUID().toString(),
    val originalFileName: String,
    val edits: PageEdits = PageEdits()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("originalFileName", originalFileName)
        put("edits", edits.toJson())
    }

    companion object {
        fun fromJson(obj: JSONObject): PageItem = PageItem(
            id = obj.getString("id"),
            originalFileName = obj.getString("originalFileName"),
            edits = PageEdits.fromJson(obj.optJSONObject("edits"))
        )
    }
}

enum class PdfPageSize(val label: String) {
    FIT_IMAGE("Fit Image"),
    A4("A4"),
    LETTER("US Letter")
}

enum class CompressionPreset(
    val label: String,
    val jpegQuality: Int,
    val maxDimensionPx: Int
) {
    HIGH("High", 92, 2400),
    MEDIUM("Medium", 75, 1800),
    SMALL("Small", 52, 1280)
}

data class ExportConfig(
    val fileName: String,
    val preset: CompressionPreset? = CompressionPreset.MEDIUM,
    val jpegQuality: Int = CompressionPreset.MEDIUM.jpegQuality,
    val maxDimensionPx: Int = CompressionPreset.MEDIUM.maxDimensionPx,
    val pageSize: PdfPageSize = PdfPageSize.A4
)

data class PdfProject(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val pages: List<PageItem> = emptyList(),
    val lastExportedFileName: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        if (lastExportedFileName != null) {
            put("lastExportedFileName", lastExportedFileName)
        }
        val pagesArray = JSONArray()
        pages.forEach { pagesArray.put(it.toJson()) }
        put("pages", pagesArray)
    }

    companion object {
        fun fromJson(obj: JSONObject): PdfProject {
            val pagesArray = obj.optJSONArray("pages") ?: JSONArray()
            val pages = buildList(pagesArray.length()) {
                for (i in 0 until pagesArray.length()) {
                    add(PageItem.fromJson(pagesArray.getJSONObject(i)))
                }
            }
            return PdfProject(
                id = obj.getString("id"),
                name = obj.optString("name", "Untitled PDF"),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                pages = pages,
                lastExportedFileName = obj.optString("lastExportedFileName").takeIf { it.isNotBlank() }
            )
        }
    }
}
