package com.swayink.studio.core.engine

import kotlinx.serialization.Serializable

@Serializable
enum class BrushCategory(val displayName: String) {
    KLASIK("Klasik"),
    ANIMASYONLU("Animasyonlu"),
    EFEKT_SILGI("Efekt & Silgi")
}

@Serializable
enum class BrushType {
    // Klasik
    GRAPHITE_PENCIL,
    INK_GPEN,
    WAX_CRAYON,
    CHARCOAL,
    CHISEL_MARKER,
    WATERCOLOR,

    // Animasyonlu
    WIGGLE_INK,
    WAVE_LIQUID,
    PULSE_BREATH,
    FRAME_ECHO,
    ELECTRIC_NEON,
    SPARKLE_DUST,
    CHROMATIC_FLOW,
    BUBBLE_POP,
    MARCHING_STITCH,
    FLAME_EMBER,
    ORBIT_RIBBON,

    // Efekt & Silgi
    PIXEL_RETRO,
    HARD_ERASER,
    SOFT_ERASER
}

data class BrushSpec(
    val type: BrushType,
    val displayName: String,
    val description: String,
    val category: BrushCategory,
    val defaultSize: Float,
    val minSize: Float,
    val maxSize: Float,
    val defaultOpacity: Float,
    val baseBoilPx: Float,
    val tiltStrength: Float,
    val pressureWeight: Float,
    val defaultStabilization: Float,
    val isEraser: Boolean = false,
    val isAnimated: Boolean = false
)

object BrushCatalog {
    val all: List<BrushSpec> = listOf(
        // Klasik Fircalar
        BrushSpec(
            type = BrushType.GRAPHITE_PENCIL,
            displayName = "Grafit Kalem",
            description = "Eğim hassasiyetli dokulu kurşun kalem",
            category = BrushCategory.KLASIK,
            defaultSize = 8f,
            minSize = 2f,
            maxSize = 60f,
            defaultOpacity = 0.88f,
            baseBoilPx = 0f,
            tiltStrength = 1.0f,
            pressureWeight = 0.85f,
            defaultStabilization = 0.25f
        ),
        BrushSpec(
            type = BrushType.INK_GPEN,
            displayName = "Çini G-Kalem",
            description = "Keskin uçlu, basınca duyarlı çini mürekkep",
            category = BrushCategory.KLASIK,
            defaultSize = 12f,
            minSize = 2f,
            maxSize = 90f,
            defaultOpacity = 1f,
            baseBoilPx = 0f,
            tiltStrength = 0.25f,
            pressureWeight = 1.0f,
            defaultStabilization = 0.45f
        ),
        BrushSpec(
            type = BrushType.WAX_CRAYON,
            displayName = "Pastel Boya",
            description = "Kuru kâğıt dokulu çok telli pastel",
            category = BrushCategory.KLASIK,
            defaultSize = 22f,
            minSize = 6f,
            maxSize = 110f,
            defaultOpacity = 0.92f,
            baseBoilPx = 2.8f,
            tiltStrength = 0.8f,
            pressureWeight = 0.65f,
            defaultStabilization = 0.2f
        ),
        BrushSpec(
            type = BrushType.CHARCOAL,
            displayName = "Kömür Kalem",
            description = "Kalemi yatırınca genişleyen füzen gölge",
            category = BrushCategory.KLASIK,
            defaultSize = 28f,
            minSize = 8f,
            maxSize = 140f,
            defaultOpacity = 0.78f,
            baseBoilPx = 0f,
            tiltStrength = 1.25f,
            pressureWeight = 0.75f,
            defaultStabilization = 0.2f
        ),
        BrushSpec(
            type = BrushType.CHISEL_MARKER,
            displayName = "Kesik Uç Marker",
            description = "Yön ve eğim açısını izleyen kesik keçeli",
            category = BrushCategory.KLASIK,
            defaultSize = 26f,
            minSize = 6f,
            maxSize = 120f,
            defaultOpacity = 0.82f,
            baseBoilPx = 0f,
            tiltStrength = 0.9f,
            pressureWeight = 0.45f,
            defaultStabilization = 0.35f
        ),
        BrushSpec(
            type = BrushType.WATERCOLOR,
            displayName = "Suluboya Yıkama",
            description = "Yumuşak kenarlı şeffaf pigment katmanı",
            category = BrushCategory.KLASIK,
            defaultSize = 36f,
            minSize = 10f,
            maxSize = 160f,
            defaultOpacity = 0.55f,
            baseBoilPx = 0f,
            tiltStrength = 0.75f,
            pressureWeight = 0.7f,
            defaultStabilization = 0.3f
        ),

        // Animasyonlu Fircalar
        BrushSpec(
            type = BrushType.WIGGLE_INK,
            displayName = "Titrek Mürekkep",
            description = "El çizimi canlı çizgi titreşimi (Boil)",
            category = BrushCategory.ANIMASYONLU,
            defaultSize = 14f,
            minSize = 3f,
            maxSize = 90f,
            defaultOpacity = 1f,
            baseBoilPx = 6.5f,
            tiltStrength = 0.25f,
            pressureWeight = 0.85f,
            defaultStabilization = 0.35f,
            isAnimated = true
        ),
        BrushSpec(
            type = BrushType.WAVE_LIQUID,
            displayName = "Dalgalı Akış",
            description = "Çizgi boyunca akan sinüs dalgası",
            category = BrushCategory.ANIMASYONLU,
            defaultSize = 14f,
            minSize = 3f,
            maxSize = 80f,
            defaultOpacity = 1f,
            baseBoilPx = 1.4f,
            tiltStrength = 0.2f,
            pressureWeight = 0.75f,
            defaultStabilization = 0.45f,
            isAnimated = true
        ),
        BrushSpec(
            type = BrushType.PULSE_BREATH,
            displayName = "Nefes Alan Nabız",
            description = "Kalınlığı ritmik olarak büyüyüp küçülür",
            category = BrushCategory.ANIMASYONLU,
            defaultSize = 16f,
            minSize = 4f,
            maxSize = 95f,
            defaultOpacity = 1f,
            baseBoilPx = 1.8f,
            tiltStrength = 0.2f,
            pressureWeight = 0.7f,
            defaultStabilization = 0.4f,
            isAnimated = true
        ),
        BrushSpec(
            type = BrushType.FRAME_ECHO,
            displayName = "Kare Yankısı",
            description = "Çizginin yanında kayan hayalet izler",
            category = BrushCategory.ANIMASYONLU,
            defaultSize = 13f,
            minSize = 3f,
            maxSize = 80f,
            defaultOpacity = 0.95f,
            baseBoilPx = 3.2f,
            tiltStrength = 0.2f,
            pressureWeight = 0.8f,
            defaultStabilization = 0.4f,
            isAnimated = true
        ),
        BrushSpec(
            type = BrushType.ELECTRIC_NEON,
            displayName = "Elektrik Neon",
            description = "Titreşen parlak ışık halesi ve kıvılcım",
            category = BrushCategory.ANIMASYONLU,
            defaultSize = 15f,
            minSize = 4f,
            maxSize = 85f,
            defaultOpacity = 1f,
            baseBoilPx = 3.4f,
            tiltStrength = 0.15f,
            pressureWeight = 0.65f,
            defaultStabilization = 0.35f,
            isAnimated = true
        ),
        BrushSpec(
            type = BrushType.SPARKLE_DUST,
            displayName = "Parıltı Tozu",
            description = "Çizgi üzerinde yanıp sönen yıldız kıvılcımları",
            category = BrushCategory.ANIMASYONLU,
            defaultSize = 18f,
            minSize = 6f,
            maxSize = 100f,
            defaultOpacity = 1f,
            baseBoilPx = 2.0f,
            tiltStrength = 0.2f,
            pressureWeight = 0.6f,
            defaultStabilization = 0.3f,
            isAnimated = true
        ),
        BrushSpec(
            type = BrushType.CHROMATIC_FLOW,
            displayName = "Renk Şelalesi",
            description = "Çizgi boyunca akan canlı gökkuşağı geçişi",
            category = BrushCategory.ANIMASYONLU,
            defaultSize = 16f,
            minSize = 4f,
            maxSize = 95f,
            defaultOpacity = 1f,
            baseBoilPx = 2.2f,
            tiltStrength = 0.2f,
            pressureWeight = 0.75f,
            defaultStabilization = 0.4f,
            isAnimated = true
        ),
        BrushSpec(
            type = BrushType.BUBBLE_POP,
            displayName = "Kabarcık Dizi",
            description = "Nefes alıp sallanan parlak baloncuklar",
            category = BrushCategory.ANIMASYONLU,
            defaultSize = 22f,
            minSize = 8f,
            maxSize = 110f,
            defaultOpacity = 0.92f,
            baseBoilPx = 2.2f,
            tiltStrength = 0.15f,
            pressureWeight = 0.75f,
            defaultStabilization = 0.3f,
            isAnimated = true
        ),
        BrushSpec(
            type = BrushType.MARCHING_STITCH,
            displayName = "Yürüyen Dikiş",
            description = "İlerleyen kesikli el dikişi animasyonu",
            category = BrushCategory.ANIMASYONLU,
            defaultSize = 10f,
            minSize = 3f,
            maxSize = 55f,
            defaultOpacity = 1f,
            baseBoilPx = 2.4f,
            tiltStrength = 0.1f,
            pressureWeight = 0.4f,
            defaultStabilization = 0.45f,
            isAnimated = true
        ),
        BrushSpec(
            type = BrushType.FLAME_EMBER,
            displayName = "Alev Kıvılcımı",
            description = "Yukarı yükselen köz ve titrek alev çizgisi",
            category = BrushCategory.ANIMASYONLU,
            defaultSize = 18f,
            minSize = 5f,
            maxSize = 100f,
            defaultOpacity = 0.95f,
            baseBoilPx = 4.2f,
            tiltStrength = 0.2f,
            pressureWeight = 0.75f,
            defaultStabilization = 0.3f,
            isAnimated = true
        ),
        BrushSpec(
            type = BrushType.ORBIT_RIBBON,
            displayName = "Sarmal Şerit",
            description = "Birbirine dolanarak akan çift sarmal şerit",
            category = BrushCategory.ANIMASYONLU,
            defaultSize = 15f,
            minSize = 4f,
            maxSize = 85f,
            defaultOpacity = 1f,
            baseBoilPx = 1.6f,
            tiltStrength = 0.2f,
            pressureWeight = 0.75f,
            defaultStabilization = 0.4f,
            isAnimated = true
        ),

        // Efekt ve Silgiler
        BrushSpec(
            type = BrushType.PIXEL_RETRO,
            displayName = "Piksel Fırça",
            description = "Izgaraya oturan net retro piksel blokları",
            category = BrushCategory.EFEKT_SILGI,
            defaultSize = 18f,
            minSize = 4f,
            maxSize = 90f,
            defaultOpacity = 1f,
            baseBoilPx = 0.6f,
            tiltStrength = 0f,
            pressureWeight = 0.25f,
            defaultStabilization = 0.1f,
            isAnimated = false
        ),
        BrushSpec(
            type = BrushType.HARD_ERASER,
            displayName = "Keskin Silgi",
            description = "Aktif katmandan net ve keskin silme",
            category = BrushCategory.EFEKT_SILGI,
            defaultSize = 28f,
            minSize = 4f,
            maxSize = 160f,
            defaultOpacity = 1f,
            baseBoilPx = 0f,
            tiltStrength = 0f,
            pressureWeight = 0.6f,
            defaultStabilization = 0.25f,
            isEraser = true
        ),
        BrushSpec(
            type = BrushType.SOFT_ERASER,
            displayName = "Yumuşak Silgi",
            description = "Geçişli ve yumuşak kenarlı silgi",
            category = BrushCategory.EFEKT_SILGI,
            defaultSize = 42f,
            minSize = 8f,
            maxSize = 180f,
            defaultOpacity = 0.85f,
            baseBoilPx = 0f,
            tiltStrength = 0.2f,
            pressureWeight = 0.7f,
            defaultStabilization = 0.25f,
            isEraser = true
        )
    )

    private val byType: Map<BrushType, BrushSpec> = all.associateBy { it.type }

    fun spec(type: BrushType): BrushSpec = byType.getValue(type)

    fun byCategory(category: BrushCategory): List<BrushSpec> =
        all.filter { it.category == category }
}
