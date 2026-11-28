package com.swayink.studio

import com.swayink.studio.core.engine.AdaptiveLayoutClassifier
import com.swayink.studio.core.engine.AppLanguage
import com.swayink.studio.core.engine.StudioLayoutMode
import com.swayink.studio.i18n.stringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutTest {

    @Test
    fun classifyDetectsPhonePortraitLandscapeAndTablets() {
        val phonePortraitSmall = AdaptiveLayoutClassifier.classify(360, 800)
        assertEquals(StudioLayoutMode.PHONE_PORTRAIT, phonePortraitSmall.mode)
        assertTrue(phonePortraitSmall.isPhone)
        assertTrue(phonePortraitSmall.isCompactWidth)
        assertTrue(phonePortraitSmall.useBottomSheetInspector)
        assertFalse(phonePortraitSmall.isTablet)

        val phonePortraitStd = AdaptiveLayoutClassifier.classify(412, 915)
        assertEquals(StudioLayoutMode.PHONE_PORTRAIT, phonePortraitStd.mode)

        val phoneLandscapeSmall = AdaptiveLayoutClassifier.classify(800, 360)
        assertEquals(StudioLayoutMode.PHONE_LANDSCAPE, phoneLandscapeSmall.mode)
        assertTrue(phoneLandscapeSmall.isPhone)
        assertTrue(phoneLandscapeSmall.isPhoneLandscape)
        assertFalse(phoneLandscapeSmall.useBottomSheetInspector)

        val phoneLandscapeStd = AdaptiveLayoutClassifier.classify(915, 412)
        assertEquals(StudioLayoutMode.PHONE_LANDSCAPE, phoneLandscapeStd.mode)

        val tabletPortrait600 = AdaptiveLayoutClassifier.classify(600, 960)
        assertEquals(StudioLayoutMode.TABLET, tabletPortrait600.mode)
        assertTrue(tabletPortrait600.isTablet)
        assertTrue(tabletPortrait600.isNarrowHeader)

        val tabletPortrait768 = AdaptiveLayoutClassifier.classify(768, 1024)
        assertEquals(StudioLayoutMode.TABLET, tabletPortrait768.mode)
        assertTrue(tabletPortrait768.isTablet)
        assertTrue(tabletPortrait768.isNarrowHeader)

        val tabletLandscape1280 = AdaptiveLayoutClassifier.classify(1280, 800)
        assertEquals(StudioLayoutMode.TABLET, tabletLandscape1280.mode)
        assertTrue(tabletLandscape1280.isTablet)
        assertFalse(tabletLandscape1280.isNarrowHeader)

        val tabletLandscape1480 = AdaptiveLayoutClassifier.classify(1480, 925)
        assertEquals(StudioLayoutMode.TABLET, tabletLandscape1480.mode)
        assertFalse(tabletLandscape1480.isPhone)
    }

    @Test
    fun computeCanvasFitPaddingReturnsModeSpecificInsets() {
        val portraitInsets = AdaptiveLayoutClassifier.computeCanvasFitPaddingDp(390f, 844f)
        assertEquals(24f, portraitInsets.leftDp, 0.001f)
        assertEquals(84f, portraitInsets.topDp, 0.001f)
        assertEquals(24f, portraitInsets.rightDp, 0.001f)
        assertEquals(92f, portraitInsets.bottomDp, 0.001f)

        val landscapeInsets = AdaptiveLayoutClassifier.computeCanvasFitPaddingDp(844f, 390f)
        assertEquals(56f, landscapeInsets.leftDp, 0.001f)
        assertEquals(58f, landscapeInsets.topDp, 0.001f)
        assertEquals(24f, landscapeInsets.rightDp, 0.001f)
        assertEquals(18f, landscapeInsets.bottomDp, 0.001f)

        val tabletInsets = AdaptiveLayoutClassifier.computeCanvasFitPaddingDp(1280f, 800f)
        assertEquals(56f, tabletInsets.leftDp, 0.001f)
        assertEquals(64f, tabletInsets.topDp, 0.001f)
        assertEquals(56f, tabletInsets.rightDp, 0.001f)
        assertEquals(56f, tabletInsets.bottomDp, 0.001f)
    }

    @Test
    fun mobileLayoutStringsPresentAndNonBlankInAllFiveLanguages() {
        for (lang in AppLanguage.entries) {
            val strings = stringsFor(lang)
            assertTrue("moreOptions blank for $lang", strings.moreOptions.isNotBlank())
            assertTrue("brushListTab blank for $lang", strings.brushListTab.isNotBlank())
            assertTrue("brushTuningTab blank for $lang", strings.brushTuningTab.isNotBlank())
            assertTrue("timelineMenuLabel blank for $lang", strings.timelineMenuLabel.isNotBlank())
            assertTrue("gridMenuLabel blank for $lang", strings.gridMenuLabel.isNotBlank())
        }
    }
}
