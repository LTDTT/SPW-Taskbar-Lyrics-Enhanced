package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SyllableSynthesizerTest {

    @Test
    fun `synthesizes one cell per character and keeps the line span`() {
        val cells = SyllableSynthesizer.synthesize("你好世界", 1000L, 2000L)
        assertEquals(4, cells.size)
        assertEquals(1000L, cells.first().startMs)
        // 新模型（v1.1.9）：行距扣掉换气（min(350, 行距/4)=250ms），扫描在 1750 收尾
        assertEquals(1750L, cells.last().endMs)
        assertEquals("你好世界", cells.joinToString("") { it.text })
        for (i in 1 until cells.size) {
            assertEquals(cells[i - 1].endMs, cells[i].startMs)
        }
    }

    @Test
    fun `caps a very long line so the scan does not stall`() {
        // 10 个字 × 400ms = 4000ms 上限，自然结束是 10s
        val cells = SyllableSynthesizer.synthesize("一二三四五六七八九十", 0L, 10_000L)
        // 新模型（v1.1.9）：单字上限 700ms → 10 字 = 7000ms（400ms/字 会压缩慢歌，已废弃）
        assertEquals(7000L, cells.last().endMs)
    }

    @Test
    fun `empty text yields no cells`() {
        assertTrue(SyllableSynthesizer.synthesize("", 0L, 1000L).isEmpty())
    }
}
