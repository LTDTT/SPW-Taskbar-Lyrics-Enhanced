package io.github.hiki.spwtaskbarlyricsenhanced.render

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 「逐字节奏自适应」与「歌词偏移」的互斥约定（用户要求）：
 * 自适应开启时歌词偏移禁用（生效值恒为 0），关闭时原样生效。
 *
 * 历史：v1.2.32 曾按"两者正交"改成叠加生效（偏移始终应用），
 * 真机验证后用户明确要求回到互斥——自适应开启时由自适应接管。
 * 合并前请勿单方面再改这条约定。
 */
class AdaptiveOffsetGateTest {

    @Test
    fun adaptiveOnDisablesOffset() {
        val s = RenderSettings(adaptiveWordTiming = true, lyricOffsetMs = 1_200)
        assertEquals(0, effectiveLyricOffsetMs(s))
    }

    @Test
    fun adaptiveOffKeepsOffset() {
        val s = RenderSettings(adaptiveWordTiming = false, lyricOffsetMs = 1_200)
        assertEquals(1_200, effectiveLyricOffsetMs(s))
        val negative = RenderSettings(adaptiveWordTiming = false, lyricOffsetMs = -800)
        assertEquals(-800, effectiveLyricOffsetMs(negative))
    }
}
