package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 脏矩形重绘的基础几何运算（绘制循环据此决定只重画哪块）。
 */
class DirtyRectTest {

    private val a = HitRect(10, 10, 50, 30)
    private val b = HitRect(60, 20, 90, 40)

    @Test
    fun `pad expands every edge`() {
        assertEquals(HitRect(6, 6, 54, 34), a.pad(4))
    }

    @Test
    fun `union covers both rectangles`() {
        assertEquals(HitRect(10, 10, 90, 40), a.union(b))
        assertEquals(a, a.union(null))
    }

    @Test
    fun `intersections are detected`() {
        assertTrue(a.intersects(HitRect(40, 20, 70, 50)))
        assertFalse(a.intersects(b))
        assertFalse(a.intersects(HitRect(50, 10, 80, 30)), "边贴边不算相交")
    }

    @Test
    fun `width and height are never negative`() {
        val empty = HitRect(20, 20, 20, 10)
        assertEquals(0, empty.width())
        assertEquals(0, empty.height())
        assertNull(null as HitRect?)
    }
}
