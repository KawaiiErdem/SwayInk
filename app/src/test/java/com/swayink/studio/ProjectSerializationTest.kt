package com.swayink.studio

import com.swayink.studio.core.engine.AnimationFrame
import com.swayink.studio.core.engine.AppLanguage
import com.swayink.studio.core.engine.BrushType
import com.swayink.studio.core.engine.DrawingLayer
import com.swayink.studio.core.engine.InputDrawMode
import com.swayink.studio.core.engine.LayerBlendMode
import com.swayink.studio.core.engine.LayerImage
import com.swayink.studio.core.engine.LayerMotion
import com.swayink.studio.core.engine.LayerTransformEffect
import com.swayink.studio.core.engine.MotionEasing
import com.swayink.studio.core.engine.MotionEffectType
import com.swayink.studio.core.engine.PivotMode
import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.RadialMenuSlotAction
import com.swayink.studio.core.engine.RadialMenuTriggerMode
import com.swayink.studio.core.engine.SPenSettings
import com.swayink.studio.core.engine.SavedBrushPreset
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import com.swayink.studio.core.engine.StudioThemePreset
import com.swayink.studio.core.engine.StylusButtonAction
import com.swayink.studio.data.StudioJson
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectSerializationTest {

    @Test
    fun projectDocumentRoundTripsWithAllMotionAndBrushFields() {
        val doc = ProjectDocument(
            id = "proj-1",
            name = "Dirsek Animasyonu",
            canvasWidth = 1920,
            canvasHeight = 1200,
            transparentBackground = true,
            loopDurationSec = 2.5f,
            playbackFps = 24,
            onionSkinEnabled = true,
            frames = listOf(
                AnimationFrame(
                    id = "frame-1",
                    layers = listOf(
                        DrawingLayer(
                            id = "layer-1",
                            name = "Sağ Kol",
                            visible = true,
                            locked = false,
                            opacity = 0.85f,
                            blendMode = LayerBlendMode.MULTIPLY,
                            strokes = listOf(
                                Stroke(
                                    id = "s-1",
                                    seed = 98765,
                                    brushType = BrushType.ORBIT_RIBBON,
                                    colorArgb = 0xFFE85A34.toInt(),
                                    baseSize = 18f,
                                    opacity = 0.9f,
                                    pressureToOpacity = true,
                                    wiggleIntensity = 1.4f,
                                    animSpeed = 1.25f,
                                    createdOrder = 3L,
                                    points = listOf(
                                        StrokePoint(100f, 200f, 0.4f, 0.2f, 0.5f, 0),
                                        StrokePoint(250f, 340f, 0.9f, 0.5f, 0.7f, 16)
                                    )
                                )
                            ),
                            motion = LayerMotion(
                                boilEnabled = true,
                                boilAmplitude = 3.2f,
                                boilFps = 10,
                                boilLoopFrames = 6,
                                pivotMode = PivotMode.CUSTOM,
                                pivotX = 810f,
                                pivotY = 620f,
                                effects = listOf(
                                    LayerTransformEffect(
                                        id = "eff-1",
                                        type = MotionEffectType.SWING,
                                        intensity = 22f,
                                        cyclesPerLoop = 2,
                                        phaseDeg = 45f,
                                        easing = MotionEasing.SPRING,
                                        reverseDirection = true
                                    ),
                                    LayerTransformEffect(
                                        id = "eff-2",
                                        type = MotionEffectType.ZOOM_PULSE,
                                        intensity = 0.15f,
                                        cyclesPerLoop = 1
                                    )
                                )
                            )
                        )
                    )
                )
            ),
            activeFrameIndex = 0,
            activeLayerId = "layer-1"
        )

        val encoded = StudioJson.codec.encodeToString(doc)
        val decoded = StudioJson.codec.decodeFromString<ProjectDocument>(encoded)
        assertEquals(doc, decoded)
    }

    @Test
    fun spenSettingsRoundTripsAllBindings() {
        val settings = SPenSettings(
            stylusOnlyDrawing = true,
            pressureGamma = 1.35f,
            hoverButtonAction = StylusButtonAction.RADIAL_MENU,
            touchHoldButtonAction = StylusButtonAction.EYEDROPPER,
            hoverDoubleClickAction = StylusButtonAction.UNDO,
            radialMenuMode = RadialMenuTriggerMode.HOLD_AND_RELEASE,
            radialMenuSlots = listOf(
                RadialMenuSlotAction.BRUSH,
                RadialMenuSlotAction.ERASER,
                RadialMenuSlotAction.COLOR_WHEEL,
                RadialMenuSlotAction.PIVOT_EDIT,
                RadialMenuSlotAction.UNDO,
                RadialMenuSlotAction.REDO,
                RadialMenuSlotAction.LAYERS,
                RadialMenuSlotAction.PLAY_PAUSE
            ),
            leftHandedMode = true,
            themePreset = StudioThemePreset.SU_YESILI,
            darkTheme = false,
            autoFadeUiOnPen = true
        )

        val json = StudioJson.codec.encodeToString(settings)
        val decoded = StudioJson.codec.decodeFromString<SPenSettings>(json)
        assertEquals(settings, decoded)
    }

    @Test
    fun layerImageAndV110SettingsRoundTripCleanly() {
        val doc = ProjectDocument(
            id = "proj-photo",
            name = "Photo Trace",
            frames = listOf(
                AnimationFrame(
                    id = "frame-1",
                    layers = listOf(
                        DrawingLayer(
                            id = "photo-layer",
                            name = "Background Photo",
                            image = LayerImage(
                                assetFileName = "photo_123.png",
                                x = 120f,
                                y = 80f,
                                width = 1280f,
                                height = 720f,
                                rotationDeg = 12.5f,
                                scale = 1.25f,
                                opacity = 0.72f
                            )
                        )
                    )
                )
            ),
            activeLayerId = "photo-layer"
        )

        val docJson = StudioJson.codec.encodeToString(doc)
        val decodedDoc = StudioJson.codec.decodeFromString<ProjectDocument>(docJson)
        assertEquals(doc, decodedDoc)

        val settings = SPenSettings(
            inputDrawMode = InputDrawMode.AUTO_SMART,
            radialMenuSlots = listOf(
                RadialMenuSlotAction.ADD_PHOTO,
                RadialMenuSlotAction.COLOR_WHEEL,
                RadialMenuSlotAction.ERASER,
                RadialMenuSlotAction.EYEDROPPER,
                RadialMenuSlotAction.UNDO,
                RadialMenuSlotAction.REDO,
                RadialMenuSlotAction.LAYERS,
                RadialMenuSlotAction.PLAY_PAUSE
            ),
            language = AppLanguage.JA,
            updateRepoSlug = "swayink/studio"
        )

        val settingsJson = StudioJson.codec.encodeToString(settings)
        val decodedSettings = StudioJson.codec.decodeFromString<SPenSettings>(settingsJson)
        assertEquals(settings, decodedSettings)
    }

    @Test
    fun strokePressureToSizeSerializesAndDefaultsTrueForLegacyJson() {
        val stroke = Stroke(
            id = "s-p",
            brushType = BrushType.INK_GPEN,
            pressureToSize = false,
            pressureToOpacity = true,
            points = listOf(StrokePoint(10f, 20f, 0.4f), StrokePoint(40f, 50f, 0.9f))
        )
        val encoded = StudioJson.codec.encodeToString(stroke)
        val decoded = StudioJson.codec.decodeFromString<Stroke>(encoded)
        assertEquals(false, decoded.pressureToSize)
        assertEquals(true, decoded.pressureToOpacity)

        val legacyJson = """{"id":"legacy-1","seed":42,"points":[{"x":0.0,"y":0.0}]}"""
        val decodedLegacy = StudioJson.codec.decodeFromString<Stroke>(legacyJson)
        assertEquals(true, decodedLegacy.pressureToSize)
    }

    @Test
    fun spenSettingsDefaultRepoAndConflictFreeFlagsRoundTripCleanly() {
        val defaults = SPenSettings()
        assertEquals("KawaiiErdem/SwayInk", SPenSettings.DEFAULT_UPDATE_REPO)
        assertEquals("KawaiiErdem/SwayInk", defaults.updateRepoSlug)
        assertEquals(true, defaults.smartButtonTapRadialMenu)
        assertEquals(true, defaults.fingerLongPressRadialMenu)

        val customized = SPenSettings(
            smartButtonTapRadialMenu = false,
            fingerLongPressRadialMenu = true,
            updateRepoSlug = "KawaiiErdem/SwayInk",
            hasSeenBrandStylusGuide = true,
            collabDisplayName = "TabletArtist",
            lastSelectedBrush = BrushType.INK_GPEN,
            lastDrawBrush = BrushType.INK_GPEN,
            brushPresets = mapOf(
                BrushType.INK_GPEN to SavedBrushPreset(
                    size = 4.5f,
                    opacity = 0.85f,
                    wiggleIntensity = 0.5f,
                    animSpeed = 1.4f,
                    stabilization = 0.62f
                )
            ),
            savedRecentColors = listOf(0xFFE85A34.toInt(), 0xFF3E7CB1.toInt()),
            savedActiveColorArgb = 0xFFE85A34.toInt()
        )
        val encoded = StudioJson.codec.encodeToString(customized)
        val decoded = StudioJson.codec.decodeFromString<SPenSettings>(encoded)
        assertEquals(customized, decoded)

        val legacySettingsJson = """{"stylusOnlyDrawing":true,"updateRepoSlug":""}"""
        val decodedLegacy = StudioJson.codec.decodeFromString<SPenSettings>(legacySettingsJson)
        assertEquals(true, decodedLegacy.smartButtonTapRadialMenu)
        assertEquals(true, decodedLegacy.fingerLongPressRadialMenu)
        assertEquals(false, decodedLegacy.hasSeenBrandStylusGuide)
        assertEquals("", decodedLegacy.collabDisplayName)
        assertEquals(BrushType.WIGGLE_INK, decodedLegacy.lastSelectedBrush)
        assertEquals(null, decodedLegacy.savedActiveColorArgb)
    }
}
