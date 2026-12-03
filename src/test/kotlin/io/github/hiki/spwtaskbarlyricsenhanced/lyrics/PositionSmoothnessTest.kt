package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 时间轴平滑性回归测试（用户反馈：歌词不够顺滑、略微滞后）。
 *
 * · 平滑锚定：1Hz 回调报告值滞后一拍时，不再硬拽回（锯齿 + 平均滞后）
 * · 重复回调容忍：单次同值（位置取整抖动）不冻结外推，连续两次才冻结
 */
class PositionSmoothnessTest {

    private var clock = 0L

    @Before
    fun setUp() {
        clock = 0L
        LyricsStore.clear()
        LyricsStore.nanoClock = { clock }
    }

    @Test
    fun anchorSlewSmoothsStaleReports() {
        // 真实速率 1ms/ms，但报告恒滞后 300ms
        LyricsStore.onIsPlayingChanged(true)
        LyricsStore.onPositionUpdated(0)
        clock = 1_000; LyricsStore.onPositionUpdated(700)     // 真实 1000
        val afterFirst = LyricsStore.estimatedPositionMs()
        // 旧行为硬拽回 700（锯齿 + 滞后）；新行为只吸收 20% → ≈940
        assertTrue("纠偏后位置 $afterFirst 应 >= 900（不再硬拽回）", afterFirst >= 900L)
        clock = 2_000; LyricsStore.onPositionUpdated(1_700)   // 真实 2000
        val afterSecond = LyricsStore.estimatedPositionMs()
        assertTrue("持续跟踪 $afterSecond 应 >= 1850", afterSecond >= 1_850L)
    }

    @Test
    fun singleRepeatDoesNotFreeze() {
        LyricsStore.onIsPlayingChanged(true)
        LyricsStore.onPositionUpdated(0)
        clock = 500; LyricsStore.onPositionUpdated(500)       // 推进
        clock = 1_000; LyricsStore.onPositionUpdated(1_000)   // 推进
        clock = 1_500
        LyricsStore.onPositionUpdated(1_000)                  // 单次同值（取整抖动）
        val est = LyricsStore.estimatedPositionMs()
        // 不冻结：外推继续（1000 + 500 = 1500 附近）
        assertTrue("单次重复后外推应继续（$est ≈ 1500）", est >= 1_400L)
    }

    @Test
    fun doubleRepeatFreezes() {
        LyricsStore.onIsPlayingChanged(true)
        LyricsStore.onPositionUpdated(0)
        clock = 1_000; LyricsStore.onPositionUpdated(1_000)
        clock = 2_000; LyricsStore.onPositionUpdated(1_000)   // 同值 1
        clock = 3_000; LyricsStore.onPositionUpdated(1_000)   // 同值 2 → 冻结
        val est = LyricsStore.estimatedPositionMs()
        assertTrue("连续停滞应冻结在 $est ≈ 1000", est <= 1_100L)
    }
}