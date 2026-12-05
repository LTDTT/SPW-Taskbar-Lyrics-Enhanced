package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.io.File
import java.nio.file.Files
import io.github.hiki.spwtaskbarlyricsenhanced.render.LyricLineSelector
import io.github.hiki.spwtaskbarlyricsenhanced.render.RomajiMode
import io.github.hiki.spwtaskbarlyricsenhanced.render.SecondLineMode
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 用户自定义汉字读音词典。
 *
 * 这是把「汉字无法注音」补上的唯一入口：词典里有的词能标，没有的保持原样。
 */
class KanjiReadingsTest {

    private lateinit var dir: File

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("spw-readings").toFile()
        KanjiReadings.resetForTest()
        KanjiReadings.attach(dir)
    }

    @AfterTest
    fun tearDown() {
        KanjiReadings.resetForTest()
        dir.deleteRecursively()
    }

    private fun write(text: String) {
        File(dir, "kanji-readings.txt").writeText(text)
        KanjiReadings.attach(dir)
    }

    @Test
    fun `parses tab and space separated entries`() {
        val map = KanjiReadings.parse("# 注释\n空\tsora\n青さ あおさ\n所為\tshoi")
        assertEquals("sora", map["空"])
        assertEquals("aosa", map["青さ"], "假名读音要转成罗马音")
        assertEquals("shoi", map["所為"])
    }

    @Test
    fun `longest match wins`() {
        write("所\t tokoro\n所為\t shoi")
        assertEquals("shoiだ", KanjiReadings.annotate("所為だ"), "「所為」应优先于「所」；假名原样保留")
        assertEquals("tokoro", KanjiReadings.annotate("所"))
    }

    @Test
    fun `unknown kanji stays untouched`() {
        write("空\tsora")
        assertEquals("sora緑", KanjiReadings.annotate("空緑"))
        assertFalse(KanjiReadings.hasAnyIn("緑だけ"), "没有词典词就不该触发注音")
    }

    @Test
    fun `loads from data dir and counts entries`() {
        write("空\tsora\n青\tao")
        assertEquals(2, KanjiReadings.size)
        assertEquals("sora", KanjiReadings.readingFor("空"))
    }

    @Test
    fun `selector annotates kanji cells using the dictionary`() {
        write("空\tsora\n青さ\taosa")
        val cells = listOf(
            LyricCell(0, 500, "この"),
            LyricCell(500, 1000, "空"),
            LyricCell(1000, 1500, "の")
        )
        val line = LyricLine(0, 2000, "この空の", null, cells)
        val pick = LyricLineSelector.pick(
            listOf(line), 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON
        )
        assertNotNull(pick?.romajiText)
        assertTrue(pick.romajiText!!.contains("sora"), "汉字应有的读音：${pick.romajiText}")
        assertEquals("kono", pick.romajiCells[0].text, "「この」是假名，应转写为 kono")
        assertEquals("sora", pick.romajiCells[1].text, "「空」单元应标上 sora")
        assertEquals("no", pick.romajiCells[2].text)
    }
}
