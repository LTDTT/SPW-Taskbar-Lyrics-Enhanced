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
 * 罗马音**不占第二行**：它单独放在主行上方，和原文共用字级时间。
 *
 * 这里钉三件事：自动模式跳过汉字行、开启模式保留汉字、第二行（译文/下一句）不受影响。
 */
class LyricLineSelectorRomajiTest {

    // 这类用例验证的是「没有读音表时的纯假名逻辑」：显式禁用内置读音表
    @BeforeTest
    fun setUp() {
        ReadingDictionary.attachForTest(emptyMap())
    }

    @AfterTest
    fun tearDown() {
        ReadingDictionary.resetForTest()
    }

    private fun line(
        start: Long,
        text: String,
        translation: String? = null,
        cells: List<LyricCell> = emptyList()
    ) = LyricLine(start, start + 1000, text, translation, cells)

    private val kanaCells = listOf(
        LyricCell(0, 500, "この"),
        LyricCell(500, 1000, "そらの")
    )

    private val kanaLine = listOf(
        line(0, "このそらのあお", cells = kanaCells),
        line(4_000, "つぎのきょく")
    )

    private val kanjiLine = listOf(
        line(0, "この空の青さ"),
        line(4_000, "つぎ")
    )

    @Test
    fun `off produces no romaji`() {
        val pick = LyricLineSelector.pick(kanaLine, 0, SecondLineMode.AUTO)!!
        assertNull(pick.romajiText)
        assertEquals(emptyList(), pick.romajiCells)
        // 第二行维持原行为：下一句
        assertEquals("つぎのきょく", pick.secondText)
        assertEquals(SecondLineKind.NEXT, pick.secondKind)
    }

    @Test
    fun `cells keep a one to one mapping with the source`() {
        val pick = LyricLineSelector.pick(
            kanaLine, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON
        )!!
        assertEquals("konosoranoao", pick.romajiText)
        // 每个原文单元一个罗马音单元（长度相同、时间戳相同），绘制端才能按字对齐
        assertEquals(2, pick.romajiCells.size)
        assertEquals(0L, pick.romajiCells[0].startMs)
        assertEquals(500L, pick.romajiCells[1].startMs)
        assertEquals("kono", pick.romajiCells[0].text)
        assertEquals("sorano", pick.romajiCells[1].text)
        assertEquals(SecondLineKind.NEXT, pick.secondKind)
    }

    @Test
    fun `kanji cells stay empty so nothing is drawn above them`() {
        val cells = listOf(
            io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell(0, 500, "この"),
            io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell(500, 1000, "空の")
        )
        val lines = listOf(line(0, "この空の", cells = cells), line(4_000, "つぎ"))
        val pick = LyricLineSelector.pick(lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON)!!
        assertEquals("kono", pick.romajiCells[0].text)
        assertEquals("", pick.romajiCells[1].text, "含汉字的单元不标注")
    }

    @Test
    fun `whole line without kana gets no romaji`() {
        val lines = listOf(line(0, "空青"), line(4_000, "つぎ"))
        val pick = LyricLineSelector.pick(lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON)!!
        assertNull(pick.romajiText, "没有假名的行不转写")
    }

    @Test
    fun `on converts mixed lines and keeps kanji`() {
        val pick = LyricLineSelector.pick(
            kanjiLine, 0, SecondLineMode.NEXT, romajiMode = RomajiMode.ON
        )!!
        assertEquals("kono空no青sa", pick.romajiText)
    }

    @Test
    fun `translation and romaji coexist`() {
        val lines = listOf(
            line(0, "このそらのあお", "这片天空的蓝"),
            line(4_000, "つぎ")
        )
        val pick = LyricLineSelector.pick(
            lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON
        )!!
        assertEquals("这片天空的蓝", pick.secondText, "第二行仍是译文")
        assertEquals(SecondLineKind.TRANSLATION, pick.secondKind)
        assertEquals("konosoranoao", pick.romajiText, "罗马音在上方，两者互不挤占")
        assertNotNull(pick.romajiText)
    }
}
