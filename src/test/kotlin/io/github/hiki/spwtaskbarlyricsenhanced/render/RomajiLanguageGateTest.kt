package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricLine
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.ReadingDictionary
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * 内置读音表只用于日语歌。
 *
 * 用户反馈：中文歌词的「我、心、天」这类同形汉字被读成了日语音。
 * 规则：全曲**任何一行含假名**才判定为日语；纯中文歌不启用读音表。
 */
class RomajiLanguageGateTest {

    private fun line(start: Long, text: String, cells: List<LyricCell> = emptyList()) =
        LyricLine(start, start + 1000, text, null, cells)

    @BeforeTest
    fun setUp() {
        ReadingDictionary.attachForTest(
            mapOf(
                "我" to "われ",
                "心" to "こころ",
                "天" to "てん",
                "東京" to "とうきょう",
                "空" to "そら"
            )
        )
    }

    @AfterTest
    fun tearDown() {
        ReadingDictionary.resetForTest()
    }

    @Test
    fun `chinese track gets no japanese readings`() {
        val lines = listOf(
            line(0, "我的心跳"),
            line(4_000, "天上的星星")
        )
        val pick = LyricLineSelector.pick(lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON)
        assertNull(pick?.romajiText, "纯中文歌不应出现日文罗马音")
        assertEquals(emptyList(), pick?.romajiCells, "也不应给字级单元注音")
    }

    @Test
    fun `japanese track still annotates pure kanji lines`() {
        val lines = listOf(
            line(0, "東京"),
            line(4_000, "つぎのきょく")
        )
        val pick = LyricLineSelector.pick(lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON)
        assertNotNull(pick?.romajiText)
        assertEquals("toukyou", pick.romajiText, "整曲有假名时，纯汉字行也应注音")
    }

    @Test
    fun `chinese line inside a chinese track stays untouched even with kanji cells`() {
        val cells = listOf(
            LyricCell(0, 500, "我"),
            LyricCell(500, 1000, "心")
        )
        val lines = listOf(
            line(0, "我心", cells),
            line(4_000, "在天上")
        )
        val pick = LyricLineSelector.pick(lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON)
        assertNull(pick?.romajiText)
        // 不注音时整行注音结果为空（不会给每个单元塞空串）
        assertEquals(emptyList(), pick?.romajiCells)
    }

    @Test
    fun `mixed song keeps chinese lines unannotated`() {
        // 同一首歌里中日混排：日文行有假名 → 注音；中文行含「们/爱」→ 中文专用字 → 不注音
        val lines = listOf(
            line(0, "この空の"),
            line(4_000, "我们的爱"),
            line(8_000, "つぎのきょく")
        )
        val ja = LyricLineSelector.pick(lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON)
        assertEquals("konosorano", ja?.romajiText, "日文行应注音")

        val zh = LyricLineSelector.pick(lines, 4_000, SecondLineMode.AUTO, romajiMode = RomajiMode.ON)
        assertNull(zh?.romajiText, "中文行即使在同一首日文歌里也不应注音")
    }

    @Test
    fun `traditional chinese lines are detected too`() {
        val lines = listOf(
            line(0, "この空の"),
            line(4_000, "我們的心"),
            line(8_000, "つぎ")
        )
        val zh = LyricLineSelector.pick(lines, 4_000, SecondLineMode.AUTO, romajiMode = RomajiMode.ON)
        assertNull(zh?.romajiText, "繁体中文行也不应注音")
    }

    @Test
    fun `pure kanji japanese line still works next to japanese lines`() {
        // 「東京」全是中日共用汉字，靠左右邻居判定：紧挨日文行 → 按日文处理
        val lines = listOf(
            line(0, "東京"),
            line(4_000, "つぎのきょく"),
            line(8_000, "我们的爱")
        )
        val ja = LyricLineSelector.pick(lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON)
        assertEquals("toukyou", ja?.romajiText, "全共用汉字的日文行仍应注音")
    }

    @Test
    fun `japanese line with kana in a japanese track is annotated`() {
        val lines = listOf(line(0, "この空"), line(4_000, "つぎ"))
        val pick = LyricLineSelector.pick(lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON)
        assertEquals("konosora", pick?.romajiText)
    }
}
