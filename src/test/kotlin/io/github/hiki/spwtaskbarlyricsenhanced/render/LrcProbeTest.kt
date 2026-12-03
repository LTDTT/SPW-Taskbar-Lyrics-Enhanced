package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LrcParser
import org.junit.Test

/** 用真实歌词文件，模拟「喜」字 895ms 内的位置演进与扫描输出。 */
class LrcProbeTest {

    @Test
    fun simulateRealTimeline() {
        val lrc = """
[00:59.884]<00:59.884>喜<01:00.779>び<01:00.974>の<01:01.403>火<01:01.674>に<01:02.927>火<01:03.154>を<01:03.669>つ<01:03.827>け<01:04.016>た<01:04.270>い<01:04.493>だ<01:04.766>け<01:05.313>
""".trimIndent()
        val line = LrcParser.parse(lrc)[0]
        println("lineStart=${line.startMs} 喜=${line.cells[0].startMs}~${line.cells[0].endMs}")

        // 模拟：宿主 1Hz 回调 + 平滑锚定 20% SLEW 导致的瞬时位置
        // 简化：位置 = 真实时间 + 周期性抖动（回调校正时向下拉）
        val smooth = ScanSmoother()
        fun raw(t: Long): Double? {
            val f = LyricsFrame(
                mainText = line.text, secondText = line.translation, cover = null,
                cells = line.cells, positionMs = t,
                lineStartMs = line.startMs, lineEndMs = line.endMs,
                secondKind = SecondLineKind.TRANSLATION
            )
            return WordScan.progress(f, line.text)
        }
        var nowNs = 0L
        var prevOut = -1.0
        var backs = 0
        println("=== 「喜」895ms 内，模拟 1Hz 回调 + 纠偏拉回 ===")
        var t = 59884L
        var i = 0
        while (t <= 60779L) {
            nowNs += 16_000_000L
            // 每 1000ms 到达一次回调，回调后位置被平滑拉低最多 100ms（模拟锚定纠偏）
            val phase = t % 1000
            val dip = if (phase < 120) -(120 - phase) else 0L
            val effective = t + dip
            val r = raw(effective) ?: 0.0
            smooth.retarget(r, line.startMs, nowNs)
            val out = smooth.level(nowNs)
            if (out < prevOut - 1e-9) {
                backs++
                println("  ⚠ t=$t dip=$dip raw=${"%.5f".format(r)} out=${"%.5f".format(out)} (prev ${"%.5f".format(prevOut)})")
            }
            prevOut = out
            t += 16; i++
        }
        println("倒退次数: $backs / $i 帧")
        println("（若为 0，说明平滑器已能吸收位置抖动；若 >0，问题还在平滑器）")
    }
}