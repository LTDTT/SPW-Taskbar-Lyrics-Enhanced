package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 行宽适配 + 罗马音三排列宽规划（「明明还有空间却被省略」的回归测试）。 */
class RowLayoutTest {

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
        val plan = RomajiColumns.plan(
            avail = 800.0, gap = 24.0, mainWidth = 40.0, romajiRowWidth = 105.0,
            translationWidth = 60.0
        )
        assertEquals(105.0, plan.mainBlockWidth)
        assertEquals(129.0, plan.translationLeft)
        assertTrue(plan.translationLeft!! + 60.0 <= 800.0, "译文应完整放下")
    }

    @Test
    fun `with cells the left block follows the main line only`() {
        val plan = RomajiColumns.plan(
            avail = 800.0, gap = 24.0, mainWidth = 40.0, romajiRowWidth = 0.0,
            translationWidth = 60.0
        )
        assertEquals(40.0, plan.mainBlockWidth)
        assertEquals(64.0, plan.translationLeft)
    }

    @Test
    fun `translation longer than half still fits when the main block is short`() {
        // 译文超过可用宽度的一半，但原文很短：不应被 50% 上限白白截断
        val plan = RomajiColumns.plan(
            avail = 1000.0, gap = 24.0, mainWidth = 200.0, romajiRowWidth = 220.0,
            translationWidth = 600.0
        )
        assertEquals(220.0, plan.mainBlockWidth)
        val availableForTranslation = 1000.0 - plan.translationLeft!!
        assertTrue(availableForTranslation >= 600.0, "译文应有完整 600px 空间，实际 $availableForTranslation")
    }

    @Test
    fun `realistic wide window keeps both main and translation intact`() {
        val plan = RomajiColumns.plan(
            avail = 1344.7093615, gap = 25.92, mainWidth = 380.0,
            romajiRowWidth = 150.0, translationWidth = 543.0
        )
        assertEquals(380.0, plan.mainBlockWidth)
        val availableForTranslation = 1344.7093615 - plan.translationLeft!!
        assertTrue(availableForTranslation >= 543.0, "译文空间 $availableForTranslation 应 >= 543")
    }

    @Test
    fun `overlong line truncates the translation, keeping main block whole`() {
        val plan = RomajiColumns.plan(
            avail = 1344.7093615, gap = 25.92, mainWidth = 608.0,
            romajiRowWidth = 0.0, translationWidth = 900.0
        )
        assertEquals(608.0, plan.mainBlockWidth)
        assertTrue(1344.7093615 - plan.translationLeft!! < 900.0, "此时译文放不下，应省略")
    }

    @Test
    fun `no translation keeps the full line width`() {
        val plan = RomajiColumns.plan(
            avail = 800.0, gap = 24.0, mainWidth = 40.0, romajiRowWidth = 105.0,
            translationWidth = null
        )
        assertEquals(800.0, plan.mainBlockWidth)
        assertNull(plan.translationLeft)
    }
}
