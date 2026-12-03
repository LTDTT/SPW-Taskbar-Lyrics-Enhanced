package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 帧率档位与低性能模式的**帧率约束**。
 *
 * 低性能模式的设计原则：只改「怎么画、画多快」，不改「画什么」——
 * 所以它唯一的体现之一就是把动画帧率封顶到 30fps。
 */
class FrameRateSettingTest {

    @Test
    fun `auto follows the display refresh rate`() {
        val s = RenderSettings(animationFrameRate = AnimationFrameRate.AUTO)
        assertEquals(60, s.effectiveFrameRate(60))
        assertEquals(144, s.effectiveFrameRate(144))
        // 异常刷新率要夹在合理范围内
        assertEquals(24, s.effectiveFrameRate(10))
    }

    @Test
    fun `explicit tiers are honoured`() {
        assertEquals(30, RenderSettings(animationFrameRate = AnimationFrameRate.FPS_30).effectiveFrameRate(144))
        assertEquals(60, RenderSettings(animationFrameRate = AnimationFrameRate.FPS_60).effectiveFrameRate(144))
        assertEquals(120, RenderSettings(animationFrameRate = AnimationFrameRate.FPS_120).effectiveFrameRate(144))
    }

    @Test
    fun `low performance caps at 30fps`() {
        val low = RenderSettings(animationFrameRate = AnimationFrameRate.FPS_120, lowPerformance = true)
        assertEquals(30, low.effectiveFrameRate(144), "低性能模式应把 120 封顶到 30")

        val lowAuto = RenderSettings(animationFrameRate = AnimationFrameRate.AUTO, lowPerformance = true)
        assertEquals(30, lowAuto.effectiveFrameRate(60))

        // 用户本来就选了更低的档位时，不该被抬高
        val low30 = RenderSettings(animationFrameRate = AnimationFrameRate.FPS_30, lowPerformance = true)
        assertEquals(30, low30.effectiveFrameRate(144))
    }

    @Test
    fun `config values round trip`() {
        for (rate in AnimationFrameRate.entries) {
            val value = AnimationFrameRate.configValue(rate)
            assertEquals(
                rate, AnimationFrameRate.of(value),
                "写进配置的值 $value 必须能读回到 $rate"
            )
        }
    }
}
