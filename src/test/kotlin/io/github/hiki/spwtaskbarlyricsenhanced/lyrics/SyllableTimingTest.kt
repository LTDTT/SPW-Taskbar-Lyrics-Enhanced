package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import org.junit.Assert.assertTrue
import kotlin.test.assertEquals
import org.junit.Test

/**
 * 逐字时间分配回归测试（用户反馈：快歌跟不上唱、慢歌比唱得超前）。
 *
 * · 快歌：行间换气不得摊进逐字进度——扫描应在换气前收尾
 * · 慢歌：单字 400ms 上限会把长音压进过短窗口（跑得比唱得快）——上限放到 700ms
 */
class SyllableTimingTest {

    @Test
    fun fastLineScanEndsBeforeBreathGap() {
        // 12 字快歌行：唱 2.1s + 换气 0.4s（下一句在 +2.5s）
        val cells = SyllableSynthesizer.synthesize("迎着风大声唱着我们的歌啊哈", 0L, 2_500L)
        val end = cells.last().endMs
        // 不再铺满 2500ms（旧模型摊进换气 → 滞后）；但也不短于演唱主体
        assertTrue("快歌扫描收尾 $end 应 < 2500 且 >= 1600", end in 1_600L until 2_500L)
    }

    @Test
    fun slowLineNotCompressed() {
        // 7 字慢歌行：下一句在 +6s（约 4s 演唱 + 2s 间奏）
        val cells = SyllableSynthesizer.synthesize("我还在等你回来吧", 0L, 6_000L)
        val end = cells.last().endMs
        // 旧模型按 400ms/字 压到 2800ms（超前）；新模型应接近真实演唱长度
        assertTrue("慢歌扫描收尾 $end 应 > 3500（不被压缩）", end > 3_500L)
        // 间奏也不该全部铺满（末字冻结问题仍要防）
        assertTrue("慢歌扫描收尾 $end 应 <= 5650", end <= 5_650L)
    }

    // ── 逐字节奏自适应（typography.adaptiveWordTiming）──────────────────────

    @Test
    fun adaptiveFastSongCapsSparseLineTight() {
        // 快歌（250ms/字密度）中的一句短行 + 8s 间奏
        val raw = "[00:10.00]一二三四五六七八\n" +
            "[00:12.00]二二三四五六七八\n" +
            "[00:14.00]三二三四五六七八\n" +
            "[00:16.00]四字短句\n" +
            "[00:24.00]下一段歌词来了"
        val line = LrcParser.parse(raw, adaptiveTempo = true)[3]
        val scan = line.cells.last().endMs - line.startMs
        // 自适应按 250ms/字 收尾 ≈1s；静态模型会给 2.8s（拖进间奏）
        assertTrue("快歌间奏行扫描 $scan 应 <= 1200ms", scan <= 1_200L)
    }

    @Test
    fun adaptiveSlowSongNotCompressed() {
        // 慢歌（750ms/字密度）
        val raw = "[00:10.00]我还在等你回来吧\n" +
            "[00:16.00]你却还没有出现呢\n" +
            "[00:22.00]只有风声在回答呀\n" +
            "[00:28.00]好吧就这样吧哈"
        val line = LrcParser.parse(raw, adaptiveTempo = true)[0]
        val scan = line.cells.last().endMs - line.startMs
        // 自适应按 750ms/字 不压缩；400ms/字 的老模型会压到 2.8s（超前）
        assertTrue("慢歌扫描 $scan 应 > 5000ms", scan > 5_000L)
    }

    @Test
    fun switchOffKeepsStaticModel() {
        val raw = "[00:10.00]我还在等你回来吧\n" +
            "[00:16.00]你却还没有出现呢\n" +
            "[00:22.00]只有风声在回答呀\n" +
            "[00:28.00]好吧就这样吧哈"
        val line = LrcParser.parse(raw, adaptiveTempo = false)[0]
        val scan = line.cells.last().endMs - line.startMs
        // 关闭开关 = 静态模型：min(行距-换气, 8×700) = 5600ms
        assertEquals(5_600L, scan)
    }
    @Test
    fun verySparseLineStillEndsEarly() {
        // 3 字短行 + 30s 间奏：扫描应提前收尾，不把末字冻 30 秒
        val cells = SyllableSynthesizer.synthesize("啊哈呀", 0L, 30_000L)
        val end = cells.last().endMs
        assertTrue("超长间奏扫描收尾 $end 应远早于 30000", end < 5_000L)
    }
}