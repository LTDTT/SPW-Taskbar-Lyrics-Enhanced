package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * 双语合并的对齐规则。
 *
 * 这里守的是「宁可没有译文，也不要配错行」——所以除了"能合"的用例，
 * 更要盯住"不该合"的几种：行数不同、偏差过大、标签混杂。
 */
class LyricsMergeTest {

    private val original = """
        [00:01.000]First
        [00:05.000]Second
        [00:09.000]Third
    """.trimIndent()

    @Test
    fun `exact timestamps merge`() {
        val translation = """
            [00:01.000]第一
            [00:05.000]第二
            [00:09.000]第三
        """.trimIndent()
        val merged = assertNotNull(LyricsMerge.merge(original, translation))
        // 合并结果能被解析器读回，并且译文配对成功
        val lines = LrcParser.parse(merged)
        assertEquals(3, lines.size)
        assertEquals("First", lines[0].text)
        assertEquals("第一", lines[0].translation)
    }

    @Test
    fun `slightly offset timestamps still merge with original timing`() {
        val translation = """
            [00:01.200]第一
            [00:05.300]第二
            [00:09.400]第三
        """.trimIndent()
        val merged = assertNotNull(
            LyricsMerge.merge(original, translation),
            "偏差在容差内应合并"
        )
        val lines = LrcParser.parse(merged)
        assertEquals(3, lines.size)
        assertEquals(1_000L, lines[0].startMs, "采用原文时间戳")
        assertEquals("第一", lines[0].translation)
    }

    @Test
    fun `translation without timestamps pairs by line index`() {
        val translation = "第一\n第二\n第三"
        val merged = assertNotNull(LyricsMerge.merge(original, translation))
        val lines = LrcParser.parse(merged)
        assertEquals(3, lines.size)
        assertEquals("第三", lines[2].translation)
    }

    @Test
    fun `too far apart is rejected`() {
        val translation = """
            [00:02.000]第一
            [00:06.000]第二
            [00:10.000]第三
        """.trimIndent()
        assertNull(
            LyricsMerge.merge(original, translation),
            "整行差 1 秒说明两份文档说的不是同一件事，不能硬合"
        )
    }

    @Test
    fun `line count mismatch aligns the matching subset`() {
        // v1.5.2 起：行数不同不再整份放弃，按最近时间戳配；配不上的原文保持单行
        val translation = "[00:01.000]第一\n[00:05.000]第二"
        val merged = LyricsMerge.merge(original, translation)
        kotlin.test.assertNotNull(merged)
        val lines = LrcParser.parse(merged)
        assertEquals(3, lines.size)
        assertEquals("第一", lines[0].translation)
        assertEquals("第二", lines[1].translation)
        assertNull(lines[2].translation)
    }

    @Test
    fun `mixed tagged and plain lines are rejected`() {
        val translation = "[00:01.000]第一\n第二\n第三"
        assertNull(LyricsMerge.merge(original, translation))
    }

    @Test
    fun `identical documents are not merged`() {
        assertNull(LyricsMerge.merge(original, original))
    }

    @Test
    fun `too few lines are not merged`() {
        val short = "[00:01.000]A\n[00:02.000]B"
        val shortT = "[00:01.000]甲\n[00:02.000]乙"
        assertNull(LyricsMerge.merge(short, shortT))
    }
}
