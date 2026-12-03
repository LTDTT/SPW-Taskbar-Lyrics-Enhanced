package io.github.hiki.spwtaskbarlyricsenhanced.render

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 「逐字节奏自适应」与「歌词偏移」是**正交**的两件事，不该互斥。
 *
 * - 偏移挪的是整条时间轴，决定**选哪一句**；
 * - 自适应只调"句内按字数合成的推进速度"，决定**一句里字与字的快慢**。
 *
 * 曾经这里钉的是"自适应开启时偏移归零"（v1.2.2 的用户要求），
 * 但代价是默认配置（自适应默认开）下那个 ±5000ms 的偏移滑块
 * 可拖、可存、**完全不起作用**——而"整首歌词比唱得快半秒"恰恰只能靠偏移解决，
 * 自适应救不了行级错位。v1.2.32 起改为叠加生效。
 */
class AdaptiveOffsetGateTest {

    @Test
    fun offsetAppliesWhenAdaptiveOn() {
        val s = RenderSettings(adaptiveWordTiming = true, lyricOffsetMs = 1_200)
        assertEquals(1_200, effectiveLyricOffsetMs(s))
    }

    @Test
    fun offsetAppliesWhenAdaptiveOff() {
        val s = RenderSettings(adaptiveWordTiming = false, lyricOffsetMs = 1_200)
        assertEquals(1_200, effectiveLyricOffsetMs(s))
        val negative = RenderSettings(adaptiveWordTiming = false, lyricOffsetMs = -800)
        assertEquals(-800, effectiveLyricOffsetMs(negative))
    }

    @Test
    fun defaultOffsetIsZero() {
        assertEquals(0, effectiveLyricOffsetMs(RenderSettings()))
    }
}
