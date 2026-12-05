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
    fun `karaoke ellipsis stays dark until the visible part is sung`() {
        // 可见部分占 40%：前 40% 的时间点，省略号不该亮
        assertEquals(0.0, painter.karaokeEllipsisLevel(0.1, 0.4), 1e-6)
        assertEquals(0.0, painter.karaokeEllipsisLevel(0.4, 0.4), 1e-6)
    }

    @Test
    fun `karaoke ellipsis brightens after the visible part`() {
        val mid = painter.karaokeEllipsisLevel(0.7, 0.4)
        val late = painter.karaokeEllipsisLevel(0.95, 0.4)
        assertTrue(mid > 0.0 && mid < 1.0, "中间应处于渐亮状态：$mid")
        assertTrue(late >= mid, "越接近行尾越亮：$late vs $mid")
        assertEquals(1.0, painter.karaokeEllipsisLevel(1.0, 0.4), 1e-6)
    }

    @Test
    fun `does not reach full brightness before the line ends`() {
        // 可见部分占 40%：时间走到 90% 时还剩 10% 没唱，省略号不该已经全亮
        val almost = painter.karaokeEllipsisLevel(0.9, 0.4)
        assertTrue(almost < 0.99, "行尾前不应全亮（实际 $almost）")
        // 但确实已经明显亮了
        assertTrue(almost > 0.5, "接近行尾时应明显变亮（实际 $almost）")
    }

    @Test
    fun `no karaoke when nothing is hidden`() {
        assertEquals(0.0, painter.karaokeEllipsisLevel(0.9, 1.0), 1e-6)
    }
}
