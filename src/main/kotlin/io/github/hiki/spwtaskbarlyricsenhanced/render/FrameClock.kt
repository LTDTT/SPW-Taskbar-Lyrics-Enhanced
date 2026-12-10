package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.util.concurrent.locks.Condition
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * 渲染帧时钟：等待下一拍 + 被歌词事件提前唤醒。
 *
 * 从 `TaskbarPane` 里抽出的线程协调逻辑：
 * - `wake()`：歌词/播放状态变化时立即唤醒渲染线程（不改变帧预算）；
 * - `await()`：等到目标时刻，或提前被唤醒；最后 1ms 用自旋把帧间隔钉死；
 * - `signalAll()`：停止时让等待中的线程退出。
 */
internal class FrameClock {

    private val lock = ReentrantLock()
    private val condition: Condition = lock.newCondition()
    private var wakeCounter = 0L

    /** 提前唤醒（不改变预算）。 */
    fun wake() = lock.withLock {
        wakeCounter++
        condition.signalAll()
    }

    /** 停止时广播，让等待中的线程尽快退出。 */
    fun signalAll() = lock.withLock { condition.signalAll() }

    /**
     * 等到 [targetNanos]；返回 true 表示被 [wake] 提前叫醒。
     *
     * @param spin 是否在最后 [SPIN_WINDOW_NANOS] 自旋（只有高刷动画帧需要）
     * @param isActive 线程是否仍属于当前代（停止/重启后立即退出）
     */
    fun await(targetNanos: Long, spin: Boolean, isActive: () -> Boolean): Boolean = lock.withLock {
        val start = wakeCounter
        var woken = false
        while (isActive()) {
            val remaining = targetNanos - System.nanoTime()
            if (remaining <= 0) break
            if (wakeCounter != start) {
                woken = true
                break
            }
            if (!spin || remaining > SPIN_WINDOW_NANOS) {
                try {
                    val wait = if (spin) remaining - SPIN_WINDOW_NANOS else remaining
                    condition.awaitNanos(wait)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
            } else {
                Thread.onSpinWait()
            }
        }
        woken
    }

    /** 睡 [ms] 毫秒；线程失效时提前返回。 */
    fun sleep(ms: Long, isActive: () -> Boolean) {
        await(System.nanoTime() + ms * 1_000_000L, spin = false, isActive = isActive)
    }

    private companion object {
        /** 最后这段用自旋收尾：实测帧间隔抖动从 1.31ms 降到 0.65ms。 */
        const val SPIN_WINDOW_NANOS = 1_000_000L
    }
}
