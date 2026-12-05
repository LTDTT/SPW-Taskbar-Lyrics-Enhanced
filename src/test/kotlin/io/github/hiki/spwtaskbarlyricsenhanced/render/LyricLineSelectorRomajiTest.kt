package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricLine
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
    fun `auto converts kana only lines`() {
        val pick = LyricLineSelector.pick(
            kanaLine, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.AUTO
        )!!
        assertEquals("konosoranoao", pick.romajiText)
        // 逐字单元跟着原文的时间戳走
        assertEquals(2, pick.romajiCells.size)
        assertEquals(0L, pick.romajiCells[0].startMs)
        assertEquals(500L, pick.romajiCells[1].startMs)
        assertEquals("kono", pick.romajiCells[0].text)
        // 第二行仍然是下一句——罗马音不在第二行
        assertEquals(SecondLineKind.NEXT, pick.secondKind)
    }

    @Test
    fun `auto skips lines with kanji`() {
        val pick = LyricLineSelector.pick(
            kanjiLine, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.AUTO
        )!!
        assertNull(pick.romajiText, "汉字行在自动模式下不转写")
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
            lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.AUTO
        )!!
        assertEquals("这片天空的蓝", pick.secondText, "第二行仍是译文")
        assertEquals(SecondLineKind.TRANSLATION, pick.secondKind)
        assertEquals("konosoranoao", pick.romajiText, "罗马音在上方，两者互不挤占")
        assertNotNull(pick.romajiText)
    }
}
