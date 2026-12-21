package com.swayink.studio.templates

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class TemplateCategory(val slug: String, val labelTr: String) {
    ALL("all", "Tümü"),
    ANIME("anime", "Anime & Karakter"),
    ARCHITECTURE("architecture", "Ev & Mimari"),
    ANIMALS("animals", "Hayvanlar"),
    NATURE("nature", "Doğa & Bitkiler"),
    MANDALA("mandala", "Mandala & Boyama"),
    OBJECTS("objects", "Eşya & Hayat"),
    KAWAII("kawaii", "Kawaii & Çizgi"),
    GUIDES("guides", "Rehber & Izgara");

    companion object {
        fun fromSlug(slug: String?): TemplateCategory =
            entries.firstOrNull { it.slug.equals(slug?.trim(), ignoreCase = true) } ?: GUIDES

        fun assignableCategories(): List<TemplateCategory> =
            entries.filter { it != ALL }
    }
}

enum class TemplateSource(val labelTr: String) {
    OFFLINE("Çevrimdışı"),
    REMOTE_CATALOG("Çevrimiçi Telifsiz"),
    COMMUNITY("Topluluk")
}

@Serializable
sealed interface TemplateOp {
    val colorArgb: Int
    val strokeWidth: Float
    val fillArgb: Int?
    val dashed: Boolean

    @Serializable
    @SerialName("line")
    data class Line(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        override val colorArgb: Int = DEFAULT_LINE_INK,
        override val strokeWidth: Float = 3f,
        override val fillArgb: Int? = null,
        override val dashed: Boolean = false
    ) : TemplateOp

    @Serializable
    @SerialName("circle")
    data class Circle(
        val cx: Float,
        val cy: Float,
        val r: Float,
        override val colorArgb: Int = DEFAULT_LINE_INK,
        override val strokeWidth: Float = 3f,
        override val fillArgb: Int? = null,
        override val dashed: Boolean = false
    ) : TemplateOp

    @Serializable
    @SerialName("ellipse")
    data class Ellipse(
        val cx: Float,
        val cy: Float,
        val rx: Float,
        val ry: Float,
        override val colorArgb: Int = DEFAULT_LINE_INK,
        override val strokeWidth: Float = 3f,
        override val fillArgb: Int? = null,
        override val dashed: Boolean = false
    ) : TemplateOp

    @Serializable
    @SerialName("rect")
    data class Rect(
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        val cornerRadius: Float = 0f,
        override val colorArgb: Int = DEFAULT_LINE_INK,
        override val strokeWidth: Float = 3f,
        override val fillArgb: Int? = null,
        override val dashed: Boolean = false
    ) : TemplateOp

    @Serializable
    @SerialName("arc")
    data class Arc(
        val cx: Float,
        val cy: Float,
        val rx: Float,
        val ry: Float,
        val startAngleDeg: Float,
        val sweepAngleDeg: Float,
        override val colorArgb: Int = DEFAULT_LINE_INK,
        override val strokeWidth: Float = 3f,
        override val fillArgb: Int? = null,
        override val dashed: Boolean = false
    ) : TemplateOp

    @Serializable
    @SerialName("polyline")
    data class Polyline(
        val points: List<Pair<Float, Float>>,
        val closed: Boolean = false,
        override val colorArgb: Int = DEFAULT_LINE_INK,
        override val strokeWidth: Float = 3f,
        override val fillArgb: Int? = null,
        override val dashed: Boolean = false
    ) : TemplateOp

    @Serializable
    @SerialName("quad")
    data class Quad(
        val x1: Float,
        val y1: Float,
        val cx: Float,
        val cy: Float,
        val x2: Float,
        val y2: Float,
        override val colorArgb: Int = DEFAULT_LINE_INK,
        override val strokeWidth: Float = 3f,
        override val fillArgb: Int? = null,
        override val dashed: Boolean = false
    ) : TemplateOp

    companion object {
        const val DEFAULT_LINE_INK: Int = 0xFF23222A.toInt()
        const val GUIDE_INK: Int = 0xFF6B84B8.toInt()
        const val SOFT_GUIDE_INK: Int = 0x887C8AA6.toInt()
        const val PAPER_WHITE: Int = 0xFFFFFFFF.toInt()
    }
}

data class DrawingTemplate(
    val id: String,
    val titleTr: String,
    val category: TemplateCategory,
    val tags: List<String> = emptyList(),
    val source: TemplateSource = TemplateSource.OFFLINE,
    val canvasWidth: Int = 1024,
    val canvasHeight: Int = 1024,
    val license: String = "SwayInk CC0",
    val sourceName: String = "SwayInk Dahili",
    val authorName: String? = null,
    val imageUrl: String? = null,
    val thumbnailUrl: String? = null,
    val opsProvider: (() -> List<TemplateOp>)? = null
) {
    fun buildOps(): List<TemplateOp> = opsProvider?.invoke().orEmpty()
}

@Serializable
data class RemoteTemplateEntry(
    val id: String = "",
    @SerialName("title_tr") val titleTr: String = "",
    val category: String = "guides",
    val tags: List<String> = emptyList(),
    @SerialName("image_url") val imageUrl: String = "",
    @SerialName("thumbnail_url") val thumbnailUrl: String = "",
    val license: String = "CC0",
    @SerialName("source_name") val sourceName: String = "Public Domain",
    val width: Int = 1024,
    val height: Int = 1024
)

@Serializable
data class RemoteTemplateCatalogEnvelope(
    val version: Int = 1,
    val name: String = "SwayInk Templates",
    val templates: List<RemoteTemplateEntry> = emptyList()
)
