package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.config.PluginSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 手势切歌动画样式：四种形态都要在设置里可选，默认仍是推屏。
 */
class SwipeAnimationTest {

    @Test
    fun `all styles are available`() {
        assertEquals(
            setOf("SLIDE", "FADE", "ZOOM", "SLIDE_UP"),
            SwipeAnimation.entries.map { it.name }.toSet()
        )
    }

    @Test
    fun `default stays slide`() {
        val defaults = PluginSettings.defaultSettingValues().toMap()
        assertEquals("slide", defaults["general.swipeAnimation"])
    }
}
