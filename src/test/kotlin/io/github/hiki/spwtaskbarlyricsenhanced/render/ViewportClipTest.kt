package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 绘制视口要覆盖字形与长音强调的上浮余量（背景高度百分比调小时尤其明显）。
 */
class ViewportClipTest {

    @Test
    fun `drawing viewport extends above and below the scroll viewport`() {
        val scroll = LyricsLayout.viewportRectScaled(1600, 96, 1.25, 89)
        val draw = LyricsLayout.viewportRectForDrawing(1600, 96, 1.25, 89, 19.0 * 1.25)
        assertTrue(draw.y <= scroll.y - 4, "顶部至少留 4px")
        assertTrue(draw.y + draw.height >= scroll.y + scroll.height + 4, "底部至少留 4px")
        assertTrue(draw.height > scroll.height)
    }

    @Test
    fun `padding scales with the font size`() {
        val small = LyricsLayout.viewportRectForDrawing(1600, 96, 1.25, 100, 12.0)
        val big = LyricsLayout.viewportRectForDrawing(1600, 96, 1.25, 100, 36.0)
        assertTrue(big.height > small.height)
    }
}
