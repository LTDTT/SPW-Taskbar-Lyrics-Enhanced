package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LrcParserTest {

    @Test
    fun `parses basic lines and fills end time from the next line`() {
        val lines = LrcParser.parse("[00:01.00]第一句\n[00:02.50]第二句")
        assertEquals(2, lines.size)
        assertEquals(1000L, lines[0].startMs)
        assertEquals(2500L, lines[0].endMs)
        assertEquals("第一句", lines[0].text)
        assertEquals(2500L, lines[1].startMs)
        // 最后一行用固定时长兜底
        assertEquals(7500L, lines[1].endMs)
        assertTrue(lines[0].cells.isNotEmpty())
    }

    @Test
    fun `expands multiple time tags on one line`() {
        val lines = LrcParser.parse("[00:01.00][00:03.00]副歌")
        assertEquals(2, lines.size)
        assertEquals(listOf(1000L, 3000L), lines.map { it.startMs })
        assertEquals(listOf("副歌", "副歌"), lines.map { it.text })
    }

    @Test
    fun `accepts long fraction digits`() {
        // 压制工具会写 5~6 位毫秒；以前整行会被丢掉
        val lines = LrcParser.parse("[01:47.490005]长毫秒")
        assertEquals(1, lines.size)
        assertEquals(107_490L, lines[0].startMs)
    }

    @Test
    fun `applies offset tag`() {
        val lines = LrcParser.parse("[offset:+500]\n[00:01.00]偏移")
        assertEquals(1, lines.size)
        assertEquals(1500L, lines[0].startMs)
    }

    @Test
    fun `pairs original and translation at the same timestamp`() {
        val raw = """
            [00:01.00]Hello
            [00:01.00]你好
            [00:02.00]World
            [00:02.00]世界
        """.trimIndent()
        val lines = LrcParser.parse(raw)
        assertEquals(2, lines.size)
        assertEquals("Hello", lines[0].text)
        assertEquals("你好", lines[0].translation)
        assertEquals("World", lines[1].text)
        assertEquals("世界", lines[1].translation)
    }

    @Test
    fun `treats placeholder as no translation`() {
        val raw = """
            [00:01.00]Hello
            [00:01.00]//
            [00:02.00]World
            [00:02.00]世界
        """.trimIndent()
        val lines = LrcParser.parse(raw)
        assertEquals(2, lines.size)
        assertNull(lines[0].translation)
        assertEquals("世界", lines[1].translation)
    }

    @Test
    fun `joins same-timestamp credits when the track is not bilingual`() {
        val raw = """
            [00:01.00]第一句
            [00:02.00]第二句
            [00:03.00]第三句
            [00:04.00]作曲：某人
            [00:04.00]编曲：某人
        """.trimIndent()
        val lines = LrcParser.parse(raw)
        // 4 个区块里只有 1 个是双行 -> 0.25 < 0.5，不当双语
        assertEquals(4, lines.size)
        assertEquals("作曲：某人 编曲：某人", lines[3].text)
        assertNull(lines[3].translation)
    }

    @Test
    fun `enhanced lrc angle word tags are stripped from display text`() {
        val lines = LrcParser.parse("[00:01.000]<00:01.500>你<00:02.000>好")
        assertEquals(1, lines.size)
        assertEquals("你好", lines[0].text)
        assertFalse(lines[0].text.contains("<"))
        assertEquals(1000L, lines[0].startMs)
        // 逐字时间取自 <..> 标签：你 1500 起、好 2000 起
        assertEquals(1500L, lines[0].cells.first { it.text == "你" }.startMs)
        assertEquals(2000L, lines[0].cells.first { it.text == "好" }.startMs)
    }

    @Test
    fun `spl inline word timestamps and trailing end timestamp`() {
        val lines = LrcParser.parse("[00:01.000]你[00:02.000]好[00:03.000]")
        assertEquals(1, lines.size)
        assertEquals("你好", lines[0].text)
        assertEquals(1000L, lines[0].startMs)
        // 行尾时间戳 = SPL 显式行结尾
        assertEquals(3000L, lines[0].endMs)
        assertEquals(1000L, lines[0].cells.first { it.text == "你" }.startMs)
        assertEquals(2000L, lines[0].cells.first { it.text == "好" }.startMs)
    }

    @Test
    fun `keeps lyrics that carry a trailing end timestamp`() {
        val raw = "[00:01.000]第一句[00:02.500]\n[00:03.000]第二句[00:04.000]\n[00:05.000]尾句"
        val lines = LrcParser.parse(raw)
        assertEquals(listOf(1000L, 3000L, 5000L), lines.map { it.startMs })
        assertEquals(listOf("第一句", "第二句", "尾句"), lines.map { it.text })
        assertEquals(listOf(2500L, 4000L, 10000L), lines.map { it.endMs })
    }

    @Test
    fun `strips inline timestamps between words`() {
        val lines = LrcParser.parse("[00:01.000]第一[00:01.500]句[00:02.000]")
        assertEquals(1, lines.size)
        assertEquals("第一句", lines[0].text)
        assertEquals(1000L, lines[0].cells.first { it.text == "第" }.startMs)
        assertEquals(1500L, lines[0].cells.first { it.text == "句" }.startMs)
    }

    @Test
    fun `delayed first word tag starts cells later than the line`() {
        val lines = LrcParser.parse("[00:01.000]<00:02.000>你好")
        assertEquals(1000L, lines[0].startMs)
        assertEquals("你好", lines[0].text)
        assertEquals(2000L, lines[0].cells.first().startMs)
    }

    @Test
    fun `repeated line with word tags shifts cells per instance`() {
        val lines = LrcParser.parse("[00:01.000][00:03.000]副歌[00:04.000]")
        assertEquals(listOf(1000L, 3000L), lines.map { it.startMs })
        assertEquals(listOf("副歌", "副歌"), lines.map { it.text })
        assertEquals(listOf(4000L, 4000L), lines.map { it.endMs })
        // 第二个实例的逐字时间整体平移 +2000
        assertEquals(3000L, lines[1].cells.first().startMs)
    }

    @Test
    fun `bilingual enhanced lrc keeps pairing without timestamps in text`() {
        val raw = "[00:01.000]<00:01.500>Hello\n[00:01.000]<00:01.500>你好\n" +
            "[00:02.000]<00:02.500>World\n[00:02.000]<00:02.500>世界"
        val lines = LrcParser.parse(raw)
        assertEquals(2, lines.size)
        assertEquals("Hello", lines[0].text)
        assertEquals("你好", lines[0].translation)
        assertEquals("World", lines[1].text)
        assertEquals("世界", lines[1].translation)
    }

    @Test
    fun `no timestamp survives in any displayed text`() {
        val raw = "[00:01.000]<00:01.500>第一句[00:02.000]\n" +
            "[00:03.000]第二[00:03.500]句<00:04.000>[00:04.500]\n" +
            "[00:05.000]第三句"
        val lines = LrcParser.parse(raw)
        assertEquals(listOf("第一句", "第二句", "第三句"), lines.map { it.text })
        for (line in lines) {
            assertFalse(line.text.contains("["))
            assertFalse(line.text.contains("<"))
            assertFalse(line.text.contains("]"))
            assertFalse(line.text.contains(">"))
        }
    }
    @Test
    fun `strips every metadata tag after a timestamp`() {
        val lines = LrcParser.parse("[00:01.00][ar:X][al:Y][by:Z]歌词")
        assertEquals(listOf("歌词"), lines.map { it.text })
    }

    @Test
    fun `strips metadata after the lyric text`() {
        val lines = LrcParser.parse("[00:01.00]歌词[ar:X]")
        assertEquals(listOf("歌词"), lines.map { it.text })
    }

    @Test
    fun `comma fraction timestamps are parsed not displayed`() {
        val lines = LrcParser.parse("[00:01.000]第一句[00:02,500]")
        assertEquals(listOf("第一句"), lines.map { it.text })
        assertEquals(2500L, lines[0].endMs)
    }

    @Test
    fun `fullwidth colon timestamps are parsed not displayed`() {
        val lines = LrcParser.parse("[00:01：50]歌词")
        assertEquals(listOf("歌词"), lines.map { it.text })
        assertEquals(1500L, lines[0].startMs)
    }
    @Test
    fun `tagless line right after a lyric line becomes its translation`() {
        val raw = "[00:01.00]你好椒盐音乐\nHello Salt Player\n[00:02.00]第二句"
        val lines = LrcParser.parse(raw)
        assertEquals(2, lines.size)
        assertEquals("你好椒盐音乐", lines[0].text)
        assertEquals("Hello Salt Player", lines[0].translation)
        assertEquals("第二句", lines[1].text)
        assertNull(lines[1].translation)
    }

    @Test
    fun `tagless translation must directly follow its lyric line`() {
        val raw = "[00:01.00]第一句\n\n孤立的翻译\n[00:02.00]第二句"
        val lines = LrcParser.parse(raw)
        assertEquals(2, lines.size)
        assertNull(lines[0].translation, "隔了空行的无标签行不是翻译")
        assertNull(lines[1].translation)
    }

    @Test
    fun `placeholder tagless line is not a translation`() {
        val raw = "[00:01.00]第一句\n//\n[00:02.00]第二句"
        val lines = LrcParser.parse(raw)
        assertEquals(2, lines.size)
        assertNull(lines[0].translation)
    }

    @Test
    fun `metadata line does not break translation adjacency`() {
        val raw = "[00:01.00]你好\n[by:someone]\nHello\n[00:02.00]第二句"
        val lines = LrcParser.parse(raw)
        assertEquals(2, lines.size)
        assertEquals("Hello", lines[0].translation)
    }

    @Test
    fun `absurd offset is clamped instead of wrapping the timeline negative`() {
        // 曾经：[offset:9223372036854775807] 让 startMs 溢出成负数，
        // 选行器"取最后一个 startMs <= 位置"于是永远命中最后一行——
        // 整首歌只显示最后一句。
        val raw = "[offset:9223372036854775807]\n[00:01.00]第一句\n[00:02.00]第二句"
        val lines = LrcParser.parse(raw)
        assertEquals(2, lines.size, "行不能丢")
        assertTrue(lines.all { it.startMs >= 0 }, "startMs 不允许为负")
        assertTrue(lines[0].startMs <= lines[1].startMs, "顺序必须保持")
    }

    @Test
    fun `negative offset never pushes the timeline before zero`() {
        val raw = "[offset:-5000]\n[00:01.00]第一句\n[00:09.00]第二句"
        val lines = LrcParser.parse(raw)
        assertEquals(listOf(0L, 4000L), lines.map { it.startMs })
    }

    @Test
    fun `synthesized cells tolerate a line that ends before it starts`() {
        // 宿主对最后一句 / 间奏占位句可能给 endTime == startTime（甚至 0）。
        // 旧实现会在这里抛 IllegalArgumentException（coerceIn 空区间），
        // 而调用点在宿主的行回调线程上，没人兜。
        val sameTime = SyllableSynthesizer.synthesize("测试", 1_000L, 1_000L)
        assertEquals(2, sameTime.size)
        assertTrue(sameTime.all { it.endMs >= it.startMs })
        assertEquals(1_000L, sameTime.first().startMs)

        val zeroEnd = SyllableSynthesizer.synthesize("测试", 5_000L, 0L)
        assertEquals(2, zeroEnd.size)
        assertTrue(zeroEnd.all { it.endMs >= 5_000L })
    }

    // ── 三段式时间戳与残缺标签 ──────────────────────────────────────────

    @Test
    fun `hh mm ss timestamps are parsed`() {
        // 有些工具导出 hh:mm:ss.xx；旧实现整行匹配不上，歌词直接丢
        val lines = LrcParser.parse("[00:01:02.50]一小时零两秒")
        assertEquals(1, lines.size)
        assertEquals(62_500L, lines[0].startMs)
    }

    @Test
    fun `hour form works for angle tags too`() {
        val lines = LrcParser.parse("[00:00:01.00]前缀<00:00:02.50>后段")
        assertEquals(1, lines.size)
        val cells = lines[0].cells
        assertTrue(cells.size >= 2, "尖括号三段式应产生逐字切分")
    }

    @Test
    fun `fullwidth colon stays a fraction separator not hours`() {
        // [00:01：50] 是「分:秒.百分秒」的写法，不是 0 时 1 分 50 秒
        val lines = LrcParser.parse("[00:01：50]歌词")
        assertEquals(1_500L, lines[0].startMs)
    }

    @Test
    fun `trailing dot without digits is not dropped`() {
        // [00:01.] 这种残缺标签以前让整行消失
        val lines = LrcParser.parse("[00:01.]残缺标签\n[00:02.00]第二句")
        assertEquals(2, lines.size)
        assertEquals(1_000L, lines[0].startMs)
        assertEquals("残缺标签", lines[0].text)
    }

    // ── YRC / QQ 逐字：正文里的 (起始,时长,标志) ────────────────────────

    @Test
    fun `yrc word tuples become word timing instead of visible digits`() {
        val lines = LrcParser.parse("[00:12.345]我(12345,500,0)们(12845,300,0)")
        assertEquals(1, lines.size)
        assertEquals("我们", lines[0].text, "元组里的数字不能留在正文里")
        assertEquals(12_345L, lines[0].startMs)
        assertEquals(listOf(12_345L, 12_845L), lines[0].cells.map { it.startMs })
    }

    @Test
    fun `yrc keeps plain text between tuples`() {
        val lines = LrcParser.parse("[00:01.000]Hello(1000,200,0) world(1200,300,0)")
        assertEquals(1, lines.size)
        assertEquals("Hello world", lines[0].text)
        assertTrue(lines[0].cells.size >= 2)
    }

    @Test
    fun `yrc respects the offset tag`() {
        val lines = LrcParser.parse("[offset:500]\n[00:01.000]你(1000,200,0)好(1200,200,0)")
        assertEquals(1, lines.size)
        assertEquals(1_500L, lines[0].cells.first().startMs)
    }
}
