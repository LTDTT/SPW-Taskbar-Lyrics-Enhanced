package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 行宽适配 + 罗马音三排列宽/对齐规划（纯函数回归测试）。 */
class RowLayoutTest {

    private fun layout(
        avail: Double,
        mainW: Double,
        tw: Double?,
        gap: Double = 24.0,
        romajiW: Double = 0.0,
        align: TextAlign = TextAlign.LEFT
    ) = RomajiColumns.layout(0.0, avail, gap, mainW, romajiW, tw, align)

    @Test
    fun `exact-fit main row is not ellipsized by floating point noise`() {
        // 罗马音分支里主行右边界 = textLeft + mainW。浮点相减会得到 379.99999999999994；
        // 直接 toInt() 变 379，宽度 380 的主行就被判成放不下、多出「…」。
        val textLeft = 162.8
        val right = textLeft + 380.0
        assertTrue(right - textLeft < 380.0, "前提：双精度相减确实略小于 380")
        assertEquals(380, RowFit.maxTextWidth(textLeft, right))
        assertEquals(380, RowFit.maxTextWidth(0.0, 380.0))
    }

    @Test
    fun `sub-pixel shortage still counts as overflow`() {
        assertEquals(10, RowFit.maxTextWidth(10.0, 20.9))
        assertEquals(0, RowFit.maxTextWidth(10.0, 10.4))
    }

    @Test
    fun `wide romaji row widens the left block`() {
        // 无字级单元（纯 LRC）时罗马音整行排版：罗马音比原文宽，左侧块必须按较宽者算
        val b = layout(avail = 800.0, mainW = 40.0, tw = 60.0, romajiW = 105.0)
        assertEquals(0.0, b.mainLeft)
        assertEquals(105.0, b.mainRight)
        assertEquals(129.0, b.translationLeft)
        assertEquals(189.0, b.translationRight)
    }

    @Test
    fun `with cells the left block follows the main line only`() {
        val b = layout(avail = 800.0, mainW = 40.0, tw = 60.0)
        assertEquals(0.0, b.mainLeft)
        assertEquals(40.0, b.mainRight)
        assertEquals(64.0, b.translationLeft)
        assertEquals(124.0, b.translationRight)
    }

    @Test
    fun `translation longer than half still fits when the main block is short`() {
        // 译文超过可用宽度的一半，但原文很短：不应被 50% 上限白白截断
        val b = layout(avail = 1000.0, mainW = 200.0, tw = 600.0, romajiW = 220.0)
        assertEquals(220.0, b.mainRight)
        assertEquals(244.0, b.translationLeft)
        assertEquals(844.0, b.translationRight)
        assertTrue(b.translationRight!! <= 1000.0)
    }

    @Test
    fun `realistic wide window keeps both main and translation intact`() {
        val b = layout(avail = 1344.7093615, mainW = 380.0, tw = 543.0, gap = 25.92, romajiW = 150.0)
        assertEquals(380.0, b.mainRight)
        assertEquals(405.92, b.translationLeft!!, 1e-6)
        assertTrue(b.translationRight!! <= 1344.7093615)
        assertTrue(b.translationRight!! - b.translationLeft!! >= 543.0)
    }

    @Test
    fun `overlong line truncates the translation, keeping main block whole`() {
        val b = layout(avail = 1344.7093615, mainW = 608.0, tw = 900.0, gap = 25.92)
        assertEquals(0.0, b.mainLeft)
        assertEquals(608.0, b.mainRight)
        assertEquals(633.92, b.translationLeft!!, 1e-6)
        assertEquals(1344.7093615, b.translationRight!!, 1e-6)
        assertTrue(b.translationRight!! - b.translationLeft!! < 900.0, "此时译文放不下，应省略")
    }

    @Test
    fun `center alignment centers the whole composition in the text area`() {
        val b = layout(avail = 1000.0, mainW = 200.0, tw = 300.0, gap = 20.0, align = TextAlign.CENTER)
        assertEquals(240.0, b.mainLeft)
        assertEquals(440.0, b.mainRight)
        assertEquals(460.0, b.translationLeft)
        assertEquals(760.0, b.translationRight)
        assertEquals(500.0, (b.mainLeft + b.translationRight!!) / 2.0, 1e-6, "整组应以文字区中心居中")
    }

    @Test
    fun `right alignment puts the translation right edge at the text area edge`() {
        val b = layout(avail = 1000.0, mainW = 200.0, tw = 300.0, gap = 20.0, align = TextAlign.RIGHT)
        assertEquals(480.0, b.mainLeft)
        assertEquals(680.0, b.mainRight)
        assertEquals(700.0, b.translationLeft)
        assertEquals(1000.0, b.translationRight)
    }

    @Test
    fun `left alignment keeps the main line at the left edge`() {
        val b = layout(avail = 1000.0, mainW = 200.0, tw = 300.0, gap = 20.0, align = TextAlign.LEFT)
        assertEquals(0.0, b.mainLeft)
        assertEquals(200.0, b.mainRight)
        assertEquals(220.0, b.translationLeft)
    }

    @Test
    fun `without translation the main line is aligned by itself`() {
        val c = layout(avail = 1000.0, mainW = 200.0, tw = null, align = TextAlign.CENTER)
        assertEquals(400.0, c.mainLeft)
        assertEquals(600.0, c.mainRight)
        assertNull(c.translationLeft)
        val r = layout(avail = 1000.0, mainW = 200.0, tw = null, align = TextAlign.RIGHT)
        assertEquals(800.0, r.mainLeft)
        assertEquals(1000.0, r.mainRight)
    }
}
