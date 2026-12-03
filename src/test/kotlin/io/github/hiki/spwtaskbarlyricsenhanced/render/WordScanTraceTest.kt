package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LrcParser
import org.junit.Test

/** 测完整链路：WordScan.progress → ScanSmoother.retarget → level。 */
class WordScanTraceTest {

    private val lrc = """
[00:59.884]<00:59.884>喜<01:00.779>び<01:00.974>の<01:01.403>火<01:01.674>に<01:02.927>火<01:03.154>を<01:03.669>つ<01:03.827>け<01:04.016>た<01:04.270>い<01:04.493>だ<01:04.766>け<01:05.313>
""".trimIndent()

    @Test
    fun smootherOutputIsMonotonic() {
        val line = LrcParser.parse(lrc)[0]
        fun raw(t: Long): Double? {
            val f = LyricsFrame(
                mainText = line.text, secondText = line.translation, cover = null,
                cells = line.cells, positionMs = t,
                lineStartMs = line.startMs, lineEndMs = line.endMs,
                secondKind = SecondLineKind.TRANSLATION
            )
            return WordScan.progress(f, line.text)
        }
        val smooth = ScanSmoother()
        val rnd = java.util.Random(7)
        var prevOut = -1.0
        var backs = 0
        var t = line.startMs
        var nowNs = 0L
        repeat(400) {
            nowNs += 16_000_000L          // 16ms 一帧
            val jitter = rnd.nextInt(161) - 80   // ±80ms 位置抖动
            val r = raw(t + jitter) ?: return@repeat
            smooth.retarget(r, nowNs)
            val out = smooth.level(nowNs)
            if (out < prevOut - 1e-9) {
                backs++
                if (backs <= 12) println("  ⚠ 帧$it t=${t + jitter} raw=${"%.4f".format(r)} out=${"%.4f".format(out)} (上次 ${"%.4f".format(prevOut)})")
            }
            prevOut = out
            t += 16
        }
        println("平滑器输出倒退次数: $backs / 400 帧")
        println("若不倒退则为 0 —— 说明 lastOutput 单调生效")
    }
}