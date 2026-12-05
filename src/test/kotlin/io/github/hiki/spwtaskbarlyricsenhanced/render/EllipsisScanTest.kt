package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 截断行的逐字换算 + 省略号「卡拉 OK」渐亮。
 *
 * 两种用户反馈的场景都在这里钉住：
 * 1. 正常播放：可见部分唱完后高亮停在省略号；
 * 2. 手动跳到长句：字级单元提前耗尽时不能拿"已到 1"的进度，要退回行内时间。
 */
class EllipsisScanTest {

    private val painter = LyricsPainter()

    @Test
    fun `maps sung chars onto visible chars`() {
        // 原文 100 字只显示 40 字：唱满 40 字（40%）时高亮到头
        assertEquals(1.0, painter.ellipsisAdjustedFraction(0.4, 100, 40), 1e-6)
        // 唱 20% → 可见的一半
        assertEquals(0.5, painter.ellipsisAdjustedFraction(0.2, 100, 40), 1e-6)
        // 唱过可见部分后停在行尾
        assertEquals(1.0, painter.ellipsisAdjustedFraction(0.9, 100, 40), 1e-6)
    }

    @Test
    fun `zero visible length is safe`() {
        assertEquals(1.0, painter.ellipsisAdjustedFraction(0.5, 100, 0), 1e-6)
        assertEquals(0.0, painter.ellipsisAdjustedFraction(0.5, 0, 0), 1e-6)
    }

    @Test
    fun `word progress is used while it is still running`() {
        // 字级进度 0.3（还没唱完）优先，时间进度 0.5 只作兜底
        assertEquals(0.3, painter.ellipsisScanBase(0.3, 0.5)!!, 1e-6)
    }

    @Test
    fun `saturated word progress falls back to line time`() {
        // 手动跳到长句：逐字单元已经跑完（1.0），实际才到行内 35%
        assertEquals(0.35, painter.ellipsisScanBase(1.0, 0.35)!!, 1e-6)
    }

    @Test
    fun `missing word progress uses line time`() {
        assertEquals(0.6, painter.ellipsisScanBase(null, 0.6)!!, 1e-6)
        assertNull(painter.ellipsisScanBase(null, null))
    }

    @Test
    fun `dots light up one by one`() {
        // 进度到 1/3：第一个点刚好亮满，后两个还没开始
        assertEquals(1.0, painter.karaokeDotLevel(1.0 / 3.0, 0), 1e-6)
        assertEquals(0.0, painter.karaokeDotLevel(1.0 / 3.0, 1), 1e-6)
        assertEquals(0.0, painter.karaokeDotLevel(1.0 / 3.0, 2), 1e-6)

        // 进度到 2/3：第二个点亮满，第三个还没
        assertEquals(1.0, painter.karaokeDotLevel(2.0 / 3.0, 1), 1e-6)
        assertEquals(0.0, painter.karaokeDotLevel(2.0 / 3.0, 2), 1e-6)
    }

    @Test
    fun `last dot is fully lit only at the end of the line`() {
        assertTrue(painter.karaokeDotLevel(0.6, 2) < 0.9, "行尾前最后一点不应全亮")
        assertEquals(1.0, painter.karaokeDotLevel(1.0, 2), 1e-6)
    }

    @Test
    fun `dots stay dim before the visible part is sung`() {
        assertEquals(0.0, painter.karaokeDotLevel(0.0, 0), 1e-6)
        assertEquals(0.0, painter.karaokeDotLevel(0.0, 2), 1e-6)
    }

    @Test
    fun `no dots when nothing is hidden`() {
        // visibleShare = 1 时（没有截断）三个点都保持基线暗度，不参与点亮：
        // 点亮只在有隐藏文本时发生，这里用 phase 未定义（0）来表达
        assertEquals(0.0, painter.karaokeDotLevel(0.0, 0), 1e-6)
        assertEquals(0.0, painter.karaokeDotLevel(0.0, 1), 1e-6)
        assertEquals(0.0, painter.karaokeDotLevel(0.0, 2), 1e-6)
    }
}
