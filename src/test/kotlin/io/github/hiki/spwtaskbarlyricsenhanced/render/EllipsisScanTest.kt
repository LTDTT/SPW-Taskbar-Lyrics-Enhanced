package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 截断行的逐字扫描换算。
 *
 * 用户反馈：开罗马音后歌词被省略号截断，逐字高亮「跟着被截断的前面部分走」，
 * 与实际唱的位置偏移很大。原因是把整行时长摊到了可见的少数几个字上。
 * 这里按「已唱字符数 / 可见字符数」换算，唱过可见部分后停在行尾。
 */
class EllipsisScanTest {

    @Test
    fun `half of the visible chars are highlighted when half of them are sung`() {
        // 原文 100 字，只显示前 40 字：唱满前 40 字（40%）时高亮应到 100%
        val f = LyricsPainter().ellipsisAdjustedFraction(0.4, fullLen = 100, visibleLen = 40)
        assertEquals(1.0, f, 1e-6)
    }

    @Test
    fun `sung chars map onto visible chars linearly`() {
        // 唱了 20 字（20%），可见 40 字 → 高亮到一半
        val f = LyricsPainter().ellipsisAdjustedFraction(0.2, fullLen = 100, visibleLen = 40)
        assertEquals(0.5, f, 1e-6)
    }

    @Test
    fun `stays at the end after passing the visible part`() {
        val f = LyricsPainter().ellipsisAdjustedFraction(0.9, fullLen = 100, visibleLen = 40)
        assertEquals(1.0, f, 1e-6)
    }

    @Test
    fun `zero visible length is safe`() {
        val f = LyricsPainter().ellipsisAdjustedFraction(0.5, fullLen = 100, visibleLen = 0)
        assertEquals(1.0, f, 1e-6)
    }
}
