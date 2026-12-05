package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 行数不同时的模糊双语对齐。
 *
 * 真实场景：网上流传的译文只翻副歌，或者把一句原文拆成两行译文。
 * 以前行数一不等就整份放弃，现在按最近时间戳配，配不上的原文保持单行。
 */
class LyricsMergeFuzzyTest {

    private val original = """
        [00:01.000]First
        [00:05.000]Second
        [00:09.000]Third
        [00:13.000]Fourth
    """.trimIndent()

    @Test
    fun `translation covering a subset aligns by nearest timestamp`() {
        // 只翻了第 2、4 句
        val translation = """
            [00:05.120]第二
            [00:13.060]第四
        """.trimIndent()
        val merged = assertNotNull(LyricsMerge.merge(original, translation))
        val lines = LrcParser.parse(merged)
        assertEquals(4, lines.size, "原文四行都要在")
        assertNull(lines[0].translation, "没翻的句子保持单行")
        assertEquals("第二", lines[1].translation)
        assertEquals("第四", lines[3].translation)
    }

    @Test
    fun `non monotonic translation is rejected`() {
        val translation = """
            [00:13.000]第四
            [00:05.000]第二
            [00:01.000]第一
        """.trimIndent()
        assertNull(LyricsMerge.merge(original, translation), "顺序乱了说明对不上")
    }

    @Test
    fun `count mismatch without timestamps is rejected`() {
        // 纯文本译文没法按时间对齐
        assertNull(LyricsMerge.merge(original, "第一\n第二"))
    }

    @Test
    fun `too few matches is rejected`() {
        val translation = """
            [00:05.000]第二
            [00:20.000]根本对不上
        """.trimIndent()
        assertNull(LyricsMerge.merge(original, translation), "只配到一条不值得合并")
    }

    @Test
    fun `one original line keeps at most one translation`() {
        val translation = """
            [00:05.000]第二
            [00:05.200]第二（重复）
            [00:09.000]第三
        """.trimIndent()
        val merged = assertNotNull(LyricsMerge.merge(original, translation))
        val lines = LrcParser.parse(merged)
        assertEquals(4, lines.size)
        assertEquals("第二", lines[1].translation, "同一句原文只挂一条译文")
        assertEquals("第三", lines[2].translation)
    }

    @Test
    fun `equal counts still require full alignment`() {
        val translation = """
            [00:01.000]第一
            [00:05.000]第二
            [00:09.000]第三
            [00:16.000]第四
        """.trimIndent()
        assertNull(LyricsMerge.merge(original, translation), "行数相同时仍按行号严格对齐")
    }

    @Test
    fun `merged output is valid lrc for the parser`() {
        val translation = """
            [00:01.000]第一
            [00:09.000]第三
        """.trimIndent()
        val merged = assertNotNull(LyricsMerge.merge(original, translation))
        assertTrue(merged.contains("[00:01.000]"), "保留原文时间戳格式")
        val lines = LrcParser.parse(merged)
        assertEquals(4, lines.size)
        assertEquals("第三", lines[2].translation)
    }
}
