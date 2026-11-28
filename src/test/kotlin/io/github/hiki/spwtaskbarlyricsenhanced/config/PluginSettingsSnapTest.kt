package io.github.hiki.spwtaskbarlyricsenhanced.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PluginSettingsSnapTest {

    private fun snap(raw: Float, range: IntRange): Int? =
        PluginSettings.snapValue(raw, range)

    @Test
    fun `messy float is rounded to integer`() {
        assertEquals(13, snap(13.025173f, 6..96))
        assertEquals(86, snap(85.54f, 40..100))
    }

    @Test
    fun `already clean value is not rewritten`() {
        assertNull(snap(13f, 6..96))
        assertNull(snap(85f, 40..100))
    }

    @Test
    fun `value is clamped into the range`() {
        assertEquals(40, snap(35f, 40..100))
        assertEquals(100, snap(120f, 40..100))
    }

    @Test
    fun `half step snaps to the nearest integer`() {
        assertEquals(14, snap(13.5f, 6..96))
    }
}