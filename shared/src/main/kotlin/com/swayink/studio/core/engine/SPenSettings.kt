package com.swayink.studio.core.engine

import kotlinx.serialization.Serializable

@Serializable
enum class StylusButtonAction(val displayName: String, val description: String) {
    RADIAL_MENU("Yuvarlak Hızlı Menü", "İmleç altında animasyonlu dairesel menüyü açar"),
    TEMP_ERASER("Geçici Silgi", "Basılıyken veya basıldığında silgiye geçer"),
    TOGGLE_BRUSH_ERASER("Kalem / Silgi Geçişi", "Fırça ile silgi arasında geçiş yapar"),
    EYEDROPPER("Renk Damlası", "Tuvalden anında renk örnekler"),
    UNDO("Geri Al", "Son çizim veya düzenleme adımını geri alır"),
    REDO("İleri Al", "Geri alınan adımı tekrar uygular"),
    COLOR_PANEL("Renk Seçici Paneli", "Renk tekerleği panelini açıp kapatır"),
    LAYER_MOTION("Katman Animasyonları", "Seçili katmanın hareket ayarlarını açar"),
    PLAY_PAUSE("Oynat / Durdur", "Animasyon önizlemesini başlatır veya durdurur"),
    PAN_CANVAS("Tuvali Kaydır", "S Pen ile tuvali sürükleyerek taşır"),
    NONE("Devre Dışı", "Atanmış eylem yok")
}

@Serializable
enum class RadialMenuTriggerMode(val displayName: String, val description: String) {
    TAP_TO_SELECT("Aç ve Dokunarak Seç", "Tuşa basınca menü açılır, kalemle dilime dokunarak seçersiniz"),
    HOLD_AND_RELEASE("Basılı Tut ve Bırak", "Tuş basılıyken imleci dilime götürüp bırakınca seçilir")
}

@Serializable
enum class RadialMenuSlotAction(val label: String, val shortLabel: String) {
    BRUSH("Fırçalar", "Fırça"),
    ERASER("Silgi", "Silgi"),
    EYEDROPPER("Renk Al", "Damla"),
    COLOR_WHEEL("Renk Seç", "Renk"),
    UNDO("Geri Al", "Geri"),
    REDO("İleri Al", "İleri"),
    LAYER_MOTION("Hareket", "Hareket"),
    PLAY_PAUSE("Oynat", "Oynat"),
    LAYERS("Katmanlar", "Katman"),
    PIVOT_EDIT("Pivot Taşı", "Pivot"),
    TOGGLE_GRID("Izgara", "Izgara"),
    ONION_SKIN("Soğan Kabuğu", "Kabuk"),
    FIT_CANVAS("Tuvali Sığdır", "Sığdır"),
    CLEAR_LAYER("Katmanı Temizle", "Temizle"),
    ADD_PHOTO("Fotoğraf Ekle", "Foto")
}

@Serializable
enum class AppLanguage(val code: String, val nativeName: String) {
    TR("tr", "Türkçe"),
    EN("en", "English"),
    JA("ja", "日本語"),
    ZH("zh", "简体中文"),
    RU("ru", "Русский")
}

@Serializable
enum class InputDrawMode {
    AUTO_SMART,
    FINGER_AND_STYLUS,
    STYLUS_ONLY
}

@Serializable
enum class StudioThemePreset(val displayName: String, val previewHex: Long) {
    SAKURA("Sakura", 0xFFFFB0C8),
    SU_YESILI("Su Yeşili", 0xFF78D9C8),
    ORMAN_YESILI("Yeşil", 0xFF9CD69E),
    OKYANUS("Okyanus", 0xFFA2C9FF),
    LAVANTA("Lavanta", 0xFFCFBDFE),
    SEFTALI("Şeftali", 0xFFFFB599),
    KOMUR("Kömür", 0xFFC8C6C4),
    SISTEM("Sistem (Dinamik)", 0xFF90CAF9)
}

@Serializable
data class SavedBrushPreset(
    val size: Float,
    val opacity: Float,
    val wiggleIntensity: Float = 1f,
    val animSpeed: Float = 1f,
    val stabilization: Float = 0.35f
)

@Serializable
data class SPenSettings(
    val stylusOnlyDrawing: Boolean = true,
    val inputDrawMode: InputDrawMode = InputDrawMode.AUTO_SMART,
    val pressureToSize: Boolean = true,
    val pressureToOpacity: Boolean = false,
    val pressureGamma: Float = 1.0f,
    val tiltEnabled: Boolean = true,
    val tiltSensitivity: Float = 1.0f,
    val hoverPreviewEnabled: Boolean = true,
    val hoverShowTiltIndicator: Boolean = true,
    val motionPredictionEnabled: Boolean = true,
    val hoverButtonAction: StylusButtonAction = StylusButtonAction.RADIAL_MENU,
    val touchHoldButtonAction: StylusButtonAction = StylusButtonAction.TEMP_ERASER,
    val hoverDoubleClickAction: StylusButtonAction = StylusButtonAction.NONE,
    val radialMenuMode: RadialMenuTriggerMode = RadialMenuTriggerMode.TAP_TO_SELECT,
    val radialMenuSlots: List<RadialMenuSlotAction> = defaultRadialSlots(),
    val twoFingerTapUndo: Boolean = true,
    val threeFingerTapRedo: Boolean = true,
    val leftHandedMode: Boolean = false,
    val hapticFeedbackEnabled: Boolean = true,
    val themePreset: StudioThemePreset = StudioThemePreset.SAKURA,
    val darkTheme: Boolean = true,
    val autoFadeUiOnPen: Boolean = true,
    val smartButtonTapRadialMenu: Boolean = true,
    val fingerLongPressRadialMenu: Boolean = true,
    val language: AppLanguage = AppLanguage.TR,
    val updateRepoSlug: String = DEFAULT_UPDATE_REPO,
    val lastSelectedBrush: BrushType = BrushType.WIGGLE_INK,
    val lastDrawBrush: BrushType = BrushType.WIGGLE_INK,
    val brushPresets: Map<BrushType, SavedBrushPreset> = emptyMap(),
    val savedRecentColors: List<Int> = emptyList(),
    val savedActiveColorArgb: Int? = null,
    val hasSeenBrandStylusGuide: Boolean = false,
    val collabDisplayName: String = "",
    val communitySupabaseUrl: String = DEFAULT_COMMUNITY_SUPABASE_URL,
    val communitySupabaseAnonKey: String = DEFAULT_COMMUNITY_SUPABASE_ANON_KEY,
    val communityAccessToken: String = "",
    val communityRefreshToken: String = "",
    val communityUserId: String = "",
    val communityDisplayName: String = "",
    val communityEmail: String = "",
    val communityIsAnonymous: Boolean = true,
    val templateCatalogUrl: String = ""
) {
    fun resolvedCommunitySupabaseUrl(): String =
        communitySupabaseUrl.ifBlank { DEFAULT_COMMUNITY_SUPABASE_URL }

    fun resolvedCommunitySupabaseAnonKey(): String =
        communitySupabaseAnonKey.ifBlank { DEFAULT_COMMUNITY_SUPABASE_ANON_KEY }

    companion object {
        const val DEFAULT_UPDATE_REPO = "KawaiiErdem/SwayInk"
        const val DEFAULT_COMMUNITY_SUPABASE_URL = "https://vmfqprydcdcflbhpzaeu.supabase.co"
        const val DEFAULT_COMMUNITY_SUPABASE_ANON_KEY = "sb_publishable_96ESSGt9pNWEN19runAenQ_Mc5DKtFD"

        fun defaultRadialSlots(): List<RadialMenuSlotAction> = listOf(
            RadialMenuSlotAction.BRUSH,
            RadialMenuSlotAction.ERASER,
            RadialMenuSlotAction.EYEDROPPER,
            RadialMenuSlotAction.COLOR_WHEEL,
            RadialMenuSlotAction.UNDO,
            RadialMenuSlotAction.REDO,
            RadialMenuSlotAction.LAYER_MOTION,
            RadialMenuSlotAction.PLAY_PAUSE
        )
    }
}
