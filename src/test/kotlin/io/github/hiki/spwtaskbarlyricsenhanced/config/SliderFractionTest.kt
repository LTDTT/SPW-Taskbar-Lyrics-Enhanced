package io.github.hiki.spwtaskbarlyricsenhanced.config

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 宿主偶尔把滑块写成 0..1 的归一化分数（实测封面圆角 = 0.85999817），
 * 读取时要换算回真实刻度，否则圆角会被当成 1% 左右。
 */
class SliderFractionTest {

    @Test
    fun `fraction is scaled by range max`() {
        assertEquals(43f, PluginSettings.normalizeSliderValue(0.85999817f, 0..50), 0.01f)
        assertEquals(80f, PluginSettings.normalizeSliderValue(0.8f, 30..100), 0.01f)
        assertEquals(57f, PluginSettings.normalizeSliderValue(0.57f, 0..100), 0.01f)
    }

    @Test
    fun `normal values are untouched`() {
        assertEquals(18f, PluginSettings.normalizeSliderValue(18f, 0..50), 0.001f)
        assertEquals(0f, PluginSettings.normalizeSliderValue(0f, 0..50), 0.001f)
        assertEquals(1f, PluginSettings.normalizeSliderValue(1f, 0..50), 0.001f)
        assertEquals(0.86f, PluginSettings.normalizeSliderValue(0.86f, 0..9), 0.001f)
    }

    @Test
    fun `result is clamped into range`() {
        assertEquals(90f, PluginSettings.normalizeSliderValue(0.9f, 30..100), 0.01f)
        assertEquals(0f, PluginSettings.normalizeSliderValue(-5f, 0..50), 0.001f)
    }
}
