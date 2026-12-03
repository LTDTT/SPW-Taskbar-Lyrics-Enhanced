package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * TTML 解析。
 *
 * 这类歌词来自 Apple Music / QQ 音乐的导出，特征是 `<p>` 行 + `<span>` 字级时间。
 * 关键点：**时间格式五花八门**（`hh:mm:ss.mmm`、`mm:ss.mmm`、`12.345s`、`345ms`），
 * 以及真实文件里常混着未声明的命名空间前缀 —— 解析器必须宽松，坏一块不能毁整份。
 */
class TtmlParserTest {

    private fun wrap(body: String) = """
        <?xml version="1.0" encoding="UTF-8"?>
        <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
          <body><div>
            $body
          </div></body>
        </tt>
    """.trimIndent()

    @Test
    fun `detection distinguishes ttml from lrc`() {
        assertTrue(TtmlParser.looksLikeTtml(wrap("""<p begin="00:01.000">a</p>""")))
        assertTrue(!TtmlParser.looksLikeTtml("[00:01.00]普通 LRC"))
        assertTrue(!TtmlParser.looksLikeTtml("纯文本没有标签"))
    }

    @Test
    fun `time formats are parsed`() {
        assertEquals(12_345L, TtmlParser.parseTime("00:12.345"))
        assertEquals(72_000L, TtmlParser.parseTime("01:12.000"))
        // 01:00:12.345 = 1 小时 0 分 12.345 秒
        assertEquals(3_612_345L, TtmlParser.parseTime("01:00:12.345"))
        assertEquals(12_345L, TtmlParser.parseTime("12.345s"))
        assertEquals(12_345L, TtmlParser.parseTime("12,345s"))
        assertEquals(345L, TtmlParser.parseTime("345ms"))
        assertEquals(7_000L, TtmlParser.parseTime("7"))
        assertEquals(3_600_000L, TtmlParser.parseTime("1h"))
        // 帧/tick 需要帧率信息，不做换算（返回 null，调用方退回按行处理）
        assertNull(TtmlParser.parseTime("100f"))
        assertNull(TtmlParser.parseTime("abc"))
    }

    @Test
    fun `p lines become lyric lines and spans become cells`() {
        val lines = TtmlParser.parse(
            wrap(
                """
                <p begin="00:12.345" end="00:16.000">
                  <span begin="00:12.345" end="00:13.000">Hello</span>
                  <span begin="00:13.000" end="00:14.200"> world</span>
                </p>
                <p begin="00:16.000" end="00:20.000">Second line</p>
                """.trimIndent()
            )
        )
        assertEquals(2, lines.size)
        assertEquals("Hello world", lines[0].text)
        assertEquals(12_345L, lines[0].startMs)
        assertEquals(16_000L, lines[0].endMs)
        assertEquals(2, lines[0].cells.size, "两个字级单元")
        assertEquals(12_345L, lines[0].cells[0].startMs)
        assertEquals(13_000L, lines[0].cells[1].startMs)
        assertEquals("Second line", lines[1].text)
    }

    @Test
    fun `xml entities and br are decoded`() {
        val lines = TtmlParser.parse(
            wrap("""<p begin="00:01.000" end="00:02.000">A &amp; B &lt;3<br/>C</p>""")
        )
        assertEquals(1, lines.size)
        assertTrue(lines[0].text.contains("A & B"), "实体要还原：${lines[0].text}")
        assertTrue(lines[0].text.contains("<3"), "尖括号要还原：${lines[0].text}")
        assertTrue(lines[0].text.contains("C"), "<br/> 之后的内容不能丢")
    }

    @Test
    fun `missing end falls back to the next line start`() {
        val lines = TtmlParser.parse(
            wrap(
                """
                <p begin="00:01.000">First</p>
                <p begin="00:05.000">Second</p>
                """.trimIndent()
            )
        )
        assertEquals(2, lines.size)
        assertEquals(5_000L, lines[0].endMs, "缺 end 时用下一行的开始")
        assertTrue(lines[1].endMs > lines[1].startMs, "最后一行也要有正的时长")
    }

    @Test
    fun `translation paragraphs attach to the original line`() {
        val lines = TtmlParser.parse(
            wrap(
                """
                <p begin="00:01.000" end="00:03.000">Hello</p>
                <p begin="00:01.000" end="00:03.000" ttm:role="x-translation">你好</p>
                """.trimIndent()
            )
        )
        assertEquals(1, lines.size, "译文段不应单独成为一行")
        assertEquals("Hello", lines[0].text)
        assertEquals("你好", lines[0].translation)
    }

    @Test
    fun `broken block is skipped instead of losing the whole file`() {
        val lines = TtmlParser.parse(
            wrap(
                """
                <p begin="abc" end="00:03.000">Bad time</p>
                <p begin="00:04.000" end="00:06.000">Good</p>
                """.trimIndent()
            )
        )
        assertEquals(1, lines.size, "坏块跳过，好块保留")
        assertEquals("Good", lines[0].text)
    }

    @Test
    fun `lrc parser routes ttml content`() {
        val lines = LrcParser.parse(wrap("""<p begin="00:02.000" end="00:05.000">Through LRC entry</p>"""))
        assertEquals(1, lines.size, "LrcParser.parse 应识别 TTML 并转交")
        assertEquals("Through LRC entry", lines[0].text)
        assertEquals(2_000L, lines[0].startMs)
    }
}
