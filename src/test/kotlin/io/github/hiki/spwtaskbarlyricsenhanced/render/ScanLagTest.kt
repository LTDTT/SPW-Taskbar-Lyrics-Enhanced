package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 逐字扫描的「无滞后平滑」：
 * - 连续推进时不再恒定滞后（一阶低通 + 速度前馈抵消稳态滞后）；
 * - 速度变化有柔和的过渡（不会一帧内突变）；
 * - 宿主位置校正 / 回退这类跳变仍走 60ms 线性追赶；长音边界仍硬切。
 */
class ScanLagTest {

    private val frameNs = 16_666_667L
    private val ratePerFrame = 0.008 // 约 2 秒一句在 60fps 下的进度步长

    @Test
    fun `continuous progress keeps near-zero steady lag`() {
        val s = ScanSmoother(durationMs = 60L)
        var now = 1_000_000_000L
        var target = 0.10
        s.retarget(target, nowNanos = now)
        val diffs = ArrayList<Double>()
        var lastOut = target
        repeat(180) { i ->
            now += frameNs
            target += ratePerFrame
            s.retarget(target, nowNanos = now)
            val out = s.level(nowNanos = now)
            assertTrue(out >= lastOut - 1e-9, "不应倒退：${lastOut} -> $out")
            lastOut = out
            if (i >= 60) diffs.add(target - out)
        }
        val mean = diffs.average()
        // 一阶低通 + 速度前馈：稳态偏差应在 ±12ms（2 秒句）以内，而不是旧版的 ~43ms 滞后
        assertTrue(abs(mean) < 0.006, "稳态平均偏差应接近 0：$mean")
        assertTrue(diffs.max() < 0.012, "不应明显落后于目标：max=${diffs.max()}")
        assertTrue(diffs.min() > -0.015, "也不应过度超前：min=${diffs.min()}")
    }

    @Test
    fun `velocity change is eased over several frames`() {
        val s = ScanSmoother(durationMs = 60L)
        var now = 1_000_000_000L
        var target = 0.10
        s.retarget(target, nowNanos = now)
        var lastOut = target
        // 先以 0.004/帧 匀速走稳
        repeat(60) {
            now += frameNs
            target += 0.004
            s.retarget(target, nowNanos = now)
            lastOut = s.level(nowNanos = now)
        }
        // 突然提速到 0.02/帧（类似进入较快的字）
        val newDelta = 0.02
        val deltas = ArrayList<Double>()
        repeat(30) {
            now += frameNs
            target += newDelta
            s.retarget(target, nowNanos = now)
            val out = s.level(nowNanos = now)
            deltas.add(out - lastOut)
            lastOut = out
        }
        // 改变后的第一帧：输出步长应小于目标步长（被滤波器缓冲），而不是立刻跳到新速度
        assertTrue(deltas[0] < newDelta * 0.95, "提速第一帧应被缓冲：${deltas[0]} vs $newDelta")
        assertTrue(deltas[0] > newDelta * 0.4, "也不能几乎不动：${deltas[0]}")
        // 若干帧后应跟上新速度（差值在目标步长附近，不再持续落后）
        val settled = deltas.subList(20, 30).average()
        assertTrue(abs(settled - newDelta) < newDelta * 0.15, "20 帧后应接近新速度：$settled")
    }

    @Test
    fun `unchanged target does not drift while time passes`() {
        // 暂停 / 播放卡住时宿主位置不变 -> raw 目标不变；此时 retarget 提前 return，
        // 高亮必须停住，不能靠速度外推自己继续往前走。
        val s = ScanSmoother(durationMs = 60L)
        var now = 1_000_000_000L
        var target = 0.40
        s.retarget(target, nowNanos = now)
        repeat(12) {
            now += frameNs
            target += ratePerFrame
            s.retarget(target, nowNanos = now)
        }
        val held = s.level(nowNanos = now)
        repeat(60) {
            now += frameNs
            s.retarget(target, nowNanos = now) // 目标不变
            assertEquals(held, s.level(nowNanos = now), 1e-9, "目标不变时高亮不应漂移")
        }
    }

    @Test
    fun `a jump in target is still smoothed`() {
        val s = ScanSmoother(durationMs = 60L)
        val t0 = 1_000_000_000L
        s.retarget(0.10, nowNanos = t0)
        // 1 帧内前进 0.15：宿主校正/拖动的跳变，应平滑
        val t1 = t0 + frameNs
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
        val t1 = t0 + frameNs
        s.retarget(0.25, nowNanos = t1) // 跳变，开始 60ms 追赶
        // 下一帧目标继续正常前进：不能被当成连续小步而瞬间对齐，否则平滑只撑一帧
        val t2 = t1 + frameNs
        s.retarget(0.2567, nowNanos = t2)
        val mid = s.level(nowNanos = t2)
        assertTrue(mid > 0.10 && mid < 0.25, "追赶中应仍处于中间位置：$mid")
        val later = s.level(nowNanos = t1 + 70_000_000L)
        assertEquals(0.2567, later, 1e-6, "60ms 后应到达新目标")
        // 追赶结束后，后续正常推进恢复无滞后平滑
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
