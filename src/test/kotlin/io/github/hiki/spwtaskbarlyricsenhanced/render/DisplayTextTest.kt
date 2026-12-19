package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * 显示文本规范化：MiSans 缺字形的日文标点 / 半角假名不再导致整行回退到系统字体。
 */
class DisplayTextTest {

    @Test
    fun `japanese punctuation missing from MiSans maps to supported equivalents`() {
        assertTrue(!EmbeddedFont.canDisplay("星野源・李泳知"), "前提：・ 不在 MiSans 里")
        assertTrue(!EmbeddedFont.canDisplay("き〜たい"), "前提：〜 不在 MiSans 里")

        val a = DisplayText.normalize("星野源・李泳知")
        val b = DisplayText.normalize("き〜たい")
        assertEquals("星野源•李泳知", a)
        assertEquals("き～たい", b)
        assertTrue(EmbeddedFont.canDisplay(a), "规范化后整行应可用 MiSans 显示")
        assertTrue(EmbeddedFont.canDisplay(b), "规范化后整行应可用 MiSans 显示")
    }

    @Test
    fun `halfwidth katakana is normalized to fullwidth`() {
        val s = DisplayText.normalize("ﾗｰﾒﾝ・ｶﾞ")
        assertEquals("ラーメン•ガ", s)
        assertTrue(EmbeddedFont.canDisplay(s), "规范化后整行应可用 MiSans 显示")
        assertTrue(!EmbeddedFont.canDisplay("ﾗｰﾒﾝ"), "前提：半角假名不在 MiSans 里")
    }

    @Test
    fun `supported japanese is left untouched`() {
        val s = "あいうえおカタカナ漢字！？「」、。"
        assertSame(s, DisplayText.normalize(s))
        assertTrue(EmbeddedFont.canDisplay(s))
    }

    @Test
    fun `frame normalization keeps cells aligned`() {
        val frame = LyricsFrame(
            mainText = "き・み〜", secondText = "你・我", cover = null,
            cells = listOf(LyricCell(0, 1, "き"), LyricCell(1, 2, "・"), LyricCell(2, 3, "み"), LyricCell(3, 4, "〜")),
            positionMs = 0, lineStartMs = 0, lineEndMs = 1000,
            romajiText = "ki・mi", romajiCells = listOf(LyricCell(0, 1, "ki"), LyricCell(1, 2, "・"))
        )
        val out = DisplayText.normalizeFrame(frame)
        assertEquals("き•み～", out.mainText)
        assertEquals(listOf("き", "•", "み", "～"), out.cells.map { it.text })
        assertEquals("你•我", out.secondText)
        assertEquals("ki•mi", out.romajiText)
        assertEquals(listOf("ki", "•"), out.romajiCells.map { it.text })
        assertTrue(EmbeddedFont.canDisplay(out.mainText))
    }

    @Test
    fun `custom fonts bypass display normalization`() {
        val frame = LyricsFrame("き〜たい・", null, null, emptyList(), 0, 0, 1000)
        // 自定义系统字体本来就有这些字形：不能让用户的文字被换掉
        val custom = RenderSettings(fontFamily = "Microsoft YaHei")
        assertSame(frame, DisplayText.frameForPaint(custom, frame))
        // 内置 MiSans 才做等价规范化
        val embedded = DisplayText.frameForPaint(RenderSettings(), frame)
        assertEquals("き～たい•", embedded.mainText)
    }

    @Test
    fun `unchanged frame is returned as the same instance`() {
        val frame = LyricsFrame("あいう", null, null, emptyList(), 0, 0, 1000)
        assertSame(frame, DisplayText.normalizeFrame(frame))
    }
}
