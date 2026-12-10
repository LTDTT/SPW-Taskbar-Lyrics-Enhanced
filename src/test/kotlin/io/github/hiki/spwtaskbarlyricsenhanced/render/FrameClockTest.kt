package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * FrameClock 的线程语义：
 * - 目标时刻已过：立即返回、不算被唤醒；
 * - `wake()` 能提前叫醒等待中的线程；
 * - 线程代际失效（停止/重启）时立即退出。
 */
class FrameClockTest {

    @Test
    fun `already due target returns immediately`() {
        val clock = FrameClock()
        val start = System.nanoTime()
        val woken = clock.await(System.nanoTime(), spin = false) { true }
        assertFalse(woken)
        assertTrue(System.nanoTime() - start < 100_000_000L, "不应阻塞")
    }

    @Test
    fun `wake returns early from a long wait`() {
        val clock = FrameClock()
        var woken = false
        val t = Thread {
            woken = clock.await(System.nanoTime() + 2_000_000_000L, spin = false) { true }
        }
        t.start()
        Thread.sleep(30)
        clock.wake()
        t.join(1_000)
        assertTrue(woken, "wake() 应让 await 提前返回 true")
    }

    @Test
    fun `inactive thread does not wait`() {
        val clock = FrameClock()
        val start = System.nanoTime()
        val woken = clock.await(System.nanoTime() + 2_000_000_000L, spin = false) { false }
        assertFalse(woken)
        assertTrue(System.nanoTime() - start < 100_000_000L, "失效代际应立即退出")
    }
}
