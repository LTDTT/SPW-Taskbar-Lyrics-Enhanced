package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 内置 MiSans VF：资源存在、能解析、覆盖中日文与拉丁字符，加粗可用。
 */
class EmbeddedFontTest {

    @Test
    fun `font is packaged and loads`() {
        EmbeddedFont.preload()
        assertTrue(EmbeddedFont.loaded, "内置 MiSans VF 应能加载")
        assertTrue(
            EmbeddedFont.familyName.contains("MiSans", ignoreCase = true),
            "家族名异常：${EmbeddedFont.familyName}"
        )
    }

    @Test
    fun `font covers cjk kana and latin`() {
        val font = EmbeddedFont.derive(24f, bold = false)
        assertTrue(font.canDisplay('空'), "应覆盖汉字")
        assertTrue(font.canDisplay('あ'), "应覆盖平假名")
        assertTrue(font.canDisplay('ア'), "应覆盖片假名")
        assertTrue(font.canDisplay('A'), "应覆盖拉丁")
        assertTrue(font.canDisplay('，'), "应覆盖中文标点")
    }

    @Test
    fun `embedded family matching`() {
        assertTrue(EmbeddedFont.isEmbedded(""))
        assertTrue(EmbeddedFont.isEmbedded("MiSans VF"))
        assertTrue(EmbeddedFont.isEmbedded("misans vf"))
        assertTrue(EmbeddedFont.isEmbedded("MiSans, Microsoft YaHei"))
        assertTrue(!EmbeddedFont.isEmbedded("Microsoft YaHei"))
        assertTrue(!EmbeddedFont.isEmbedded("Source Han Sans SC"))
    }

    @Test
    fun `bold derivation keeps the family`() {
        val regular = EmbeddedFont.derive(20f, bold = false)
        val bold = EmbeddedFont.derive(20f, bold = true)
        assertEquals(regular.family, bold.family)
        assertTrue(bold.isBold)
        assertTrue(!regular.isBold)
        assertEquals(20f, regular.size2D, 0.01f)
    }

    @Test
    fun `default settings use the embedded font`() {
        assertEquals("MiSans VF", RenderSettings.DEFAULT_FONT_FAMILY)
        assertEquals(RenderSettings.DEFAULT_FONT_FAMILY, RenderSettings().fontFamily)
    }
}
