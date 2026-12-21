package com.swayink.studio

import com.swayink.studio.core.engine.BrushType
import com.swayink.studio.core.engine.DrawingLayer
import com.swayink.studio.core.engine.LayerRenderCacheSupport
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import com.swayink.studio.templates.OfflineTemplateLibrary
import com.swayink.studio.templates.TemplateCatalogClient
import com.swayink.studio.templates.TemplateCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineTemplateLibraryTest {

    @Test
    fun offlineLibraryContainsExactly500UniqueValidTemplates() {
        val all = OfflineTemplateLibrary.all
        assertEquals(500, all.size)

        val ids = all.map { it.id }.toSet()
        assertEquals("All template IDs must be unique", 500, ids.size)

        val titles = all.map { it.titleTr.trim() }.toSet()
        assertEquals("All template Turkish titles must be unique", 500, titles.size)

        for (tpl in all) {
            assertTrue("Title blank for ${tpl.id}", tpl.titleTr.isNotBlank())
            val ops = tpl.buildOps()
            assertTrue("No ops generated for ${tpl.id}", ops.isNotEmpty())
        }
    }

    @Test
    fun offlineLibrarySearchAndCategoryFiltersWork() {
        val anime = OfflineTemplateLibrary.filter(category = TemplateCategory.ANIME)
        assertEquals(70, anime.size)

        val mandalas = OfflineTemplateLibrary.filter(query = "mandala")
        assertTrue(mandalas.size >= 45)

        val perspective = OfflineTemplateLibrary.filter(category = TemplateCategory.GUIDES, query = "perspektif")
        assertTrue(perspective.size >= 10)
    }

    @Test
    fun customCatalogParserSupportsEnvelopeAndArrayFormats() {
        val client = TemplateCatalogClient()
        val arrayJson = """[{"id":"a1","title_tr":"Kedi Boyama","category":"animals","image_url":"https://example.com/a.png","thumbnail_url":"https://example.com/a.png","license":"CC0","source_name":"Test"}]"""
        val fromArray = client.parseCustomCatalog(arrayJson)
        assertEquals(1, fromArray.size)
        assertEquals("Kedi Boyama", fromArray[0].titleTr)

        val envJson = """{"version":1,"name":"Custom","templates":[{"id":"b1","title_tr":"Ev Eskizi","category":"architecture","image_url":"https://example.com/b.png","thumbnail_url":"https://example.com/b.png","license":"Public domain","source_name":"Custom"}]}"""
        val fromEnv = client.parseCustomCatalog(envJson)
        assertEquals(1, fromEnv.size)
        assertEquals("Ev Eskizi", fromEnv[0].titleTr)
    }

    @Test
    fun mixedSpeedBoilOnlyLayerUsesCompact12BucketQuantization() {
        val layer = DrawingLayer(
            strokes = listOf(
                Stroke(
                    brushType = BrushType.WIGGLE_INK,
                    animSpeed = 1.0f,
                    points = listOf(StrokePoint(10f, 10f, 0.5f), StrokePoint(50f, 50f, 0.5f))
                ),
                Stroke(
                    brushType = BrushType.WIGGLE_INK,
                    animSpeed = 1.8f,
                    points = listOf(StrokePoint(20f, 20f, 0.5f), StrokePoint(60f, 60f, 0.5f))
                )
            )
        )
        val buckets = (0 until 60).map { frame ->
            LayerRenderCacheSupport.quantizeLayerTime(layer, frame / 15f, 3.0f).first
        }.toSet()
        assertFalse(buckets.isEmpty())
        assertTrue("Expected <=12 buckets for mixed-speed BOIL_ONLY layer, got ${buckets.size}", buckets.size <= 12)
    }
}
