package com.ali.menbaradkshk.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** قواعد تكبير الصفحة المصوَّرة — مطابقةً لسلوك «مصحفك». */
class MushafZoomTest {

    @Test
    fun `المقياس محصور بين واحد وأربعة`() {
        assertEquals(1f, MushafZoom.zoom(1f, 0.5f), 0.001f)
        assertEquals(4f, MushafZoom.zoom(3f, 2f), 0.001f)
        assertEquals(2f, MushafZoom.zoom(1f, 2f), 0.001f)
    }

    @Test
    fun `إزاحة قديمة أكبر من حدّ الصندوق الأضيق تُقيَّد به بعد التدوير`() {
        // تكبير ٣×: الحدّ (3-1)*400/2 = 400.
        assertEquals(400f, MushafZoom.clampPan(900f, 3f, 400), 0.001f)
        assertEquals(-400f, MushafZoom.clampPan(-900f, 3f, 400), 0.001f)
        assertEquals(120f, MushafZoom.clampPan(120f, 3f, 400), 0.001f)
    }

    @Test
    fun `بلا تكبير أو بلا مقاس لا إزاحة`() {
        assertEquals(0f, MushafZoom.clampPan(120f, 1f, 400), 0.001f)
        assertEquals(0f, MushafZoom.clampPan(120f, 3f, 0), 0.001f)
    }

    @Test
    fun `السحب وراء الحافّة يُجمع في جهة واحدة ويصفّره الرجوع أو الضمّة`() {
        var pull = MushafZoom.edgePull(0f, 30f, 1f)
        pull = MushafZoom.edgePull(pull, 30f, 1f)
        assertEquals(60f, pull, 0.001f)
        assertEquals(0f, MushafZoom.edgePull(pull, -5f, 1f), 0.001f)
        assertEquals(0f, MushafZoom.edgePull(pull, 30f, 1.05f), 0.001f)
        assertEquals(0f, MushafZoom.edgePull(pull, 0f, 1f), 0.001f)
    }

    @Test
    fun `القلب عند تجاوز ثمانية عشر بالمئة من العرض وجهته بإشارة السحب`() {
        assertNull(MushafZoom.edgeFlip(70f, 400)) // 70 < 72
        assertEquals(true, MushafZoom.edgeFlip(80f, 400))
        assertEquals(false, MushafZoom.edgeFlip(-80f, 400))
        assertNull(MushafZoom.edgeFlip(500f, 0))
    }

    @Test
    fun `بعد تقييد الإزاحة لا يتجاوز سحبٌ صغير عتبة القلب`() {
        val width = 400
        val clamped = MushafZoom.clampPan(900f, 3f, width)
        val over = (clamped + 5f) - MushafZoom.clampPan(clamped + 5f, 3f, width)
        assertNull(MushafZoom.edgeFlip(MushafZoom.edgePull(0f, over, 1f), width))
        assertTrue(over <= 5f)
    }
}
