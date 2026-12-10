package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 稳定帧脏区：文字列整列高度、有无封面左边距不同、无动态返回 null。 */
class DirtyRegionTest {

    private val text = HitRect(100, 20, 400, 60)
    private val cover = HitRect(20, 10, 90, 70)
    private val viz = HitRect(420, 20, 460, 60)

    @Test
    fun `text region covers the full canvas height`() {
        val r = DirtyRegion.compute(text, cover, null, true, false, 800, 84, 1.0)
        assertEquals(0, r!!.top)
        assertEquals(84, r.bottom)
        // 有封面：左边只留 4px，避免和封面相交
        assertEquals(96, r.left)
        assertEquals(414, r.right)
    }

    @Test
    fun `without cover the left padding is larger`() {
        val r = DirtyRegion.compute(text, null, null, true, false, 800, 84, 1.0)
        assertEquals(86, r!!.left)
    }

    @Test
    fun `text and viz regions are unioned and clipped`() {
        val r = DirtyRegion.compute(text, cover, viz, true, true, 800, 84, 1.0)
        assertEquals(96, r!!.left)
        assertEquals(466, r.right)
    }

    @Test
    fun `no dynamic region returns null`() {
        assertNull(DirtyRegion.compute(text, cover, viz, false, false, 800, 84, 1.0))
    }
}
