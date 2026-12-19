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
    fun `fallback cache key separates different missing glyph sets`() {
        EmbeddedFont.preload()
        // 以前按脚本块缓存：♪ 与 😀 都落到 "other"，先出现的 ♪ 会污染后面 emoji 行的回退字体
        val jpNote = EmbeddedFont.fallbackCacheKey("あ♪")
        val emoji = EmbeddedFont.fallbackCacheKey("😀")
        assertTrue(jpNote != emoji, "缺字集合不同不能共用回退缓存：$jpNote vs $emoji")
        assertTrue(jpNote != EmbeddedFont.fallbackCacheKey("あ😀"), "同为日文但缺字不同应区分")
        assertEquals(jpNote, EmbeddedFont.fallbackCacheKey("い♪"), "同脚本、同缺字集合应复用同一缓存键")
        assertTrue(emoji != EmbeddedFont.fallbackCacheKey("😁"), "不同 emoji 不能共用缓存")
        assertTrue(EmbeddedFont.fallbackCacheKey("あ").endsWith("|"), "无缺字时缺字部分为空")
    }

    @Test
    fun `default settings use the embedded font`() {
        assertEquals("MiSans VF", RenderSettings.DEFAULT_FONT_FAMILY)
        assertEquals(RenderSettings.DEFAULT_FONT_FAMILY, RenderSettings().fontFamily)
    }
}
