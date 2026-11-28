package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 「副屏」组的语义测试：开关默认开、位置默认跟随主屏、微调叠加。
 */
class SecondaryPaneSettingsTest {

    @Test
    fun defaultsMatchPreferenceConfig() {
        val d = RenderSettings()
        assertTrue(d.secondaryEnabled)
        assertEquals(SecondaryAnchorMode.FOLLOW, d.secondaryAnchor)
        assertEquals(0, d.secondaryXOffset)
        assertEquals(0, d.secondaryYOffset)
    }

    @Test
    fun followKeepsMainAnchorAndAddsOffsets() {
        val s = RenderSettings(
            anchor = TaskbarAnchor.LEFT,
            xOffset = 10,
            yOffset = -5,
            secondaryXOffset = 7,
            secondaryYOffset = 3
        )
        val e = s.forSecondaryPane()
        assertEquals(TaskbarAnchor.LEFT, e.anchor)
        assertEquals(17, e.xOffset)
        assertEquals(-2, e.yOffset)
    }

    @Test
    fun explicitAnchorOverridesMain() {
        val s = RenderSettings(
            anchor = TaskbarAnchor.LEFT,
            secondaryAnchor = SecondaryAnchorMode.RIGHT
        )
        assertEquals(TaskbarAnchor.RIGHT, s.forSecondaryPane().anchor)
    }

    @Test
    fun followOnDefaultAnchorIsIdentityForAnchor() {
        for (mode in listOf(SecondaryAnchorMode.LEFT, SecondaryAnchorMode.CENTER, SecondaryAnchorMode.RIGHT)) {
            val s = RenderSettings(anchor = TaskbarAnchor.LEFT, secondaryAnchor = mode)
            assertEquals(mode.name.lowercase().let { TaskbarAnchor.valueOf(it.uppercase()) }, s.forSecondaryPane().anchor)
        }
    }

    @Test
    fun unrelatedFieldsSurvive() {
        val s = RenderSettings(
            fontSize = 22f,
            showCover = false,
            secondaryAnchor = SecondaryAnchorMode.CENTER
        )
        val e = s.forSecondaryPane()
        assertEquals(22f, e.fontSize)
        assertEquals(false, e.showCover)
        assertEquals(TaskbarAnchor.CENTER, e.anchor)
    }
}