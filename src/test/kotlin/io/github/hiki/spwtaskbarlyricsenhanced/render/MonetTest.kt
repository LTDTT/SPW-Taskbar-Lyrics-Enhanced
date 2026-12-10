package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MonetTest {

    private fun solid(color: Color): BufferedImage =
        BufferedImage(24, 24, BufferedImage.TYPE_INT_ARGB).apply {
            val g = createGraphics()
            g.color = color
            g.fillRect(0, 0, 24, 24)
            g.dispose()
        }

    @Test
    fun redCoverYieldsWarmTones() {
        val tones = Monet.tones(solid(Color(200, 40, 40)))
        assertNotNull(tones, "彩色封面应能取色")
        assertTrue(tones.gradient.size >= 3, "渐变色阶至少 3 档")
        assertTrue(tones.hue < 0.08f || tones.hue > 0.92f, "色相应偏红，实际 ${tones.hue}")
    }

    @Test
    fun grayCoverReturnsNull() {
        assertNull(Monet.tones(solid(Color(128, 128, 128))), "灰度封面不强行染色")
        assertNull(Monet.tones(null))
    }

    @Test
    fun grayCoverYieldsMonochromeTones() {
        val tones = Monet.monochromeTones(solid(Color(128, 128, 128)))
        assertNotNull(tones, "灰度封面应有单色莫奈兜底")
        assertEquals(0f, tones.hue, 1e-6f)
        assertEquals(tones.lyric.red, tones.lyric.green, "单色莫奈应为中性灰")
        assertEquals(tones.lyric.green, tones.lyric.blue, "单色莫奈应为中性灰")
        assertTrue(tones.gradient.size >= 3, "单色也应有多档灰阶")
        assertTrue(tones.lyric.red > tones.gradient.last().red, "亮字色应比深色阶亮")
    }

    @Test
    fun grayCoverGradientPairIsMonochrome() {
        val pair = Monet.gradientPair(solid(Color(200, 200, 200)))
        assertNotNull(pair, "灰度封面的渐变端点应走单色莫奈")
        assertTrue(pair[0] != pair[1], "单色渐变两端仍应有明暗差")
    }

    @Test
    fun gradientPairSpansTones() {
        val pair = Monet.gradientPair(solid(Color(40, 120, 200)))
        assertNotNull(pair)
        assertEquals(2, pair.size)
        assertTrue(pair[0] != pair[1], "渐变两端应不同")
    }
}