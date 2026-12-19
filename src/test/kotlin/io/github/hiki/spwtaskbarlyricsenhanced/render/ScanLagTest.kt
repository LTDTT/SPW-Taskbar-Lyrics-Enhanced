package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 逐字扫描的「无滞后」平滑：
 * - 正常播放的连续小步推进直接跟随目标（不再恒定慢 ~43ms）；
 * - 宿主位置校正 / 回退这类跳变仍走 60ms 平滑，避免高亮闪现。
 */
class ScanLagTest {

    @Test
    fun `continuous progress follows target without lag`() {
        val s = ScanSmoother(durationMs = 60L)
        var now = 1_000_000_000L
        s.retarget(0.10, nowNanos = now)
        // 模拟 60fps 下 2.5 秒一句：每帧约 0.0067
        var target = 0.10
        repeat(30) {
            now += 16_666_667L
            target += 0.0067
            s.retarget(target, nowNanos = now)
            assertEquals(target, s.level(nowNanos = now), 1e-9, "连续推进不应被平滑拖慢")
        }
    }

    @Test
    fun `a jump in target is still smoothed`() {
        val s = ScanSmoother(durationMs = 60L)
        val t0 = 1_000_000_000L
        s.retarget(0.10, nowNanos = t0)
        // 1 帧（16.67ms）内前进 0.15：这是宿主校正/拖动的跳变，应平滑
        val t1 = t0 + 16_666_667L
        s.retarget(0.25, nowNanos = t1)
        val early = s.level(nowNanos = t1)
        assertTrue(early < 0.25, "跳变应平滑而不是瞬移：$early")
        assertTrue(early >= 0.10, "不能倒退：$early")
        val later = s.level(nowNanos = t1 + 70_000_000L)
        assertEquals(0.25, later, 1e-6, "60ms 后应追到目标")
    }

    @Test
    fun `a jump stays smoothed across following frames while target advances`() {
        val s = ScanSmoother(durationMs = 60L)
        val t0 = 1_000_000_000L
        s.retarget(0.10, nowNanos = t0)
        val t1 = t0 + 16_666_667L
        s.retarget(0.25, nowNanos = t1) // 跳变，开始 60ms 追赶
        // 下一帧目标继续正常前进：不能被当成连续小步而瞬间对齐，否则 60ms 平滑只撑一帧
        val t2 = t1 + 16_666_667L
        s.retarget(0.2567, nowNanos = t2)
        val mid = s.level(nowNanos = t2)
        assertTrue(mid > 0.10 && mid < 0.25, "追赶中应仍处于中间位置：$mid")
        val later = s.level(nowNanos = t1 + 70_000_000L)
        assertEquals(0.2567, later, 1e-6, "60ms 后应到达新目标")
        // 追赶结束后，后续正常推进重新无滞后
        s.retarget(0.2634, nowNanos = t2 + 70_000_000L)
        assertEquals(0.2634, s.level(nowNanos = t2 + 70_000_000L), 1e-9)
    }

    @Test
    fun `backward correction is smoothed not snapped`() {
        val s = ScanSmoother(durationMs = 60L)
        var now = 1_000_000_000L
        s.retarget(0.50, nowNanos = now)
        now += 16_000_000L
        s.retarget(0.49, nowNanos = now) // 小幅回退（容差内）
        val mid = s.level(nowNanos = now + 16_000_000L)
        assertTrue(mid < 0.50 && mid > 0.49, "回退应平滑：$mid")
    }

    @Test
    fun `long note entry still snaps`() {
        val s = ScanSmoother(durationMs = 60L)
        s.retarget(0.40, nowNanos = 1_000_000_000L)
        s.retarget(0.42, nowNanos = 1_000_000_001L)
        s.retarget(0.50, nowNanos = 1_000_000_002L, longNoteStartMs = 5_000L)
        assertEquals(0.50, s.level(nowNanos = 1_000_000_002L), 1e-9, "进长音必须立刻对齐")
    }
}
