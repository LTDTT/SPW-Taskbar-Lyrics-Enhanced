package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 进入长音单元时，扫描填充必须立刻停在单元边界上。
 *
 * 否则 90ms 的平滑追赶会让「长音前面那一个字」的填充继续动，
 * 和同时开始的长音强调叠在一起，看起来非常割裂。
 */
class LongNoteScanSnapTest {

    @Test
    fun `entering a long note snaps immediately`() {
        val s = ScanSmoother(durationMs = 90L)
        // 第一次是硬切；随后一小步进入平滑追赶
        s.retarget(0.10, nowNanos = 1_000_000_000L)
        s.retarget(0.12, nowNanos = 1_000_000_001L)
        val before = s.level(nowNanos = 1_000_000_001L)
        assertTrue(before < 0.12, "平滑器还没追上")

        // 进入长音单元：直接对齐到目标，不等 90ms
        s.retarget(0.20, nowNanos = 1_000_000_002L, longNoteStartMs = 5_000L)
        assertEquals(0.20, s.level(nowNanos = 1_000_000_002L))
    }

    @Test
    fun `inside the same long note it keeps smoothing`() {
        val s = ScanSmoother(durationMs = 90L)
        s.retarget(0.35, nowNanos = 1_000_000_000L, longNoteStartMs = 5_000L)
        val atEntry = s.level(nowNanos = 1_000_000_000L)
        assertEquals(0.35, atEntry)

        // 同一单元内继续推进：重新走平滑（不是每帧硬切）
        s.retarget(0.50, nowNanos = 1_000_000_016L, longNoteStartMs = 5_000L)
        val mid = s.level(nowNanos = 1_000_000_016L)
        assertTrue(mid < 0.50, "同一长音内应恢复平滑追赶")
    }

    @Test
    fun `leaving long note keeps normal smoothing`() {
        val s = ScanSmoother(durationMs = 90L)
        s.retarget(0.60, nowNanos = 1_000_000_000L, longNoteStartMs = 5_000L)
        s.retarget(0.80, nowNanos = 1_000_000_016L)
        val level = s.level(nowNanos = 1_000_000_016L)
        assertTrue(level < 0.80, "离开长音后不应硬切")
    }
}
