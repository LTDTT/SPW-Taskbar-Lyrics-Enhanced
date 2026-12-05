package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 歌词导出（「复制当前歌词」）。
 *
 * 关键是导出物**还能被 LrcParser 读回去**——尤其双语：两行同时间戳是配对的依据。
 */
class LrcExportTest {

    private fun line(start: Long, text: String, translation: String? = null) =
        LyricLine(start, start + 1000, text, translation, emptyList())

    @Test
    fun `timestamp formats`() {
        assertEquals("00:00.000", LrcExport.timestamp(0))
        assertEquals("00:01.234", LrcExport.timestamp(1234))
        assertEquals("01:01.500", LrcExport.timestamp(61_500))
        // 超过一小时进位，不能压成 61 分钟
        assertEquals("01:00:00.000", LrcExport.timestamp(3_600_000))
        assertEquals("02:34:56.789", LrcExport.timestamp(9_296_789))
        // 负数按 0 处理，不生成非法时间戳
        assertEquals("00:00.000", LrcExport.timestamp(-5))
    }

    @Test
    fun `translation goes on a second line with the same timestamp`() {
        val text = LrcExport.format(
            listOf(line(1000, "Hello", "你好"), line(3000, "World")),
            title = "Song",
            artist = "Artist"
        )
        val lines = text.lines().filter { it.isNotBlank() }
        assertEquals("[ti:Song]", lines[0])
        assertEquals("[ar:Artist]", lines[1])
        assertEquals("[00:01.000]Hello", lines[2])
        assertEquals("[00:01.000]你好", lines[3])
        assertEquals("[00:03.000]World", lines[4])

        // 关键：能被解析器读回去，并且译文配对成功
        val parsed = LrcParser.parse(text)
        assertEquals(2, parsed.size)
        assertEquals("Hello", parsed[0].text)
        assertEquals("你好", parsed[0].translation)
    }

    @Test
    fun `line breaks inside text are flattened`() {
        val text = LrcExport.format(listOf(line(0, "a\nb\r\nc")))
        val body = text.lines().first { it.startsWith("[00:00.000]") }
        assertTrue(body.contains("a b c"), "换行应被压成空格：$body")
        assertTrue(!body.contains('\n') && !body.contains('\r'), "行内不能残留换行")
        assertEquals(1, LrcParser.parse(text).size, "压平之后仍然只有一行")
    }

    @Test
    fun `empty input yields empty output`() {
        assertEquals("", LrcExport.format(emptyList()))
    }
}
