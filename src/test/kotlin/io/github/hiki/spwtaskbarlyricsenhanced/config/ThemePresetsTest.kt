package io.github.hiki.spwtaskbarlyricsenhanced.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 主题预设：只包含外观类键，行为类设置（语言/手势/歌词源）不参与。
 */
class ThemePresetsTest {

    @Test
    fun `theme prefixes only cover look settings`() {
        assertTrue(ThemePresets.isThemeKey("appearance.bgShrink"))
        assertTrue(ThemePresets.isThemeKey("typography.fontSize"))
        assertTrue(ThemePresets.isThemeKey("viz.bars"))
        assertFalse(ThemePresets.isThemeKey("general.language"))
        assertFalse(ThemePresets.isThemeKey("general.gestureEnabled"))
        assertFalse(ThemePresets.isThemeKey("tools.backup"))
    }

    @Test
    fun `theme entries filter a full backup text`() {
        val full = SettingsBackup.format(
            listOf(
                "general.language" to "en",
                "display.secondLine" to "both",
                "appearance.bgHeightPercent" to "89",
                "viz.bars" to "5",
                "secondary.enabled" to "true"
            )
        )
        val entries = ThemePresets.themeEntries(full)
        assertEquals(
            listOf(
                "display.secondLine",
                "appearance.bgHeightPercent",
                "viz.bars"
            ),
            entries.map { it.first }
        )
    }

    @Test
    fun `theme names are sanitized`() {
        assertEquals("dark_compact", ThemePresets.sanitizeName("  dark/compact  "))
        assertEquals("theme", ThemePresets.sanitizeName("   "))
        assertEquals("a_b_c", ThemePresets.sanitizeName("a/b:c"))
    }
}
