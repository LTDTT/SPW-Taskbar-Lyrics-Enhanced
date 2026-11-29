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
    fun gradientPairSpansTones() {
        val pair = Monet.gradientPair(solid(Color(40, 120, 200)))
        assertNotNull(pair)
        assertEquals(2, pair.size)
        assertTrue(pair[0] != pair[1], "渐变两端应不同")
    }
}