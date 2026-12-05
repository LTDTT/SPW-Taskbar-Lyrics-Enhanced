package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 长句折行规则。
 *
 * 用假度量（每字符 10px）来测，不依赖本机字体。
 */
class TextWrapTest {

    /** 每字符 10px，省略号也算 10px。 */
    private fun measure(s: String): Double = s.length * 10.0

    private fun wrap(text: String, width: Double, maxLines: Int = 2): List<String> =
        TextWrap.wrap(text, width, maxLines, ::measure)

    @Test
    fun `short line stays single`() {
        assertEquals(listOf("abc"), wrap("abc", 100.0))
    }

    @Test
    fun `prefers space as break point`() {
        val lines = wrap("hello world again", 120.0)
        assertEquals(listOf("hello world", "again"), lines)
    }

    @Test
    fun `breaks at cjk punctuation and keeps it on the first line`() {
        // 14 个字，每字 10px：宽度给 130 才会折
        val lines = wrap("这是一个很长的句子，需要折行", 130.0)
        assertEquals("这是一个很长的句子，", lines[0])
        assertEquals("需要折行", lines[1])
    }

    @Test
    fun `hard breaks when no punctuation is available`() {
        val lines = wrap("abcdefghijklmnop", 60.0)
        // 第一段按宽度硬断成 6 个字，剩下的放不下 → 省略号收尾
        assertEquals("abcdef", lines[0])
        assertTrue(lines[1].endsWith("…"), "超出宽度的尾部应以省略号收尾：${lines[1]}")
        assertTrue(lines.all { it.length <= 6 })
    }

    @Test
    fun `last line gets ellipsis when even wrapping cannot fit`() {
        val lines = wrap("abcdefghijklmnopqrstuvwxyz", 60.0, maxLines = 2)
        assertEquals(2, lines.size)
        assertTrue(lines[1].endsWith("…"), "最后一行应以省略号收尾：${lines[1]}")
    }

    @Test
    fun `respects max lines`() {
        val lines = wrap("abcdefghijklmnopqrstuvwxyz", 60.0, maxLines = 3)
        assertEquals(3, lines.size)
    }

    @Test
    fun `does not start a line with closing punctuation`() {
        val lines = wrap("abcdefg，hijklmn", 80.0)
        assertTrue(!lines[1].startsWith("，"), "句读标点不能出现在行首：${lines[1]}")
    }

    @Test
    fun `empty text returns single empty line`() {
        assertEquals(listOf(""), wrap("", 100.0))
    }
}
