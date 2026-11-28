package com.swayink.studio

import com.swayink.studio.core.engine.AppLanguage
import com.swayink.studio.core.engine.BrushCategory
import com.swayink.studio.core.engine.BrushType
import com.swayink.studio.core.engine.InputDrawMode
import com.swayink.studio.core.engine.LayerBlendMode
import com.swayink.studio.core.engine.MotionEasing
import com.swayink.studio.core.engine.MotionEffectType
import com.swayink.studio.core.engine.PivotMode
import com.swayink.studio.core.engine.RadialMenuSlotAction
import com.swayink.studio.core.engine.RadialMenuTriggerMode
import com.swayink.studio.core.engine.StudioThemePreset
import com.swayink.studio.core.engine.StylusButtonAction
import com.swayink.studio.i18n.stringsFor
import com.swayink.studio.update.AppUpdater
import com.swayink.studio.update.SemVerComparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun semVerComparatorHandlesStandardPrefixedAndPreReleaseTags() {
        assertTrue(SemVerComparator.isNewerVersion("v1.1.0", "1.0.0"))
        assertTrue(SemVerComparator.isNewerVersion("1.2.0", "1.1.9"))
        assertTrue(SemVerComparator.isNewerVersion("2.0", "1.9.9"))
        assertTrue(SemVerComparator.isNewerVersion("1.1.0", "1.1.0-rc1"))
        assertTrue(SemVerComparator.isNewerVersion("v1.1.0-beta2", "v1.1.0-beta1"))

        assertFalse(SemVerComparator.isNewerVersion("v1.1.0", "1.1.0"))
        assertFalse(SemVerComparator.isNewerVersion("1.0.9", "1.1.0"))
        assertFalse(SemVerComparator.isNewerVersion("1.1.0-rc1", "1.1.0"))
        assertFalse(SemVerComparator.isNewerVersion("V1.1.0", "1.1.0"))
    }

    @Test
    fun allFiveLanguagesHaveCompleteNonEmptyStringsAndAllTwentyBrushes() {
        assertEquals(5, AppLanguage.entries.size)
        assertEquals(20, BrushType.entries.size)

        for (lang in AppLanguage.entries) {
            val strings = stringsFor(lang)
            assertTrue("appTitle empty for $lang", strings.appTitle.isNotBlank())
            assertTrue("cancel empty for $lang", strings.cancel.isNotBlank())
            assertTrue("save empty for $lang", strings.save.isNotBlank())
            assertTrue("updateTitle empty for $lang", strings.updateTitle.isNotBlank())
            assertTrue("newDrawing empty for $lang", strings.newDrawing.isNotBlank())

            for (cat in BrushCategory.entries) {
                assertTrue(
                    "Missing brush category $cat for $lang",
                    strings.brushCategory(cat).isNotBlank()
                )
            }
            for (brush in BrushType.entries) {
                assertTrue(
                    "Missing brush name $brush for $lang",
                    strings.brushNames[brush]?.isNotBlank() == true
                )
                assertTrue(
                    "Missing brush description $brush for $lang",
                    strings.brushDescriptions[brush]?.isNotBlank() == true
                )
            }
            for (mode in InputDrawMode.entries) {
                assertTrue("Missing inputMode $mode for $lang", strings.inputModes[mode]?.isNotBlank() == true)
                assertTrue("Missing inputModeDesc $mode for $lang", strings.inputModeDescs[mode]?.isNotBlank() == true)
            }
            for (preset in StudioThemePreset.entries) {
                assertTrue("Missing theme $preset for $lang", strings.themeNames[preset]?.isNotBlank() == true)
            }
            for (slot in RadialMenuSlotAction.entries) {
                assertTrue("Missing radialSlot $slot for $lang", strings.radialSlots[slot]?.isNotBlank() == true)
                assertTrue("Missing radialSlotShort $slot for $lang", strings.radialSlotsShort[slot]?.isNotBlank() == true)
            }
            for (trigger in RadialMenuTriggerMode.entries) {
                assertTrue("Missing radialMode $trigger for $lang", strings.radialModes[trigger]?.isNotBlank() == true)
                assertTrue("Missing radialModeDesc $trigger for $lang", strings.radialModeDescs[trigger]?.isNotBlank() == true)
            }
            for (action in StylusButtonAction.entries) {
                assertTrue("Missing stylusAction $action for $lang", strings.stylusActions[action]?.isNotBlank() == true)
                assertTrue("Missing stylusActionDesc $action for $lang", strings.stylusActionDescs[action]?.isNotBlank() == true)
            }
            for (blend in LayerBlendMode.entries) {
                assertTrue("Missing blendMode $blend for $lang", strings.blendModes[blend]?.isNotBlank() == true)
            }
            for (pivot in PivotMode.entries) {
                assertTrue("Missing pivotMode $pivot for $lang", strings.pivotModes[pivot]?.isNotBlank() == true)
            }
            for (effect in MotionEffectType.entries) {
                assertTrue("Missing motionEffect $effect for $lang", strings.motionEffectNames[effect]?.isNotBlank() == true)
            }
            for (easing in MotionEasing.entries) {
                assertTrue("Missing motionEasing $easing for $lang", strings.motionEasings[easing]?.isNotBlank() == true)
            }
            assertTrue("oemHoverConflictTip empty for $lang", strings.oemHoverConflictTip.isNotBlank())
            assertTrue("smartButtonTapTitle empty for $lang", strings.smartButtonTapTitle.isNotBlank())
            assertTrue("smartButtonTapSub empty for $lang", strings.smartButtonTapSub.isNotBlank())
            assertTrue("fingerLongPressMenuTitle empty for $lang", strings.fingerLongPressMenuTitle.isNotBlank())
            assertTrue("fingerLongPressMenuSub empty for $lang", strings.fingerLongPressMenuSub.isNotBlank())
            assertTrue("presetTabS10 empty for $lang", strings.presetTabS10.isNotBlank())
            assertFalse("Device-specific S10 name in preset for $lang", strings.presetTabS10.contains("s10", ignoreCase = true))
        }
    }

    @Test
    fun normalizeRepoSlugHandlesFullUrlsGitSuffixAndSlashes() {
        assertEquals("KawaiiErdem/SwayInk", AppUpdater.normalizeRepoSlug("KawaiiErdem/SwayInk"))
        assertEquals("KawaiiErdem/SwayInk", AppUpdater.normalizeRepoSlug("https://github.com/KawaiiErdem/SwayInk.git"))
        assertEquals("KawaiiErdem/SwayInk", AppUpdater.normalizeRepoSlug("https://github.com/KawaiiErdem/SwayInk/"))
        assertEquals("KawaiiErdem/SwayInk", AppUpdater.normalizeRepoSlug("github.com/KawaiiErdem/SwayInk"))
        assertEquals("KawaiiErdem/SwayInk", AppUpdater.normalizeRepoSlug("  http://github.com/KawaiiErdem/SwayInk.git  "))
    }
}
