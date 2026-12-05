package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricLine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 罗马音在第二行里的位置。
 *
 * 它是**兜底位**：译文优先，没有译文时才有罗马音的位置；
 * 汉字行在自动模式下必须跳过，否则会出现「汉字 + 罗马音」混排。
 */
class LyricLineSelectorRomajiTest {

    private fun line(start: Long, text: String, translation: String? = null) =
        LyricLine(start, start + 1000, text, translation, emptyList())

    private val kanaOnly = listOf(
        line(0, "このそらのあお"),
        line(4_000, "つぎのきょく")
    )

    private val withKanji = listOf(
        line(0, "この空の青さ"),
        line(4_000, "つぎ")
    )

    @Test
    fun `off shows the next line as before`() {
        val pick = LyricLineSelector.pick(kanaOnly, 0, SecondLineMode.AUTO)!!
        assertEquals("つぎのきょく", pick.secondText)
        assertEquals(SecondLineKind.NEXT, pick.secondKind)
    }

    @Test
    fun `auto turns kana only lines into romaji`() {
        val pick = LyricLineSelector.pick(
            kanaOnly, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.AUTO
        )!!
        assertEquals("konosoranoao", pick.secondText)
        assertEquals(SecondLineKind.ROMAJI, pick.secondKind)
    }

    @Test
    fun `auto skips lines with kanji`() {
        val pick = LyricLineSelector.pick(
            withKanji, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.AUTO
        )!!
        assertEquals(SecondLineKind.NEXT, pick.secondKind, "汉字行在自动模式下不转写")
        assertNull(pick.secondText?.takeIf { it.matches(Regex("""[A-Za-z' ]+""")) })
    }

    @Test
    fun `on converts mixed lines and keeps kanji`() {
        val pick = LyricLineSelector.pick(
            withKanji, 0, SecondLineMode.NEXT, romajiMode = RomajiMode.ON
        )!!
        assertEquals(SecondLineKind.ROMAJI, pick.secondKind)
        assertEquals("kono空no青sa", pick.secondText)
    }

    @Test
    fun `translation wins over romaji`() {
        val lines = listOf(
            line(0, "このそらのあお", "这片天空的蓝"),
            line(4_000, "つぎ")
        )
        val pick = LyricLineSelector.pick(
            lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.AUTO
        )!!
        assertEquals("这片天空的蓝", pick.secondText)
        assertEquals(SecondLineKind.TRANSLATION, pick.secondKind)
    }

    @Test
    fun `translation mode falls back to romaji instead of ellipsis`() {
        val pick = LyricLineSelector.pick(
            kanaOnly, 0, SecondLineMode.TRANSLATION,
            trackHasTranslation = true, romajiMode = RomajiMode.AUTO
        )!!
        assertEquals("konosoranoao", pick.secondText)
        assertEquals(SecondLineKind.ROMAJI, pick.secondKind)
    }
}
