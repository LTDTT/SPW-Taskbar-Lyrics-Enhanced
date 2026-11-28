package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LyricsLayoutBgSizeTest {

    private val layout = 1.0

    @Test
    fun `percentages are identity at 100`() {
        assertEquals(LyricsLayout.boxHeight(48, layout), LyricsLayout.boxHeightPx(48, layout, 100))
        assertEquals(LyricsLayout.boxTop(layout), LyricsLayout.boxTopPx(48, layout, 100))
        assertEquals(800.0, LyricsLayout.boxWidthPx(800, 100))
        assertEquals(0.0, LyricsLayout.boxLeftPx(800, 100))
    }

    @Test
    fun `shrunken box is centered`() {
        val top = LyricsLayout.boxTopPx(48, layout, 50)
        val full = LyricsLayout.boxHeight(48, layout)
        val half = LyricsLayout.boxHeightPx(48, layout, 50)
        assertEquals(LyricsLayout.boxTop(layout) + (full - half) / 2.0, top, 0.001)
        assertEquals(100.0, LyricsLayout.boxWidthPx(200, 50), 0.001)
        assertEquals(50.0, LyricsLayout.boxLeftPx(200, 50), 0.001)
    }

    @Test
    fun `row centers scale with the box`() {
        val (a0, b0) = LyricsLayout.rowCenters(48, layout)
        val (a1, b1) = LyricsLayout.rowCentersScaled(48, layout, 100)
        assertEquals(a0, a1, 0.001, "100% 必须与原版布局逐位一致")
        assertEquals(b0, b1, 0.001)

        val (sa, sb) = LyricsLayout.rowCentersScaled(48, layout, 50)
        assertTrue(sb - sa < b0 - a0, "盒变矮两行要收拢")
        val top = LyricsLayout.boxTopPx(48, layout, 50)
        val bottom = top + LyricsLayout.boxHeightPx(48, layout, 50)
        assertTrue(sa > top && sb < bottom, "两行要落在缩放后的盒内")
    }

    @Test
    fun `viewport scales with the box`() {
        val v0 = LyricsLayout.viewportRect(800, 48, layout)
        val v1 = LyricsLayout.viewportRectScaled(800, 48, layout, 100)
        assertEquals(v0.y, v1.y, 0.001)
        assertEquals(v0.height, v1.height, 0.001)
        val v2 = LyricsLayout.viewportRectScaled(800, 48, layout, 60)
        assertTrue(v2.height < v0.height, "视口随盒收矮，滚动裁剪才不会露出胶囊外")
    }
}