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
import kotlin.test.assertTrue

/**
 * 读音表接入注音渲染：汉字现在也能标罗马音。
 *
 * 用注入的小词典测，不依赖内置资源的具体读音。
 */
class DictionaryRomajiTest {

    private fun line(
        start: Long,
        text: String,
        translation: String? = null,
        cells: List<LyricCell> = emptyList()
    ) = LyricLine(start, start + 1000, text, translation, cells)

    @BeforeTest
    fun setUp() {
        ReadingDictionary.attachForTest(
            mapOf(
                "空" to "そら",
                "青" to "あお",
                "所為" to "しょい",
                "音楽" to "おんがく"
            )
        )
    }

    @AfterTest
    fun tearDown() {
        ReadingDictionary.resetForTest()
    }

    @Test
    fun `longest match wins over single characters`() {
        // 词典里同时有 所 / 為 / 所為 时，整词优先
        ReadingDictionary.attachForTest(
            mapOf("所" to "ところ", "為" to "ため", "所為" to "しょい")
        )
        assertEquals("しょい", ReadingDictionary.annotate("所為"))
    }

    @Test
    fun `kanji only line gets romaji`() {
        val lines = listOf(line(0, "音楽"), line(4_000, "つぎ"))
        val pick = LyricLineSelector.pick(
            lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON
        )
        assertNotNull(pick)
        assertEquals("ongaku", pick.romajiText)
    }

    @Test
    fun `mixed line keeps kana and annotates kanji`() {
        val lines = listOf(line(0, "この空の青"), line(4_000, "つぎ"))
        val pick = LyricLineSelector.pick(
            lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON
        )!!
        assertEquals("konosoranoao", pick.romajiText)
    }

    @Test
    fun `word split across cells is annotated proportionally`() {
        // 「所為」被拆成两个单字单元：读音按字数摊开
        val cells = listOf(
            LyricCell(0, 300, "所"),
            LyricCell(300, 600, "為"),
            LyricCell(600, 1000, "だ")
        )
        val lines = listOf(line(0, "所為だ", cells = cells), line(4_000, "つぎ"))
        val pick = LyricLineSelector.pick(
            lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON
        )!!
        assertEquals("shoida", pick.romajiText)
        assertEquals(3, pick.romajiCells.size)
        assertEquals("sho", pick.romajiCells[0].text)
        assertEquals("i", pick.romajiCells[1].text)
        assertEquals("da", pick.romajiCells[2].text)
    }

    @Test
    fun `unknown kanji cell stays empty`() {
        val cells = listOf(
            LyricCell(0, 400, "空"),
            LyricCell(400, 700, "と"),
            LyricCell(700, 1000, "鸛")
        )
        val lines = listOf(line(0, "空と鸛", cells = cells), line(4_000, "つぎ"))
        val pick = LyricLineSelector.pick(
            lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON
        )!!
        assertEquals("sora", pick.romajiCells[0].text)
        assertEquals("to", pick.romajiCells[1].text)
        assertEquals("", pick.romajiCells[2].text, "查不到的字不能硬凑")
    }

    @Test
    fun `lyric-provided ruby wins over dictionary`() {
        val cells = listOf(
            LyricCell(0, 1000, "空", ruby = "から")
        )
        val lines = listOf(line(0, "空", cells = cells), line(4_000, "つぎ"))
        val pick = LyricLineSelector.pick(
            lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON
        )!!
        assertEquals("kara", pick.romajiCells[0].text, "歌词自带注音优先于词典")
        assertTrue(pick.romajiText!!.contains("kara"), "整行也应使用歌词注音：${pick.romajiText}")
    }

    @Test
    fun `off mode still disables everything`() {
        val lines = listOf(line(0, "音楽"), line(4_000, "つぎ"))
        val pick = LyricLineSelector.pick(lines, 0, SecondLineMode.AUTO)
        assertNull(pick?.romajiText)
    }
}
