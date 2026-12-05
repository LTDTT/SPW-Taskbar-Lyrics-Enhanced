package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import io.github.hiki.spwtaskbarlyricsenhanced.render.LyricLineSelector
import io.github.hiki.spwtaskbarlyricsenhanced.render.RomajiMode
import io.github.hiki.spwtaskbarlyricsenhanced.render.SecondLineMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * TTML 注音（ruby）。
 *
 * 真实歌词里注音有两种写法，都要支持：
 * - TTML2 标准 `<ruby>漢字<rt>かんじ</rt></ruby>`；
 * - AMLL/部分导出的 `ttm:ruby="かんじ"` 属性。
 *
 * 注音的价值：它比用户词典准，而且不用手动配。
 */
class TtmlRubyTest {

    private fun parse(body: String): List<LyricLine> = TtmlParser.parse(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
          <body><div>
            $body
          </div></body>
        </tt>
        """.trimIndent()
    )

    @Test
    fun `ruby element feeds the cell and leaves the base text only`() {
        val lines = parse(
            """
            <p begin="00:01.000" end="00:04.000">
              <span begin="00:01.000" end="00:02.000"><ruby>空<rt>そら</rt></ruby></span>
              <span begin="00:02.000" end="00:03.000">の</span>
            </p>
            """.trimIndent()
        )
        assertEquals(1, lines.size)
        assertEquals("空の", lines[0].text, "正文不能把注音也带上")
        assertEquals("そら", lines[0].cells[0].ruby)
        assertNull(lines[0].cells[1].ruby)
    }

    @Test
    fun `ttm ruby attribute feeds the cell`() {
        val lines = parse(
            """
            <p begin="00:01.000">
              <span begin="00:01.000" ttm:ruby="あお">青</span>
            </p>
            """.trimIndent()
        )
        assertEquals("青", lines[0].text)
        assertEquals("あお", lines[0].cells[0].ruby)
    }

    @Test
    fun `ruby outside spans does not duplicate the annotation`() {
        val lines = parse(
            """
            <p begin="00:01.000"><ruby>所為<rt>しょい</rt></ruby>だ</p>
            """.trimIndent()
        )
        assertEquals("所為だ", lines[0].text)
    }

    @Test
    fun `ruby flows into romaji rendering`() {
        val lines = parse(
            """
            <p begin="00:01.000" end="00:05.000">
              <span begin="00:01.000" end="00:03.000"><ruby>空<rt>そら</rt></ruby></span>
              <span begin="00:03.000" end="00:05.000">の</span>
            </p>
            """.trimIndent()
        )
        val pick = LyricLineSelector.pick(
            lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON
        )
        assertNotNull(pick)
        assertEquals("sorano", pick.romajiText)
        assertEquals("sora", pick.romajiCells[0].text)
        assertEquals("no", pick.romajiCells[1].text)
    }

    @Test
    fun `ruby wins over the user dictionary`() {
        val dir = java.nio.file.Files.createTempDirectory("spw-ruby-dict").toFile()
        try {
            KanjiReadings.resetForTest()
            java.io.File(dir, "kanji-readings.txt").writeText("空\tから\n")
            KanjiReadings.attach(dir)

            val lines = parse(
                """
                <p begin="00:01.000" end="00:05.000">
                  <span begin="00:01.000" end="00:05.000"><ruby>空<rt>そら</rt></ruby></span>
                </p>
                """.trimIndent()
            )
            val pick = LyricLineSelector.pick(
                lines, 0, SecondLineMode.AUTO, romajiMode = RomajiMode.ON
            )
            assertNotNull(pick)
            assertTrue(pick.romajiText!!.contains("sora"), "歌词自带注音优先于词典：${pick.romajiText}")
        } finally {
            KanjiReadings.resetForTest()
            dir.deleteRecursively()
        }
    }
}
